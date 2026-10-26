package com.nexora.task.infrastructure;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.Degradation;
import com.nexora.project.api.ProjectCycleSnapshot;
import com.nexora.project.api.ProjectLabelSnapshot;
import com.nexora.project.api.ProjectMemberSnapshot;
import com.nexora.project.api.ProjectQueryFacade;
import com.nexora.project.api.ProjectSnapshot;
import com.nexora.project.api.ProjectVisibilityFacade;
import com.nexora.project.api.VisibleProjects;
import com.nexora.task.api.TaskApiErrorCode;
import com.nexora.task.domain.TaskErrorCode;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

/**
 * M06 项目门面的适配器：<strong>可选依赖 + 分场景降级</strong>。
 *
 * <p>对应 {@code 04-api-contract.md} §1.7 的降级清单第 1–4 条。它把
 * 「对方不可用时怎么办」收在一处，而不是让每个命令服务各自判断——
 * 那样必然出现「有的入口降级、有的直接 500」。
 *
 * <p><strong>降级方向必须指向「更少」</strong>：拿不到可见项目集合时返回
 * {@link VisibleProjects#none()}，而不是 {@code all()}——后者会让
 * 「M06 挂了」变成「谁都能看到全部任务」，这不是降级，这是<strong>越权</strong>。
 *
 * <table border="1">
 *   <caption>方法族与降级方向</caption>
 *   <tr><th>方法族</th><th>M06 不可用时</th><th>理由</th></tr>
 *   <tr><td>{@code require*}</td>
 *       <td>抛 {@code TASK_API_DEPENDENCY_MISSING}（503）</td>
 *       <td><strong>写需要真实校验</strong>：拿不到「项目是否可见 / 是否归档 / 我的角色」
 *           就不能放行。放行等于把不可校验的数据写进库</td></tr>
 *   <tr><td>{@code find*Quietly} / {@code visibleProjects} / {@code labelsOf} /
 *           {@code cyclesOf}</td>
 *       <td>返回空 / {@code none()} + WARN 日志</td>
 *       <td><strong>读只是显示与收窄</strong>：项目名解析不出来时显示 {@code null}；
 *           标签 / 迭代解析不出来时对应区块为空 + {@code degradations}</td></tr>
 * </table>
 *
 * <p><strong>两个门面必须同时可用</strong>：{@code ProjectQueryFacade} 缺了就没有
 * 项目存在性 / 可写性 / 角色 / 标签 / 迭代 / 成员，{@code ProjectVisibilityFacade} 缺了
 * 就没有可见性。只要求其中之一存在会让「可见性缺失」变成静默的越权路径，
 * 因此 {@link #available()} 要求两者都在。
 *
 * <p><strong>为什么不缓存</strong>：项目快照与可见性的缓存是 M06 自己的职责。
 * 本模块自行加一层缓存会在 M06 未提供失效事件时让「项目归档后仍可写」，
 * 且没有失效入口（与 M06 对 M02 的取舍一致）。
 */
@Component("taskProjectFacadeAdapter")
public class ProjectFacadeAdapter {

    private static final Logger log = LoggerFactory.getLogger(ProjectFacadeAdapter.class);

    /** 降级来源标识（机器可读，供前端按模块聚合提示）。 */
    private static final String DEPENDENCY = "project";

    /** 降级影响标识：依赖整体不可用。 */
    private static final String IMPACT_UNAVAILABLE = "DEPENDENCY_UNAVAILABLE";

    /** 降级影响标识：可见项目过多，列表已收窄为「与我相关」。 */
    private static final String IMPACT_TRUNCATED = "VISIBLE_SCOPE_TRUNCATED";

    /** 降级影响标识：标签 / 迭代不可解析。 */
    private static final String IMPACT_LINK_UNRESOLVED = "LINK_METADATA_UNRESOLVED";

    private final ObjectProvider<ProjectQueryFacade> queryFacadeProvider;
    private final ObjectProvider<ProjectVisibilityFacade> visibilityFacadeProvider;

    /**
     * 构造适配器。
     *
     * @param queryFacadeProvider      M06 项目查询门面（可选依赖）
     * @param visibilityFacadeProvider M06 项目可见性门面（可选依赖）
     */
    public ProjectFacadeAdapter(
            ObjectProvider<ProjectQueryFacade> queryFacadeProvider,
            ObjectProvider<ProjectVisibilityFacade> visibilityFacadeProvider) {
        this.queryFacadeProvider = queryFacadeProvider;
        this.visibilityFacadeProvider = visibilityFacadeProvider;
    }

    /**
     * 项目模块不可用造成的降级记录（可用时为空列表）。
     *
     * <p>降级描述<strong>只在这一处定义</strong>：多个读用例都要往响应里填同一条记录，
     * 各自拼一遍文案迟早会出现「同一件事在不同接口上说法不同」。
     *
     * @return 降级记录；项目模块可用时为空列表
     */
    public List<Degradation> degradations() {
        if (available()) {
            return List.of();
        }
        return List.of(Degradation.of(
                DEPENDENCY,
                IMPACT_UNAVAILABLE,
                "项目模块当前不可用，任务列表与项目相关字段暂时无法加载"));
    }

    /**
     * 「可见项目过多」造成的降级记录。
     *
     * <p>它<strong>不</strong>依赖 {@link #degradations()}：可见项目被截断时
     * M06 是<strong>可用</strong>的，只是返回的集合不完整。两者混在一起会让
     * 前端无法区分「模块挂了」与「范围被收窄」。
     *
     * @return 降级记录（单条）
     */
    public Degradation truncatedDegradation() {
        return Degradation.of(
                DEPENDENCY,
                IMPACT_TRUNCATED,
                "可见项目过多，已按「与我相关」过滤，列表可能不完整。请按项目筛选查看完整任务。");
    }

    /**
     * 「标签 / 迭代不可解析」造成的降级记录。
     *
     * <p>对应契约 §1.7 的降级清单第 3 / 4 条：它们<strong>不</strong>导致写操作失败
     * （写标签 / 迭代时才拒绝），只在读路径上把对应区块置空。
     *
     * @return 降级记录（单条）
     */
    public Degradation linkMetadataDegradation() {
        return Degradation.of(
                DEPENDENCY,
                IMPACT_LINK_UNRESOLVED,
                "项目模块当前不可用，任务的标签与迭代信息暂时无法解析");
    }

    /**
     * 项目模块是否可用（两个门面都在）。
     *
     * @return 可用返回 {@code true}
     */
    public boolean available() {
        return queryFacadeProvider.getIfAvailable() != null
                && visibilityFacadeProvider.getIfAvailable() != null;
    }

    /**
     * 断言项目模块可用（写路径的前置）。
     *
     * @throws NexoraException 项目模块不可用（503）
     */
    public void requireAvailable() {
        if (!available()) {
            throw unavailable();
        }
    }

    /**
     * 查可见项目集合（读路径用，不可用时返回「什么都看不见」）。
     *
     * <p><strong>降级方向指向更严</strong>：返回 {@link VisibleProjects#none()} 而不是
     * {@code all()}。方向反了会让「M06 抖动」直接升级为「任何租户成员都能看到全部任务」——
     * 一个静默的越权。
     *
     * @param tenantId 租户标识
     * @param userId   用户标识
     * @param limit    取用上限
     * @return 可见项目集合；不可用时为 {@code none()}
     */
    public VisibleProjects visibleProjects(long tenantId, long userId, int limit) {
        ProjectVisibilityFacade facade = visibilityFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("项目可见性门面不可用，任务可见范围按「无」处理（租户 {}、用户 {}）",
                    tenantId, userId);
            return VisibleProjects.none();
        }
        // ⚠️⚠️ **门面「抛异常」也必须降级**（2026-10-26 修，实测缺陷）：
        //    本方法此前只处理 `facade == null`（**缺 bean**），而**门面存在但调用抛异常**时
        //    异常直接冒泡 ⇒ 任务池 **500**。
        //    ⚠️ 这与类注释**逐字写明的设计意图相反**：「它把『对方不可用时怎么办』收在一处，
        //    而不是让每个命令服务各自判断 —— 那样必然出现『**有的入口降级、有的直接 500**』」；
        //    方法族表也写明 `visibleProjects` **M06 不可用时「返回空 / none()」**。
        //    ⇒ 「不可用」包含两种情况：**bean 缺失** 与 **调用抛异常**。
        //    ⚠️ 降级方向仍是 `none()`（**看得少**）—— 绝不能因为 catch 而改成 `all()`
        //    （那会把「M06 抖动」变成「谁都能看到全部任务」，是**越权**）。
        // ⚠️ 只 catch **具体类型**（`checkstyle` 的 `IllegalCatch` 禁止
        //    `Exception`/`Throwable`/`RuntimeException` —— §51「禁止吞错」）。
        //    M06 门面抛业务异常时是 `NexoraException`；读库故障时是 Spring 的数据访问异常。
        try {
            return facade.visibleProjects(tenantId, userId, limit);
        } catch (NexoraException | DataAccessException ex) {
            log.warn("项目可见性门面调用失败，任务可见范围按「无」处理（租户 {}、用户 {}）",
                    tenantId, userId, ex);
            return VisibleProjects.none();
        }
    }

    /**
     * 单个项目是否可见（读路径用，不可用时返回 {@code false}）。
     *
     * @param tenantId  租户标识
     * @param userId    用户标识
     * @param projectId 项目标识
     * @return 可见返回 {@code true}；不可用时返回 {@code false}
     */
    public boolean isProjectVisible(long tenantId, long userId, long projectId) {
        ProjectVisibilityFacade facade = visibilityFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("项目可见性门面不可用，项目 {} 的可见性按「不可见」处理（租户 {}）",
                    projectId, tenantId);
            return false;
        }
        return facade.isProjectVisible(tenantId, userId, projectId);
    }

    /**
     * 查项目快照（读路径用，不可用时返回空并记 WARN）。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @return 项目快照；不可用或不存在时为空
     */
    public Optional<ProjectSnapshot> findProjectQuietly(long tenantId, long projectId) {
        ProjectQueryFacade facade = queryFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("项目查询门面不可用，项目 {} 的信息无法解析（租户 {}）", projectId, tenantId);
            return Optional.empty();
        }
        return facade.findById(tenantId, projectId);
    }

    /**
     * 批量解析「项目标识 → 项目名」（读路径用）。
     *
     * <p>一次调用而不是 N+1：列表页 20 行若逐个查会变成 20 次跨模块调用。
     *
     * @param tenantId   租户标识
     * @param projectIds 项目标识集合
     * @return 项目标识 → 项目名；不可用时为空映射
     */
    public Map<Long, String> projectNames(long tenantId, Collection<Long> projectIds) {
        if (projectIds == null || projectIds.isEmpty()) {
            return Map.of();
        }
        ProjectQueryFacade facade = queryFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("项目查询门面不可用，{} 个项目的名称无法解析（租户 {}）",
                    projectIds.size(), tenantId);
            return Map.of();
        }
        Map<Long, String> names = new LinkedHashMap<>();
        for (ProjectSnapshot snapshot : facade.findAllByIds(tenantId, projectIds)) {
            if (snapshot != null) {
                names.put(snapshot.id(), snapshot.name());
            }
        }
        return names;
    }

    /**
     * 查项目的标签（读路径用，不可用时为空列表）。
     *
     * <p>对应契约 §1.7 的降级清单第 3 条：标签不可解析时详情返回空标签列表 + 降级，
     * <strong>不拒绝</strong>（写标签时才拒绝）。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @return 标签快照列表；不可用时为空列表
     */
    public List<ProjectLabelSnapshot> labelsOf(long tenantId, long projectId) {
        ProjectQueryFacade facade = queryFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("项目查询门面不可用，项目 {} 的标签无法解析（租户 {}）", projectId, tenantId);
            return List.of();
        }
        return facade.labelsOf(tenantId, projectId);
    }

    /**
     * 查项目的迭代（读路径用，不可用时为空列表）。
     *
     * <p>对应契约 §1.7 的降级清单第 4 条与 §5.4 的看板
     * （{@code cycle} 字段来自 {@code cyclesOf}，M06 的 Javadoc 明写「供 M08」）。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @return 迭代快照列表；不可用时为空列表
     */
    public List<ProjectCycleSnapshot> cyclesOf(long tenantId, long projectId) {
        ProjectQueryFacade facade = queryFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("项目查询门面不可用，项目 {} 的迭代无法解析（租户 {}）", projectId, tenantId);
            return List.of();
        }
        return facade.cyclesOf(tenantId, projectId);
    }

    /**
     * 查项目成员（写路径用，不可用时抛 503）。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @return 成员快照列表（只含 ACTIVE）
     * @throws NexoraException 项目模块不可用（503）
     */
    public List<ProjectMemberSnapshot> membersOf(long tenantId, long projectId) {
        requireAvailable();
        return queryFacade().membersOf(tenantId, projectId);
    }

    /**
     * 断言员工是项目的 ACTIVE 成员（负责人校验）。
     *
     * @param tenantId   租户标识
     * @param projectId  项目标识
     * @param employeeId 员工标识，可为 {@code null}（表示取消分配，直接放行）
     * @throws NexoraException 项目模块不可用（503）／员工不是项目成员（400）
     */
    public void requireProjectMember(long tenantId, long projectId, Long employeeId) {
        if (employeeId == null) {
            return;
        }
        requireAvailable();
        boolean member = membersOf(tenantId, projectId).stream()
                .anyMatch(snapshot -> snapshot.employeeId() == employeeId);
        if (!member) {
            throw new NexoraException(
                    TaskErrorCode.TASK_ASSIGNEE_NOT_PROJECT_MEMBER,
                    "负责人必须是项目的 ACTIVE 成员：" + employeeId);
        }
    }

    /**
     * 断言迭代属于该项目。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @param cycleId   迭代标识，可为 {@code null}（表示不挂迭代，直接放行）
     * @throws NexoraException 项目模块不可用（503）／迭代不属于该项目（400）
     */
    public void requireCycleInProject(long tenantId, long projectId, Long cycleId) {
        if (cycleId == null) {
            return;
        }
        requireAvailable();
        boolean exists = cyclesOf(tenantId, projectId).stream()
                .anyMatch(snapshot -> snapshot.id() == cycleId);
        if (!exists) {
            throw new NexoraException(
                    TaskErrorCode.TASK_CYCLE_NOT_IN_PROJECT,
                    "迭代不属于该项目：" + cycleId);
        }
    }

    /**
     * 断言标签全部属于该项目。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @param labelIds  标签标识集合（可为空）
     * @throws NexoraException 项目模块不可用（503）／标签不属于该项目（400）
     */
    public void requireLabelsInProject(
            long tenantId, long projectId, Collection<Long> labelIds) {
        if (labelIds == null || labelIds.isEmpty()) {
            return;
        }
        requireAvailable();
        List<Long> projectLabelIds = labelsOf(tenantId, projectId).stream()
                .map(ProjectLabelSnapshot::id)
                .toList();
        for (Long labelId : labelIds) {
            if (labelId == null || !projectLabelIds.contains(labelId)) {
                throw new NexoraException(
                        TaskErrorCode.TASK_LABEL_NOT_IN_PROJECT,
                        "标签不属于该项目：" + labelId);
            }
        }
    }

    /**
     * 按可见性加载项目；不可见或不存在时抛 404。
     *
     * <p>用于「创建任务时声明归属项目」：项目不可见一律 404
     * {@code TASK_PROJECT_NOT_FOUND}，<strong>不</strong>返回 403——
     * 返回 403 等于确认「这个 id 存在」，攻击者可以用它枚举项目 id 空间。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @return 项目快照
     * @throws NexoraException 项目模块不可用（503）／项目不存在或不可见（404）
     */
    public ProjectSnapshot requireVisibleProject(long tenantId, long projectId) {
        requireAvailable();
        return queryFacade().findById(tenantId, projectId)
                .orElseThrow(() -> new NexoraException(
                        TaskErrorCode.TASK_PROJECT_NOT_FOUND,
                        "项目不存在或无权访问：" + projectId));
    }

    /**
     * 断言项目未归档（写路径的前置）。
     *
     * <p>{@code isProjectWritable} 把「不存在」「已归档」两种原因压成同一个
     * {@code false}（M06 的契约如此）。因此本方法<strong>只</strong>在调用方
     * 已经确认过项目可见之后使用——否则「项目不存在」会被报成「项目已归档」。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @throws NexoraException 项目模块不可用（503）／项目已归档（409）
     */
    public void requireWritableProject(long tenantId, long projectId) {
        requireAvailable();
        if (!queryFacade().isProjectWritable(tenantId, projectId)) {
            throw new NexoraException(
                    TaskErrorCode.TASK_PROJECT_ARCHIVED,
                    "项目已归档，不能写任务：" + projectId);
        }
    }

    /**
     * 项目是否可写（对外门面用，依赖不可用时 fail-closed）。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @return 可写返回 {@code true}；不可用或已归档返回 {@code false}
     */
    public boolean isProjectWritable(long tenantId, long projectId) {
        ProjectQueryFacade facade = queryFacadeProvider.getIfAvailable();
        return facade != null && facade.isProjectWritable(tenantId, projectId);
    }

    /**
     * 查某员工在项目内的角色名（读路径用）。
     *
     * <p>返回 M06 的<strong>字符串</strong>契约值，由
     * {@code ProjectRole.fromContractValue} 做 fail-closed 转换——
     * 「未知角色值怎么办」这个问题只有那一处答案。
     *
     * @param tenantId   租户标识
     * @param projectId  项目标识
     * @param employeeId 员工标识
     * @return 角色名；不是成员或不可用时为空
     */
    public Optional<String> projectRoleOf(long tenantId, long projectId, long employeeId) {
        ProjectQueryFacade facade = queryFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("项目查询门面不可用，项目 {} 的角色无法解析（租户 {}）", projectId, tenantId);
            return Optional.empty();
        }
        return facade.projectRoleOf(tenantId, projectId, employeeId);
    }

    /**
     * 取查询门面，缺失时抛「依赖不可用」。
     *
     * @return 项目查询门面
     * @throws NexoraException 项目模块不可用
     */
    private ProjectQueryFacade queryFacade() {
        ProjectQueryFacade facade = queryFacadeProvider.getIfAvailable();
        if (facade == null) {
            throw unavailable();
        }
        return facade;
    }

    /**
     * 构造「项目模块不可用」异常。
     *
     * @return 异常（503）
     */
    private static NexoraException unavailable() {
        return new NexoraException(
                TaskApiErrorCode.API_DEPENDENCY_MISSING,
                "项目模块不可用，无法校验任务归属与可见性，已拒绝该写操作");
    }
}

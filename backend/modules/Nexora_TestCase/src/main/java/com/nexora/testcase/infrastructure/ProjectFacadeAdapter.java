package com.nexora.testcase.infrastructure;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.Degradation;
import com.nexora.project.api.ProjectLabelSnapshot;
import com.nexora.project.api.ProjectQueryFacade;
import com.nexora.project.api.ProjectSnapshot;
import com.nexora.project.api.ProjectVisibilityFacade;
import com.nexora.project.api.VisibleProjects;
import com.nexora.testcase.api.TestCaseApiErrorCode;
import com.nexora.testcase.domain.TestCaseErrorCode;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * M06 项目门面的适配器：<strong>可选依赖 + 分场景降级</strong>。
 *
 * <p>与 M08 的 {@code ProjectFacadeAdapter} 同源，但<strong>少了两族方法</strong>
 * （迭代 / 成员）——M09 <strong>没有迭代字段，也没有负责人字段</strong>
 * （{@code 02-domain-model.md} §2 的属性表里没有 assignee）。
 * 本模块只有「创建人 / 更新人」的姓名解析需求，那是 M02 的职责。
 *
 * <p><strong>降级方向必须指向「更少」</strong>：拿不到可见项目集合时返回
 * {@link VisibleProjects#none()}，而不是 {@code all()}——后者会让
 * 「M06 挂了」变成「谁都能看到全部用例」，这不是降级，这是<strong>越权</strong>。
 *
 * <table border="1">
 *   <caption>方法族与降级方向</caption>
 *   <tr><th>方法族</th><th>M06 不可用时</th><th>理由</th></tr>
 *   <tr><td>{@code require*}</td>
 *       <td>抛 {@code TESTCASE_API_DEPENDENCY_MISSING}（503）</td>
 *       <td><strong>写需要真实校验</strong>：拿不到「项目是否可见 / 是否归档 / 我的角色」
 *           就不能放行。放行等于把不可校验的数据写进库</td></tr>
 *   <tr><td>{@code find*Quietly} / {@code visibleProjects} / {@code labelsOf} /
 *           {@code projectNames}</td>
 *       <td>返回空 / {@code none()} + WARN 日志</td>
 *       <td><strong>读只是显示与收窄</strong>：项目名解析不出来时显示 {@code null}；
 *           标签解析不出来时对应区块为空 + {@code degradations}</td></tr>
 * </table>
 *
 * <p><strong>两个门面必须同时可用</strong>：{@code ProjectQueryFacade} 缺了就没有
 * 项目存在性 / 可写性 / 角色 / 标签，{@code ProjectVisibilityFacade} 缺了就没有可见性。
 * 只要求其中之一存在会让「可见性缺失」变成静默的越权路径，
 * 因此 {@link #available()} 要求两者都在。
 *
 * <p><strong>为什么不缓存</strong>：项目快照与可见性的缓存是 M06 自己的职责。
 * 本模块自行加一层缓存会在 M06 未提供失效事件时让「项目归档后仍可写」，
 * 且没有失效入口（与 M06 对 M02 的取舍一致）。
 */
@Component("testCaseProjectFacadeAdapter")
public class ProjectFacadeAdapter {

    private static final Logger log = LoggerFactory.getLogger(ProjectFacadeAdapter.class);

    /** 降级来源标识（机器可读，供前端按模块聚合提示）。 */
    private static final String DEPENDENCY = "project";

    /** 降级影响标识：依赖整体不可用。 */
    private static final String IMPACT_UNAVAILABLE = "DEPENDENCY_UNAVAILABLE";

    /** 降级影响标识：可见项目过多，列表已收窄为「与我相关」。 */
    private static final String IMPACT_TRUNCATED = "VISIBLE_SCOPE_TRUNCATED";

    /** 降级影响标识：标签不可解析。 */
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
                "项目模块当前不可用，用例列表与项目相关字段暂时无法加载"));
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
                "可见项目过多，已按「与我相关」过滤，列表可能不完整。请按项目筛选查看完整用例。");
    }

    /**
     * 「标签不可解析」造成的降级记录。
     *
     * <p>标签<strong>不</strong>导致写操作失败以外的读失败：读路径把标签区块置空，
     * 写标签时才拒绝（{@code 04-api-contract.md} §7.2）。
     *
     * @return 降级记录（单条）
     */
    public Degradation linkMetadataDegradation() {
        return Degradation.of(
                DEPENDENCY,
                IMPACT_LINK_UNRESOLVED,
                "项目模块当前不可用，用例的标签信息暂时无法解析");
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
     * {@code all()}。方向反了会让「M06 抖动」直接升级为「任何租户成员都能看到全部用例」——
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
            log.warn("项目可见性门面不可用，用例可见范围按「无」处理（租户 {}、用户 {}）",
                    tenantId, userId);
            return VisibleProjects.none();
        }
        return facade.visibleProjects(tenantId, userId, limit);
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
     * <p>⚠️ <strong>已核对该方法的签名没有 {@code limit} 参数</strong>
     * （{@code 04-api-contract.md} §12 的 A-5 曾把它列为待查证事项）：
     * 实际是 {@code labelsOf(long tenantId, long projectId)}。
     * 项目的标签数量天然有限（M06 自己的约束），因此没有取用上限。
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
     * 批量解析「标签标识 → 标签名」（读路径用）。
     *
     * <p>它服务于列表页的标签展示：列表页的 20 条用例各有若干标签，
     * 逐个解析会变成 N×M 次调用。本方法在<strong>一次</strong> {@code labelsOf}
     * 之后按标识建索引。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @param labelIds  要解析的标签标识集合
     * @return 标签标识 → 标签名；**解析不到的标识不出现在映射里**
     *         （调用方据此显示「标签已删除」——见 {@code 02-domain-model.md} §9.3）
     */
    public Map<Long, String> labelNames(
            long tenantId, long projectId, Collection<Long> labelIds) {
        if (labelIds == null || labelIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> names = new LinkedHashMap<>();
        for (ProjectLabelSnapshot label : labelsOf(tenantId, projectId)) {
            if (labelIds.contains(label.id())) {
                names.put(label.id(), label.name());
            }
        }
        return names;
    }

    /**
     * 按可见性加载项目；不可见或不存在时抛 404。
     *
     * <p>用于「创建测试项目时声明归属项目」：项目不可见一律 404
     * {@code TEST_PROJECT_NOT_FOUND}，<strong>不</strong>返回 403——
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
                        TestCaseErrorCode.TEST_PROJECT_NOT_FOUND,
                        "项目不存在或无权访问：" + projectId));
    }

    /**
     * 断言项目未归档（写路径的前置）。
     *
     * <p>{@code isProjectWritable} 把「不存在」「已归档」两种原因压成同一个
     * {@code false}（M06 的契约如此）。因此本方法<strong>只</strong>在调用方
     * 已经确认过项目可见之后使用——否则「项目不存在」会被报成「项目已归档」。
     *
     * <p>⚠️ <strong>它同时是「用例可写」判定的一个输入</strong>
     * （{@code 02-domain-model.md} §4.3）：测试项目归档 ⇒ 其下用例只读，
     * 而「M06 项目归档」是<strong>另一个</strong>只读来源。两者都不改变
     * 用例自身的 {@code status}——「容器级只读」是<strong>读时判定</strong>，
     * <strong>不做批量更新</strong>（批量改不可逆且会产生 N 条审计）。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @throws NexoraException 项目模块不可用（503）／项目已归档（403）
     */
    public void requireWritableProject(long tenantId, long projectId) {
        requireAvailable();
        if (!queryFacade().isProjectWritable(tenantId, projectId)) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_NOT_WRITABLE,
                    "项目已归档，不能修改其下的用例：" + projectId);
        }
    }

    /**
     * 项目是否可写（供可写性判定组合，依赖不可用时 fail-closed）。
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
     * 断言标签全部属于该项目（写标签集合的前置）。
     *
     * <p>对应 {@code 02-domain-model.md} §9.2 的规则 2：每个 {@code labelId}
     * 必须<strong>属于用例的项目</strong>。
     *
     * <p><strong>为什么必须校验</strong>：标签是<strong>项目内私有</strong>的。
     * 不校验会让「A 项目的标签」挂到「B 项目的用例」上，而界面上那是一个
     * <strong>能显示、能点、但语义无意义</strong>的标签——且不会报错。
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
                        TestCaseErrorCode.TEST_CASE_TAG_NOT_IN_PROJECT,
                        "标签不属于该项目：" + labelId);
            }
        }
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
                TestCaseApiErrorCode.API_DEPENDENCY_MISSING,
                "项目模块不可用，无法校验用例归属与可见性，已拒绝该写操作");
    }
}

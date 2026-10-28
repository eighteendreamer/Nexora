package com.nexora.task.infrastructure;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.Degradation;
import com.nexora.core.common.response.DegradationCollector;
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
import java.util.function.Supplier;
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
 * <p><strong>「不可用」包含两种情况</strong>（2026-10-28 补齐第二种）：
 * <ol>
 *   <li>门面 Bean <strong>缺失</strong>——装配期事实；</li>
 *   <li>门面存在但<strong>调用抛异常</strong>——运行期事实（M06 读库失败时抛
 *       {@link DataAccessException}，其门面实现<strong>不做</strong>异常翻译）。</li>
 * </ol>
 * 早期实现只处理第 1 种：本类的类注释与下表都写明了降级意图，代码却让第 2 种
 * 直接冒泡成 500——<strong>「注释写明的行为」与「代码的行为」不一致</strong>，
 * 而 500 恰恰是契约禁止的（§1.7 首句：「而不是 500」）。
 *
 * <p><strong>降级方向必须指向「更少」</strong>：拿不到可见项目集合时返回
 * {@link VisibleProjects#none()}，而不是 {@code all()}——后者会让
 * 「M06 挂了」变成「谁都能看到全部任务」，这不是降级，这是<strong>越权</strong>。
 *
 * <table border="1">
 *   <caption>方法族与降级方向</caption>
 *   <tr><th>方法</th><th>M06 不可用时</th><th>理由</th></tr>
 *   <tr><td>{@code require*}</td>
 *       <td>抛 {@code TASK_API_DEPENDENCY_MISSING}（503）</td>
 *       <td><strong>写需要真实校验</strong>：拿不到「项目是否可见 / 是否归档 / 我的角色」
 *           就不能放行。放行等于把不可校验的数据写进库</td></tr>
 *   <tr><td>{@code find*Quietly}</td>
 *       <td>空 {@code Optional} + {@code degradations}</td>
 *       <td><strong>「读不到」与「确实没有」必须可区分</strong>：都返回空列表会让
 *           调用方把「依赖挂了」读成「本来就没有」</td></tr>
 *   <tr><td>{@code visibleProjects} / {@code projectRoleOf} /
 *           {@code projectNames} / {@code isProjectWritable} / {@code cyclesOf}</td>
 *       <td>空 / {@code none()} / {@code false} + {@code degradations}</td>
 *       <td><strong>读只是显示与收窄</strong>：项目名解析不出来时显示 {@code null}；
 *           标签 / 迭代解析不出来时对应区块为空</td></tr>
 *   <tr><td>{@link #isProjectVisible}</td>
 *       <td><strong>抛 503</strong>（<u>不</u>返回 {@code false}）</td>
 *       <td>它是<strong>判定入口</strong>而不是展示入口：调用方把 {@code false}
 *           翻译成 404「项目不存在或无权访问」。依赖故障时返回 {@code false}
 *           等于告诉用户「这个项目被删了」——一条错误的事实陈述</td></tr>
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

    /**
     * 降级影响标识：可见范围读取<strong>失败</strong>（区别于「本来就没有」）。
     *
     * <p>⚠️ 必须与 {@link #IMPACT_UNAVAILABLE} 分开：后者是「Bean 缺失」（装配期），
     * 前者是「Bean 在但本次读失败」（运行期）。两者共用同一个 impact 会被
     * {@code DegradationCollector} 的去重吞并，前端就只能收到其中一条。
     */
    private static final String IMPACT_VISIBLE_SCOPE_FAILED = "VISIBLE_SCOPE_UNAVAILABLE";

    /** 降级影响标识：项目快照 / 项目名 / 可写性读取失败。 */
    private static final String IMPACT_PROJECT_READ_FAILED = "PROJECT_READ_FAILED";

    /** 降级影响标识：项目角色读取失败（详情页 {@code myRole} 因此为 {@code null}）。 */
    private static final String IMPACT_PROJECT_ROLE_FAILED = "PROJECT_ROLE_READ_FAILED";

    /** 降级影响标识：项目成员读取失败（详情页不再断言「负责人已不在项目内」）。 */
    private static final String IMPACT_MEMBER_READ_FAILED = "PROJECT_MEMBER_READ_FAILED";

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
     * @return 降级记录；项目模块可用且本次调用未失败时为空列表
     */
    public List<Degradation> degradations() {
        List<Degradation> declared = available()
                ? List.of()
                : List.of(Degradation.of(
                        DEPENDENCY,
                        IMPACT_UNAVAILABLE,
                        "项目模块当前不可用，任务列表与项目相关字段暂时无法加载"));
        // 合并运行期调用失败：门面在但某次读抛了数据访问异常时，读路径降级为空，
        // 只按 Bean 判断会让前端收到「空」而没有提示。
        return DegradationCollector.merge(DEPENDENCY, declared);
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
     * <p>⚠️ 它只回答<strong>装配期</strong>事实。运行期调用失败由各方法自行降级并
     * {@link DegradationCollector#record}，因此「{@code available() == true}」
     * <strong>不等于</strong>「本次请求一定读到了数据」。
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
     * @return 可见项目集合；不可用或调用失败时为 {@code none()}
     */
    public VisibleProjects visibleProjects(long tenantId, long userId, int limit) {
        ProjectVisibilityFacade facade = visibilityFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("项目可见性门面不可用，任务可见范围按「无」处理（租户 {}、用户 {}）",
                    tenantId, userId);
            return VisibleProjects.none();
        }
        // ⚠️ 只 catch **具体类型**（`checkstyle` 的 `IllegalCatch` 禁止
        //    `Exception`/`Throwable`/`RuntimeException` —— §51「禁止吞错」）。
        //    M06 门面抛业务异常时是 `NexoraException`；读库故障时是 Spring 的数据访问异常。
        try {
            return facade.visibleProjects(tenantId, userId, limit);
        } catch (NexoraException | DataAccessException ex) {
            log.warn("项目可见性门面调用失败，任务可见范围按「无」处理（租户 {}、用户 {}）",
                    tenantId, userId, ex);
            DegradationCollector.record(Degradation.of(
                    DEPENDENCY,
                    IMPACT_VISIBLE_SCOPE_FAILED,
                    "项目模块本次读取可见范围失败，任务列表已降级为空"));
            return VisibleProjects.none();
        }
    }

    /**
     * 单个项目是否可见（<strong>判定</strong>入口）。
     *
     * <p>⚠️ <strong>失败时抛 503，不返回 {@code false}</strong>：调用方
     * （{@code TaskAccessGuard#requireProjectReadable}）把 {@code false}
     * 翻译成 404 {@code TASK_PROJECT_NOT_FOUND}「项目不存在或无权访问」。
     * 依赖故障时返回 {@code false} 等于断言「这个项目被删了或你被移出了」——
     * 用户会去找管理员要权限，而真相是「项目模块挂了，谁都得等」。
     *
     * <p>本方法<strong>只</strong>被判定路径使用；「展示用布尔值」请用
     * {@link #isProjectWritable}（fail-closed）或 {@link #findProjectQuietly}。
     *
     * @param tenantId  租户标识
     * @param userId    用户标识
     * @param projectId 项目标识
     * @return 可见返回 {@code true}
     * @throws NexoraException 项目模块不可用或调用失败（503）
     */
    public boolean isProjectVisible(long tenantId, long userId, long projectId) {
        ProjectVisibilityFacade facade = visibilityFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("项目可见性门面不可用，拒绝项目 {} 的可见性判定（租户 {}）",
                    projectId, tenantId);
            throw unavailable();
        }
        return callStrict("判定项目可见性", () -> facade.isProjectVisible(
                tenantId, userId, projectId));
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
        try {
            return facade.findById(tenantId, projectId);
        } catch (DataAccessException failure) {
            log.warn("读取项目 {} 的快照失败，按降级返回空（租户 {}）", projectId, tenantId, failure);
            recordProjectReadFailed("读取项目信息失败，项目相关字段暂时为空");
            return Optional.empty();
        }
    }

    /**
     * 批量解析「项目标识 → 项目名」（读路径用）。
     *
     * <p>一次调用而不是 N+1：列表页 20 行若逐个查会变成 20 次跨模块调用。
     *
     * <p>调用失败时返回<strong>空映射而不是半截映射</strong>：半截会让一部分行显示
     * 项目名、另一部分显示「未命名」，用户无法判断哪一半可信。
     *
     * @param tenantId   租户标识
     * @param projectIds 项目标识集合
     * @return 项目标识 → 项目名；不可用或调用失败时为空映射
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
        try {
            Map<Long, String> names = new LinkedHashMap<>();
            for (ProjectSnapshot snapshot : facade.findAllByIds(tenantId, projectIds)) {
                if (snapshot != null) {
                    names.put(snapshot.id(), snapshot.name());
                }
            }
            return names;
        } catch (DataAccessException failure) {
            log.warn("批量解析 {} 个项目的名称失败，按降级返回空映射（租户 {}）",
                    projectIds.size(), tenantId, failure);
            recordProjectReadFailed("读取项目名称失败，列表中的项目列暂时为空");
            return Map.of();
        }
    }

    /**
     * 查项目的标签（读路径用）。
     *
     * <p>返回 {@code Optional} 而不是空列表：<strong>「读不到」与「这个项目没有标签」
     * 必须是两件事</strong>。调用方拿空列表会把任务的每个标签都渲染成
     * 「标签已删除」——一句凭空的断言（标签还在 M06 里，只是这次没读到）。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @return 标签快照列表；<strong>不可用或调用失败时为空 {@code Optional}</strong>
     */
    public Optional<List<ProjectLabelSnapshot>> findLabelsQuietly(long tenantId, long projectId) {
        ProjectQueryFacade facade = queryFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("项目查询门面不可用，项目 {} 的标签无法解析（租户 {}）", projectId, tenantId);
            return Optional.empty();
        }
        try {
            return Optional.of(facade.labelsOf(tenantId, projectId));
        } catch (DataAccessException failure) {
            log.warn("读取项目 {} 的标签失败，按降级返回空（租户 {}）", projectId, tenantId, failure);
            recordLinkMetadataUnresolved();
            return Optional.empty();
        }
    }

    /**
     * 查项目的标签（<strong>写路径</strong>用，调用失败时 503）。
     *
     * <p>⚠️ 写标签前必须知道「这个标签属不属于本项目」。若这里像读路径那样降级为空列表，
     * 每个合法标签都会被判成「不属于该项目」（400）——用户会以为自己的标签坏了。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @return 标签快照列表（可能为空）
     * @throws NexoraException 项目模块不可用或调用失败（503）
     */
    public List<ProjectLabelSnapshot> requireLabelsOf(long tenantId, long projectId) {
        requireAvailable();
        return callStrict("读取项目标签", () -> queryFacade().labelsOf(tenantId, projectId));
    }

    /**
     * 查项目的迭代（读路径用，不可用时为空列表）。
     *
     * <p>对应契约 §1.7 的降级清单第 4 条与 §5.4 的看板
     * （{@code cycle} 字段来自 {@code cyclesOf}，M06 的 Javadoc 明写「供 M08」）。
     *
     * <p>这里可以安全地降级为空列表（而不像标签那样必须区分）：唯一调用方是
     * 看板的迭代筛选，拿不到就退化成「不显示迭代信息」，<strong>不会</strong>据此
     * 断言任何「已删除」。写路径用 {@link #requireCycleInProject}。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @return 迭代快照列表；不可用或调用失败时为空列表
     */
    public List<ProjectCycleSnapshot> cyclesOf(long tenantId, long projectId) {
        ProjectQueryFacade facade = queryFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("项目查询门面不可用，项目 {} 的迭代无法解析（租户 {}）", projectId, tenantId);
            return List.of();
        }
        try {
            return facade.cyclesOf(tenantId, projectId);
        } catch (DataAccessException failure) {
            log.warn("读取项目 {} 的迭代失败，按降级返回空（租户 {}）", projectId, tenantId, failure);
            recordLinkMetadataUnresolved();
            return List.of();
        }
    }

    /**
     * 查项目成员（<strong>写路径</strong>用，不可用时抛 503）。
     *
     * <p>⚠️ 读路径请用 {@link #findMembersQuietly}：详情页只需判断「负责人是否还在项目内」，
     * 为了一个布尔值让整页 503 不划算。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @return 成员快照列表（只含 ACTIVE）
     * @throws NexoraException 项目模块不可用或调用失败（503）
     */
    public List<ProjectMemberSnapshot> requireMembersOf(long tenantId, long projectId) {
        requireAvailable();
        return callStrict("读取项目成员", () -> queryFacade().membersOf(tenantId, projectId));
    }

    /**
     * 查项目成员（读路径用）。
     *
     * <p>返回 {@code Optional} 的理由同 {@link #findLabelsQuietly}：读不到成员时
     * 不能得出「负责人已不在项目内」——那会让详情页显示一句凭空的警告。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @return 成员快照列表；<strong>不可用或调用失败时为空 {@code Optional}</strong>
     */
    public Optional<List<ProjectMemberSnapshot>> findMembersQuietly(
            long tenantId, long projectId) {
        ProjectQueryFacade facade = queryFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("项目查询门面不可用，项目 {} 的成员无法解析（租户 {}）", projectId, tenantId);
            return Optional.empty();
        }
        try {
            return Optional.of(facade.membersOf(tenantId, projectId));
        } catch (DataAccessException failure) {
            log.warn("读取项目 {} 的成员失败，按降级返回空（租户 {}）", projectId, tenantId, failure);
            DegradationCollector.record(Degradation.of(
                    DEPENDENCY,
                    IMPACT_MEMBER_READ_FAILED,
                    "项目模块本次读取项目成员失败，负责人是否在职暂时无法判定"));
            return Optional.empty();
        }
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
        boolean member = requireMembersOf(tenantId, projectId).stream()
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
        // ⚠️ 不能复用读路径的 `cyclesOf`：它在失败时降级为空列表，
        //    于是「迭代属于该项目」会被判成「迭代不属于该项目」（400）。
        List<ProjectCycleSnapshot> cycles =
                callStrict("读取项目迭代", () -> queryFacade().cyclesOf(tenantId, projectId));
        boolean exists = cycles.stream().anyMatch(snapshot -> snapshot.id() == cycleId);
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
        List<Long> projectLabelIds = requireLabelsOf(tenantId, projectId).stream()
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
        return callStrict("读取项目", () -> queryFacade().findById(tenantId, projectId))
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
        boolean writable = callStrict(
                "校验项目可写性", () -> queryFacade().isProjectWritable(tenantId, projectId));
        if (!writable) {
            throw new NexoraException(
                    TaskErrorCode.TASK_PROJECT_ARCHIVED,
                    "项目已归档，不能写任务：" + projectId);
        }
    }

    /**
     * 项目是否可写（对外门面用，依赖不可用时 fail-closed）。
     *
     * <p>它是<strong>展示</strong>语义（「该不该显示写按钮」），不是判定语义：
     * 因此调用失败返回 {@code false}（按钮不显示）而不是 503——
     * 一个按钮的可见性不该让整个详情页失败。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @return 可写返回 {@code true}；不可用、已归档或调用失败返回 {@code false}
     */
    public boolean isProjectWritable(long tenantId, long projectId) {
        ProjectQueryFacade facade = queryFacadeProvider.getIfAvailable();
        if (facade == null) {
            return false;
        }
        try {
            return facade.isProjectWritable(tenantId, projectId);
        } catch (DataAccessException failure) {
            log.warn("读取项目 {} 的可写性失败，按「不可写」处理（租户 {}）",
                    projectId, tenantId, failure);
            recordProjectReadFailed("项目模块本次读取项目状态失败，写操作按钮已隐藏");
            return false;
        }
    }

    /**
     * 查某员工在项目内的角色名（读路径用）。
     *
     * <p>返回 M06 的<strong>字符串</strong>契约值，由
     * {@code ProjectRole.fromContractValue} 做 fail-closed 转换——
     * 「未知角色值怎么办」这个问题只有那一处答案。
     *
     * <p>⚠️ <strong>不要用它做写授权</strong>：它在调用失败时降级为空，
     * 于是「无法判定角色」会被读成「没有角色」（403）。写路径请用
     * {@code TaskAccessGuard} 里区分读写的那一对方法。
     *
     * @param tenantId   租户标识
     * @param projectId  项目标识
     * @param employeeId 员工标识
     * @return 角色名；不是成员、不可用或调用失败时为空
     */
    public Optional<String> projectRoleOf(long tenantId, long projectId, long employeeId) {
        ProjectQueryFacade facade = queryFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("项目查询门面不可用，项目 {} 的角色无法解析（租户 {}）", projectId, tenantId);
            return Optional.empty();
        }
        try {
            return facade.projectRoleOf(tenantId, projectId, employeeId);
        } catch (DataAccessException failure) {
            log.warn("读取项目 {} 的角色失败，按降级返回空（租户 {}）", projectId, tenantId, failure);
            DegradationCollector.record(Degradation.of(
                    DEPENDENCY,
                    IMPACT_PROJECT_ROLE_FAILED,
                    "项目模块本次读取项目角色失败，我的角色暂时无法显示"));
            return Optional.empty();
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
     * 执行一次<strong>写路径</strong>的门面调用，失败时翻译成 503。
     *
     * <p>把「只捕 {@link DataAccessException}」这条决定收在一处：分散在六个
     * {@code require*} 里各写一遍 try/catch，迟早有一个漏掉，
     * 于是同一个模块的写路径有的 503、有的 500。
     *
     * @param action 动作名（进异常消息，便于定位是哪个校验失败）
     * @param call   门面调用
     * @param <T>    返回值类型
     * @return 调用结果
     * @throws NexoraException 调用失败（503）
     */
    private <T> T callStrict(String action, Supplier<T> call) {
        try {
            return call.get();
        } catch (DataAccessException failure) {
            throw unavailable(action, failure);
        }
    }

    /**
     * 记录「项目信息读取失败」的运行期降级。
     *
     * @param hint 给用户看的提示
     */
    private static void recordProjectReadFailed(String hint) {
        DegradationCollector.record(Degradation.of(
                DEPENDENCY, IMPACT_PROJECT_READ_FAILED, hint));
    }

    /**
     * 记录「标签 / 迭代不可解析」的运行期降级。
     */
    private static void recordLinkMetadataUnresolved() {
        DegradationCollector.record(Degradation.of(
                DEPENDENCY,
                IMPACT_LINK_UNRESOLVED,
                "项目模块本次读取标签与迭代失败，相关区块已置空"));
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

    /**
     * 构造「项目模块调用失败」异常（保留根因）。
     *
     * @param action 动作名
     * @param cause  门面抛出的数据访问异常
     * @return 异常（503）
     */
    private static NexoraException unavailable(String action, Throwable cause) {
        return new NexoraException(
                TaskApiErrorCode.API_DEPENDENCY_MISSING,
                "项目模块调用失败（" + action + "），无法校验任务归属与可见性，已拒绝该写操作",
                cause);
    }
}

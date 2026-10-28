package com.nexora.requirement.infrastructure;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.Degradation;
import com.nexora.core.common.response.DegradationCollector;
import com.nexora.project.api.ProjectQueryFacade;
import com.nexora.project.api.ProjectSnapshot;
import com.nexora.project.api.ProjectVisibilityFacade;
import com.nexora.project.api.VisibleProjects;
import com.nexora.requirement.domain.RequirementErrorCode;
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
 * <p>对应 {@code 01-module-design.md} §4.6.3 与 {@code 04-api-contract.md} §1.7。
 * 它把「对方不可用时怎么办」收在一处，而不是让每个命令服务各自判断——
 * 那样必然出现「有的入口降级、有的直接 500」。
 *
 * <p><strong>本适配器比 M06 的 {@code OrganizationFacadeAdapter} 多一层</strong>：
 * M07 对 M06 的依赖是<strong>硬前置</strong>（可见性完全复用 M06 的数据范围解析，
 * 决策 D2），因此这里除了「写拒绝 / 读降级」，还要提供
 * {@link #visibleProjects(long, long, int)} 这个<strong>降级方向必须指向「更少」</strong>
 * 的入口：拿不到可见项目集合时返回 {@link VisibleProjects#none()}，
 * 而不是 {@code all()}——后者会让「M06 挂了」变成「谁都能看到全部需求」。
 *
 * <table border="1">
 *   <caption>方法族与降级方向</caption>
 *   <tr><th>方法族</th><th>M06 不可用时</th><th>理由</th></tr>
 *   <tr><td>{@code require*}</td>
 *       <td>抛 {@code REQUIREMENT_PROJECT_UNAVAILABLE}（503）</td>
 *       <td><strong>写需要真实校验</strong>：拿不到「项目是否可见 / 是否归档 / 我的角色」
 *           就不能放行。放行等于把不可校验的数据写进库</td></tr>
 *   <tr><td>{@code find*Quietly} / {@code visibleProjects}</td>
 *       <td>返回空 / {@code none()} + WARN 日志</td>
 *       <td><strong>读只是显示与收窄</strong>：项目名解析不出来时显示 {@code null}；
 *           可见集合拿不到时按「什么都看不见」处理</td></tr>
 * </table>
 *
 * <p><strong>两个门面必须同时可用</strong>：{@code ProjectQueryFacade} 缺了就没有
 * 项目存在性 / 可写性 / 角色，{@code ProjectVisibilityFacade} 缺了就没有可见性。
 * 只要求其中之一存在会让「可见性缺失」变成静默的越权路径，因此
 * {@link #available()} 要求两者都在。
 *
 * <p><strong>「缺失」与「调用失败」是两件事（2026-10-28 补齐）</strong>：
 * 上表的「不可用」原先只覆盖「Bean 不存在」，运行期抛 {@code DataAccessException}
 * 会一路冒到全局处理器变成 <strong>500</strong>。契约 {@code 04-api-contract.md} §1.7.2
 * 与错误码定义（§2.2 的 {@code REQUIREMENT_PROJECT_UNAVAILABLE}「M06 的 Facade 调用失败」）
 * 要求的是 <strong>503</strong>。现在两类都处理：
 *
 * <ul>
 *   <li><strong>写路径</strong>（{@code requireVisibleProject} / {@code requireWritableProject}）：
 *       抛出 → {@code REQUIREMENT_PROJECT_UNAVAILABLE}（503），保留 cause；</li>
 *   <li><strong>读路径</strong>（{@code visibleProjects} / {@code findProjectQuietly} /
 *       {@code projectNames} / {@code projectRoleOf} / {@code isProjectWritable}）：
 *       降级为空并记入 {@link DegradationCollector}；</li>
 *   <li><strong>{@code isProjectVisible}</strong> 是读路径里的<strong>判定</strong>入口
 *       （调用方把 {@code false} 翻译成 404），因此失败时抛 503 而不是返回 {@code false}
 *       ——否则「模块挂了」会变成「项目不存在」。</li>
 * </ul>
 *
 * <p>降级记录按 {@code dependency + impact} 去重，因此三类读失败各用
 * <strong>不同的 impact</strong>（可见范围 / 项目信息 / 项目角色）：
 * 共用同一个会让它们互相吞并，提示内容取决于调用顺序。
 *
 * <p><strong>为什么不缓存</strong>：项目快照与可见性的缓存是 M06 自己的职责。
 * 本模块自行加一层缓存会在 M06 未提供失效事件时让「项目归档后仍可写」，
 * 且没有失效入口（与 M06 对 M02 的取舍一致）。
 */
@Component("requirementProjectFacadeAdapter")
public class ProjectFacadeAdapter {

    private static final Logger log = LoggerFactory.getLogger(ProjectFacadeAdapter.class);

    /** 降级来源标识（机器可读，供前端按模块聚合提示）。 */
    private static final String DEPENDENCY = "project";

    /** 降级影响标识：依赖整体不可用。 */
    private static final String IMPACT_UNAVAILABLE = "DEPENDENCY_UNAVAILABLE";

    /** 降级影响标识：可见项目过多，列表已收窄为「与我相关」。 */
    private static final String IMPACT_TRUNCATED = "VISIBLE_SCOPE_TRUNCATED";

    /**
     * 降级影响标识：本次读取可见项目集合失败（运行期），列表按「什么都看不见」处理。
     *
     * <p>与 {@link #IMPACT_TRUNCATED} 分开：前者是<strong>故障</strong>（应显示错误条），
     * 后者是<strong>范围被收窄</strong>（应引导用户按项目筛选）。两者混用会让前端
     * 分不清「服务挂了」与「项目太多」。
     */
    private static final String IMPACT_VISIBLE_SCOPE_FAILED = "VISIBLE_SCOPE_UNAVAILABLE";

    /** 降级影响标识：本次解析项目信息（名称 / 归属 / 可写性）失败（运行期）。 */
    private static final String IMPACT_PROJECT_READ_FAILED = "PROJECT_READ_FAILED";

    /**
     * 降级影响标识：本次解析项目角色失败（运行期）。
     *
     * <p>与 {@link #IMPACT_PROJECT_READ_FAILED} 分开：角色失败时详情里的 {@code myRole}
     * 为空（按钮会消失），与「项目名显示不出来」是两种不同的用户可见影响；
     * 共用同一个 impact 会让它们按 {@code dependency + impact} 去重时互相吞并。
     */
    private static final String IMPACT_PROJECT_ROLE_FAILED = "PROJECT_ROLE_READ_FAILED";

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
        List<Degradation> declared = available()
                ? List.of()
                : List.of(Degradation.of(
                        DEPENDENCY,
                        IMPACT_UNAVAILABLE,
                        "项目模块当前不可用，需求列表暂时无法加载"));
        // 合并运行期调用失败：门面在但某次读抛了数据访问异常时，读路径降级为空，
        // 只按 Bean 判断会让前端看到「空列表 / #<id>」却不知道为什么。
        return DegradationCollector.merge(DEPENDENCY, declared);
    }

    /**
     * 「可见项目过多」造成的降级记录。
     *
     * <p>它<strong>不</strong>依赖 {@link #degradations()}：可见项目被截断时
     * M06 是<strong>可用</strong>的，只是返回的集合不完整。两者混在一起会让
     * 前端无法区分「模块挂了」与「范围被收窄」——前者应显示错误条，
     * 后者应显示「按项目筛选」的引导。
     *
     * @return 降级记录（单条）
     */
    public Degradation truncatedDegradation() {
        return Degradation.of(
                DEPENDENCY,
                IMPACT_TRUNCATED,
                "可见项目过多，已按「与我相关」过滤，列表可能不完整。请按项目筛选查看完整需求。");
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
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_PROJECT_UNAVAILABLE,
                    "项目模块不可用，无法校验需求归属与可见性，已拒绝该写操作");
        }
    }

    /**
     * 查可见项目集合（读路径用，不可用时返回「什么都看不见」）。
     *
     * <p><strong>降级方向指向更严</strong>：返回 {@link VisibleProjects#none()} 而不是
     * {@code all()}。方向反了会让「M06 抖动」直接升级为「任何租户成员都能看到全部需求」——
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
            log.warn("项目可见性门面不可用，需求可见范围按「无」处理（租户 {}、用户 {}）",
                    tenantId, userId);
            return VisibleProjects.none();
        }
        try {
            return facade.visibleProjects(tenantId, userId, limit);
        } catch (DataAccessException failure) {
            // 读路径降级：范围拿不到就按「什么都看不见」处理（**不是** all()），
            // 方向反了会让一次抖动升级成「任何租户成员都能看到全部需求」。
            log.warn("查询可见项目失败，需求可见范围按「无」处理（租户 {}、用户 {}）",
                    tenantId, userId, failure);
            DegradationCollector.record(Degradation.of(
                    DEPENDENCY,
                    IMPACT_VISIBLE_SCOPE_FAILED,
                    "项目模块本次查询可见范围失败，需求列表已降级为空"));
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
    /**
     * 单个项目是否可见（读路径的<strong>判定</strong>入口，调用失败即 503）。
     *
     * <p><strong>为什么失败时抛 503 而不是返回 {@code false}</strong>：唯一调用方
     * {@code RequirementAccessGuard#requireProjectReadable} 把 {@code false} 翻译成
     * 404「项目不存在或无权访问」。依赖故障时返回 {@code false} 等于告诉用户
     * 「这个项目不存在」——用户会去找管理员确认项目是否被删了，而真相是模块挂了。
     * 与「员工不存在 ≠ 组织模块故障」同一条判据。
     *
     * <p>门面<strong>缺失</strong>时仍返回 {@code false}：那是「部署时就没装项目模块」，
     * 不是运行期故障，写路径会先在 {@link #requireAvailable()} 处拒绝。
     *
     * @param tenantId  租户标识
     * @param userId    用户标识
     * @param projectId 项目标识
     * @return 可见返回 {@code true}
     * @throws NexoraException 项目模块本次调用失败（503）
     */
    public boolean isProjectVisible(long tenantId, long userId, long projectId) {
        ProjectVisibilityFacade facade = visibilityFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("项目可见性门面不可用，项目 {} 的可见性按「不可见」处理（租户 {}）",
                    projectId, tenantId);
            return false;
        }
        try {
            return facade.isProjectVisible(tenantId, userId, projectId);
        } catch (DataAccessException failure) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_PROJECT_UNAVAILABLE,
                    "查询项目可见性失败（租户 " + tenantId + "，项目 " + projectId + "），"
                            + "已拒绝该请求",
                    failure);
        }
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
            log.warn("查询项目失败，项目 {} 的信息降级为空（租户 {}）", projectId, tenantId, failure);
            DegradationCollector.record(Degradation.of(
                    DEPENDENCY,
                    IMPACT_PROJECT_READ_FAILED,
                    "项目模块本次查询项目失败，项目名称与归属暂时无法显示"));
            return Optional.empty();
        }
    }

    /**
     * 批量解析「项目标识 → 项目名」（读路径用）。
     *
     * <p>一次调用而不是 N+1：列表页 20 行若逐个查会变成 20 次跨模块调用。
     *
     * <p>不存在的标识被忽略（而不是填一个占位名）：调用方据「有没有这个键」
     * 决定显示 {@code #<id>} 还是留空，两者语义不同。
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
        try {
            for (ProjectSnapshot snapshot : facade.findAllByIds(tenantId, projectIds)) {
                if (snapshot != null) {
                    names.put(snapshot.id(), snapshot.name());
                }
            }
        } catch (DataAccessException failure) {
            // 批量解析失败与单条失败是同一类影响：名称显示不出来。
            // 已解析出的部分**不返回**——半截的映射会让调用方以为「其余项目没有名字」。
            log.warn("批量查询项目名称失败，{} 个项目的名称降级为空（租户 {}）",
                    projectIds.size(), tenantId, failure);
            DegradationCollector.record(Degradation.of(
                    DEPENDENCY,
                    IMPACT_PROJECT_READ_FAILED,
                    "项目模块本次查询项目失败，项目名称与归属暂时无法显示"));
            return Map.of();
        }
        return names;
    }

    /**
     * 按可见性加载项目；不可见或不存在时抛 404。
     *
     * <p>用于「创建需求时声明归属项目」：项目不可见一律 404
     * {@code REQUIREMENT_PROJECT_NOT_FOUND}，<strong>不</strong>返回 403——
     * 返回 403 等于确认「这个 id 存在」，攻击者可以用它枚举项目 id 空间
     * （与 {@code REQUIREMENT_NOT_FOUND} 同时表示「不存在」与「不可见」同一取舍）。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @return 项目快照
     * @throws NexoraException 项目模块不可用（503）／项目不存在或不可见（404）
     */
    public ProjectSnapshot requireVisibleProject(long tenantId, long projectId) {
        requireAvailable();
        Optional<ProjectSnapshot> snapshot;
        try {
            snapshot = queryFacade().findById(tenantId, projectId);
        } catch (DataAccessException failure) {
            // 契约 04 §1.7.2：M06 的 Facade **调用失败** → REQUIREMENT_PROJECT_UNAVAILABLE（503）。
            // 只有「抛出」才算失败：项目不存在时门面返回空 Optional，那是 404。
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_PROJECT_UNAVAILABLE,
                    "查询项目失败（租户 " + tenantId + "，项目 " + projectId + "），"
                            + "无法校验需求归属，已拒绝该写操作",
                    failure);
        }
        return snapshot.orElseThrow(() -> new NexoraException(
                RequirementErrorCode.REQUIREMENT_PROJECT_NOT_FOUND,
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
        boolean writable;
        try {
            writable = queryFacade().isProjectWritable(tenantId, projectId);
        } catch (DataAccessException failure) {
            // 同上：调用失败 → 503，不能退化成 409「项目已归档」。
            // 那个错误会引导用户去恢复归档，而真正的问题是项目模块挂了。
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_PROJECT_UNAVAILABLE,
                    "查询项目状态失败（租户 " + tenantId + "，项目 " + projectId + "），"
                            + "无法确认项目是否已归档，已拒绝该写操作",
                    failure);
        }
        if (!writable) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_PROJECT_ARCHIVED,
                    "项目已归档，不能写需求：" + projectId);
        }
    }

    /**
     * 需求所属项目是否可写（对外门面用，依赖不可用时 fail-closed）。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @return 可写返回 {@code true}；不可用或已归档返回 {@code false}
     */
    public boolean isProjectWritable(long tenantId, long projectId) {
        ProjectQueryFacade facade = queryFacadeProvider.getIfAvailable();
        if (facade == null) {
            return false;
        }
        try {
            return facade.isProjectWritable(tenantId, projectId);
        } catch (DataAccessException failure) {
            // 对外门面（isRequirementWritable）用：拿不到答案一律按「不可写」，
            // 调用方据此拒绝写操作——失败方向指向更严。
            log.warn("查询项目可写性失败，项目 {} 按不可写处理（租户 {}）", projectId, tenantId, failure);
            DegradationCollector.record(Degradation.of(
                    DEPENDENCY,
                    IMPACT_PROJECT_READ_FAILED,
                    "项目模块本次查询项目失败，项目名称与归属暂时无法显示"));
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
        try {
            return facade.projectRoleOf(tenantId, projectId, employeeId);
        } catch (DataAccessException failure) {
            // 读路径降级：详情里的 myRole 为空（按钮消失），但页面仍能打开。
            // 写路径不会走到这里——它用 require* 版本，失败即 503。
            log.warn("查询项目角色失败，项目 {} 的角色降级为空（租户 {}、员工 {}）",
                    projectId, tenantId, employeeId, failure);
            DegradationCollector.record(Degradation.of(
                    DEPENDENCY,
                    IMPACT_PROJECT_ROLE_FAILED,
                    "项目模块本次查询项目角色失败，页面上的操作按钮可能不完整"));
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
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_PROJECT_UNAVAILABLE,
                    "项目模块不可用，无法校验需求归属与可见性，已拒绝该写操作");
        }
        return facade;
    }
}

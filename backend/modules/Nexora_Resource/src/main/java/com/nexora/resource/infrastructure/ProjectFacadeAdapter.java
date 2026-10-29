package com.nexora.resource.infrastructure;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.project.api.ProjectQueryFacade;
import com.nexora.project.api.ProjectSnapshot;
import com.nexora.project.api.ProjectVisibilityFacade;
import com.nexora.project.api.VisibleProjects;
import com.nexora.resource.domain.ResourceErrorCode;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

/**
 * M06 项目门面的适配器（<strong>跨模块调用的唯一落点</strong>）。
 *
 * <h2>⚠️⚠️ 为什么需要它（同 {@link ServerExecutionAdapter}）</h2>
 * <p>让架构测试能断言「只有一处 import 了 M06 的 api」。
 *
 * <h2>⚠️⚠️ 它存在的<u>业务</u>理由：「建议」要按<strong>用户可见性</strong>过滤</h2>
 * <p>{@code 02-domain-model} §3.1：M11 的「应用 → 项目」建议是<strong>读时现算</strong>的，
 * 而它<strong>必须只针对「当前用户可见的项目」</strong> ——
 * 否则会建议一个用户<strong>打不开</strong>的项目（点进去 403），
 * 而用户会以为「平台坏了」。
 *
 * <p>⚠️ 这也是「建议<strong>不落库</strong>」的直接收益：
 * <strong>只有读时才有用户上下文</strong>（发现跑在异步线程上，见 {@code 04-api-contract} §1.3）。
 *
 * <h2>⚠️ 它<u>不</u>做权限判定</h2>
 * <p>它只是把「这个用户能看见哪些项目」问出来 ——
 * 判定是 M06 的事，M11 只是<strong>用结果过滤建议</strong>。
 *
 * <h2>⚠️⚠️ 读写分向（2026-10-29 补齐）</h2>
 *
 * <p>M06 的 {@code ProjectQueryFacadeImpl} / {@code ProjectVisibilityFacadeImpl}
 * <strong>不做</strong>数据访问异常翻译，读库失败时把 Spring 的异常原样抛出。
 * 此前本适配器<strong>零捕获</strong>，于是「门面在、调用失败」一路冒到
 * {@code GlobalExceptionHandler} 的兜底分支变成 <strong>500</strong>。
 *
 * <table border="1">
 *   <caption>同一个失败，两个方向的正确处理</caption>
 *   <tr><th>用途</th><th>方法</th><th>失败时</th></tr>
 *   <tr><td><strong>读</strong>：列表页的建议候选 / 已确认关联的项目名</td>
 *       <td>{@link #visibleProjects} / {@link #projectsByIds}</td>
 *       <td>降级为空列表 + 一条降级记录。
 *           设计 §2.10 已规定「M06 不可用 → 项目显示 {@code #12}」</td></tr>
 *   <tr><td><strong>写判定</strong>：确认关联前校验目标项目存在且可见</td>
 *       <td>{@link #requireVisibleProject}</td>
 *       <td><strong>503</strong> 并保留 {@code cause}</td></tr>
 * </table>
 *
 * <p><strong>为什么写判定不能降级</strong>：候选集为空会让
 * {@code ResourceQueryService#confirmLink} 报
 * {@code RESOURCE_PROJECT_NOT_FOUND}（<strong>400</strong>「关联的目标项目不存在」）——
 * 用户会去核对一个本来正确的项目 id，而真相是项目模块挂了。
 * 这与 M08 的 {@code isTaskWritable}、M09 的 {@code isRequirementWritable} 是同一条判据：
 * <strong>判定入口不能降级</strong>。
 *
 * <p>⚠️ <strong>降级不越权</strong>：读降级返回空候选集，即「不给出任何建议」，
 * 方向是<strong>更少</strong>而非「全部」——绝不会因此建议一个用户打不开的项目。
 */
@Component
public class ProjectFacadeAdapter {

    private static final Logger log = LoggerFactory.getLogger(ProjectFacadeAdapter.class);

    /** 一次最多取多少个可见项目（**与 M06 的 limit 语义一致**）。 */
    private static final int VISIBLE_LIMIT = 500;

    private final ProjectQueryFacade projectQueryFacade;
    private final ProjectVisibilityFacade visibilityFacade;

    /**
     * 构造。
     *
     * @param projectQueryFacade  项目查询门面
     * @param visibilityFacade    项目可见性门面
     */
    public ProjectFacadeAdapter(
            ProjectQueryFacade projectQueryFacade, ProjectVisibilityFacade visibilityFacade) {
        this.projectQueryFacade = projectQueryFacade;
        this.visibilityFacade = visibilityFacade;
    }

    /**
     * 取「当前用户可见的项目」的简要信息（**算建议的候选集**）。
     *
     * <p>⚠️ 两步：先问可见性拿到 id 集合，再批量取详情 ——
     * M06 <strong>没有</strong>「列出本租户全部项目」的方法，
     * 而「全部项目」也不该是候选（会建议用户打不开的项目）。
     *
     * <p><strong>失败降级为空列表</strong>：列表页仍能打开，只是暂时没有建议。
     * 方向是「更少」——不会因为项目模块挂了就建议一个用户打不开的项目。
     *
     * <p>⚠️ <strong>只记日志，不返回降级记录</strong>：M11 的读接口在契约里
     * <strong>没有</strong> {@code degradations} 字段（{@code 04-api-contract} 与前端
     * {@code api.ts} 均已声明「一个都不带」）。设计 §2.10 规定的表现是
     * 「项目名显示 {@code #12}」，本方法降级为空正对应它。
     * 若将来要补降级提示，那是<strong>契约变更</strong>（前端要加渲染位），需先拍板。
     *
     * @param tenantId 租户标识
     * @param userId   用户标识（{@code 0} 表示不可用 —— 此时返回空）
     * @return 候选项目；不可用或查询失败时为空列表
     */
    public List<ProjectSnapshot> visibleProjects(long tenantId, long userId) {
        if (userId <= 0) {
            // ⚠️ 拿不到用户 → **返回空候选**（而不是「全部项目」）——
            //    「建议」宁可没有，也不能建议用户打不开的项目
            return List.of();
        }
        try {
            return doVisibleProjects(tenantId, userId);
        } catch (DataAccessException failure) {
            // 读路径降级：不给建议，列表页照常打开（§2.10「项目 #12」）
            log.warn("查询可见项目失败，建议候选降级为空（租户 {}，用户 {}）",
                    tenantId, userId, failure);
            return List.of();
        }
    }

    /**
     * 取可见项目的实现（不含降级）。
     *
     * @param tenantId 租户标识
     * @param userId   用户标识
     * @return 候选项目
     */
    private List<ProjectSnapshot> doVisibleProjects(long tenantId, long userId) {
        VisibleProjects visible = visibilityFacade.visibleProjects(tenantId, userId, VISIBLE_LIMIT);
        if (visible.unrestricted()) {
            // ⚠️⚠️ `unrestricted = true` 时 `projectIds` 是**空的**（它表示「不加过滤」）——
            //    因此**不能**走 findAllByIds（会因空集合报错）。
            //    → 走 M11 交付时给 M06 新增的 `findAllByTenant`。
            //
            //    ⚠️ 这个分支是**必须的**：数据范围为 ALL 的用户正是
            //    **租户所有者 / 管理员** —— 最常用到「关联项目」的人。
            //    没有它，这两类用户会**静默看不到任何建议**，且关联对话框也列不出项目。
            return projectQueryFacade.findAllByTenant(tenantId, VISIBLE_LIMIT);
        }
        Collection<Long> ids = visible.projectIds();
        if (ids.isEmpty()) {
            return List.of();
        }
        return projectQueryFacade.findAllByIds(tenantId, ids);
    }

    /**
     * 校验「目标项目存在且当前用户可见」，并返回其快照（<strong>写路径</strong>）。
     *
     * <p>{@code ResourceQueryService#confirmLink} 用它替代「从候选集里找」——
     * 后者把「项目模块查询失败」伪装成「项目不存在」：
     *
     * <pre>
     * candidates = visibleProjects(...)   // 失败 → 空列表（降级）
     * target = candidates.stream().filter(id == projectId).findFirst()
     *         .orElseThrow(RESOURCE_PROJECT_NOT_FOUND)   // → 400「项目不存在」
     * </pre>
     *
     * <p>用户会去核对一个本来正确的项目 id，或怀疑自己没有权限——
     * 而真相是项目模块读库失败。这与 M08 / M09 的「判定入口不能降级」是同一条。
     *
     * @param tenantId  租户标识
     * @param userId    用户标识
     * @param projectId 目标项目标识
     * @return 项目快照；存在但不在可见范围内时为空
     * @throws NexoraException 项目模块调用失败（503）
     */
    public Optional<ProjectSnapshot> requireVisibleProject(
            long tenantId, long userId, long projectId) {
        if (userId <= 0) {
            // 拿不到用户就证明不了可见性 → 空（与 visibleProjects 的短路同向）
            return Optional.empty();
        }
        VisibleProjects visible = callStrict(
                "校验目标项目可见性",
                () -> visibilityFacade.visibleProjects(tenantId, userId, VISIBLE_LIMIT));
        if (visible.unrestricted()) {
            // 数据范围 ALL：可见性判定通过，但仍要确认项目**确实存在**
            // （不存在的 id 不能因为「不加过滤」而被放行）
            return callStrict(
                    "查询目标项目",
                    () -> projectQueryFacade.findById(tenantId, projectId));
        }
        if (!visible.projectIds().contains(projectId)) {
            // 有效业务答案：项目存在但不在此用户的可见范围内
            return Optional.empty();
        }
        return callStrict(
                "查询目标项目",
                () -> projectQueryFacade.findById(tenantId, projectId));
    }

    /**
     * 按标识批量取项目（**解析「已确认的关联」显示什么名字用**）。
     *
     * <h2>⚠️⚠️ 为什么不能复用 {@link #visibleProjects}</h2>
     * <p>{@link #visibleProjects} 有两个会造成<strong>静默缺失</strong>的性质：
     * <ol>
     *   <li>它<strong>最多返回 {@value #VISIBLE_LIMIT} 个</strong> ——
     *       项目数超过上限的租户里，一个已确认的关联可能<strong>恰好不在前 500 个</strong>，
     *       于是界面显示「已确认」却<strong>没有项目名</strong>；</li>
     *   <li>它按<strong>当前用户</strong>的可见性过滤 ——
     *       关联是<strong>别人</strong>确认的时候，名字同样会缺失。</li>
     * </ol>
     * <p>⚠️ 而「这个应用属于哪个项目」正是「应用」页最要紧的一列
     * （{@code 07-ui-pages} §2.5）。
     * <p><strong>判据：「建议」可以受可见性限制（建议错了会误导），
     * 而「已确认的事实」必须能显示出来。</strong>
     *
     * <p>⚠️ 与 {@link #visibleProjects} 一样：<strong>空集合必须在进 facade 之前短路</strong> ——
     * {@code findAllByIds} 拿到空集合会报错（M11 交付时给 M06 加
     * {@code findAllByTenant} 就是因为同一个坑）。
     *
     * <p><strong>失败降级为空映射</strong>：界面显示 {@code #12}（设计 §2.10）。
     *
     * @param tenantId   租户标识
     * @param projectIds 项目标识集合
     * @return 项目快照（**缺失的标识被忽略**）；查询失败时为空列表
     */
    public List<ProjectSnapshot> projectsByIds(long tenantId, Collection<Long> projectIds) {
        if (projectIds == null || projectIds.isEmpty()) {
            return List.of();
        }
        try {
            return projectQueryFacade.findAllByIds(tenantId, projectIds);
        } catch (DataAccessException failure) {
            // 读路径降级：界面显示「项目 #12」（§2.10），而列表本身照常打开
            log.warn("批量查询项目名失败，降级为空（租户 {}，{} 个标识）",
                    tenantId, projectIds.size(), failure);
            return List.of();
        }
    }

    /**
     * 执行一次<strong>写判定</strong>用的门面调用，失败翻译成 503 并保留 {@code cause}。
     *
     * @param action 动作描述（进错误文案）
     * @param call   门面调用
     * @param <T>    返回类型
     * @return 调用结果
     * @throws NexoraException 调用失败（503）
     */
    private <T> T callStrict(String action, Supplier<T> call) {
        try {
            return call.get();
        } catch (DataAccessException failure) {
            throw new NexoraException(
                    ResourceErrorCode.RESOURCE_DEPENDENCY_UNAVAILABLE,
                    "项目模块调用失败（" + action + "），无法校验关联目标，已拒绝该操作",
                    failure);
        }
    }
}

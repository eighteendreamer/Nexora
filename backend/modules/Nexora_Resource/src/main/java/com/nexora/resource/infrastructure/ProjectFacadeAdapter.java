package com.nexora.resource.infrastructure;

import com.nexora.project.api.ProjectQueryFacade;
import com.nexora.project.api.ProjectSnapshot;
import com.nexora.project.api.ProjectVisibilityFacade;
import com.nexora.project.api.VisibleProjects;
import java.util.Collection;
import java.util.List;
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
 */
@Component
public class ProjectFacadeAdapter {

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
     * @param tenantId 租户标识
     * @param userId   用户标识（{@code 0} 表示不可用 —— 此时返回空）
     * @return 候选项目；不可用时为空列表
     */
    public List<ProjectSnapshot> visibleProjects(long tenantId, long userId) {
        if (userId <= 0) {
            // ⚠️ 拿不到用户 → **返回空候选**（而不是「全部项目」）——
            //    「建议」宁可没有，也不能建议用户打不开的项目
            return List.of();
        }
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
     * @param tenantId   租户标识
     * @param projectIds 项目标识集合
     * @return 项目快照（**缺失的标识被忽略**）
     */
    public List<ProjectSnapshot> projectsByIds(long tenantId, Collection<Long> projectIds) {
        if (projectIds == null || projectIds.isEmpty()) {
            return List.of();
        }
        return projectQueryFacade.findAllByIds(tenantId, projectIds);
    }
}

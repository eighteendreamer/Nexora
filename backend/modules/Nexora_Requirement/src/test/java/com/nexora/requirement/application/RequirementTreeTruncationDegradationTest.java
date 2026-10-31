package com.nexora.requirement.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.nexora.core.common.response.Degradation;
import com.nexora.project.api.ProjectQueryFacade;
import com.nexora.project.api.ProjectVisibilityFacade;
import com.nexora.requirement.application.query.RequirementTreeView;
import com.nexora.requirement.domain.repository.RequirementRepository;
import com.nexora.requirement.infrastructure.ProjectFacadeAdapter;
import com.nexora.requirement.infrastructure.RequirementSettings;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

/**
 * 需求树的<strong>节点数保护</strong>必须发它自己的 `impact`，不能借用「可见项目过多」那个。
 *
 * <h2>缺陷形态（O-67，2026-10-31 登记 / 2026-11-01 修）</h2>
 *
 * <p>M07 的 {@code truncatedDegradation()} 有<strong>两个调用点</strong>，触发条件完全不同：
 *
 * <table border="1">
 *   <caption>两个截断来源</caption>
 *   <tr><th>来源</th><th>触发条件</th><th>用户该做什么</th></tr>
 *   <tr>
 *     <td>{@code RequirementAccessGuard#listVisibility}</td>
 *     <td><b>可见项目</b>数超过 {@code visible-project.limit}</td>
 *     <td>用「项目」筛选器指定一个项目</td>
 *   </tr>
 *   <tr>
 *     <td>{@code RequirementHierarchyQueryService#treeDegradations}</td>
 *     <td><b>需求树节点</b>数超过 {@code requirement.tree.node-limit}</td>
 *     <td><b>逐层展开</b>（本页已在某个项目内，「按项目筛选」没有意义）</td>
 *   </tr>
 * </table>
 *
 * <p>而实现里两处<strong>共用</strong> {@code VISIBLE_SCOPE_TRUNCATED}，文案统一是
 * 「你可见的项目过多，本次列表已收窄为「与我相关的需求」」——于是在需求树页面上，
 * <strong>系统对用户说了一件没有发生的事</strong>，而且给出的下一步动作是错的
 * （树页面本来就只属于一个项目，不存在「可见项目过多」）。
 *
 * <h2>判据（成对）</h2>
 *
 * <ol>
 *   <li>树被截断 ⇒ 恰好一条降级，`impact` 是 {@code TREE_TRUNCATED}；</li>
 *   <li>该 `impact` <strong>不等于</strong>适配器给「可见项目过多」用的那个
 *       —— 只断言第 1 条会在「两个常量恰好同值」时假绿；</li>
 *   <li>未截断 / 空树 ⇒ 一条都没有（反向对照，防「无条件发降级」）。</li>
 * </ol>
 */
class RequirementTreeTruncationDegradationTest {

    private static final String TREE_IMPACT = "TREE_TRUNCATED";
    private static final String VISIBLE_SCOPE_IMPACT = "VISIBLE_SCOPE_TRUNCATED";

    private final ProjectFacadeAdapter projectAdapter = new ProjectFacadeAdapter(
            provider(mock(ProjectQueryFacade.class)),
            provider(mock(ProjectVisibilityFacade.class)));

    private final RequirementHierarchyQueryService service = new RequirementHierarchyQueryService(
            mock(RequirementAccessGuard.class),
            mock(RequirementRepository.class),
            mock(RequirementSettings.class));

    @Test
    @DisplayName("树被截断：发 TREE_TRUNCATED，一条，且 hint 指向「逐层展开」")
    void 树截断发自己的impact() {
        List<Degradation> degradations =
                service.treeDegradations(new RequirementTreeView(List.of(), 5000L, true));

        assertThat(degradations).hasSize(1);
        Degradation degradation = degradations.get(0);
        assertThat(degradation.impact()).isEqualTo(TREE_IMPACT);
        // hint 是用户能看到的唯一指引：必须说「逐层展开」，不能说「按项目筛选」
        // （本页已经在某个项目内，那句话没有指涉对象）。
        assertThat(degradation.hint()).contains("逐层展开");
        assertThat(degradation.hint()).doesNotContain("按项目筛选");
    }

    @Test
    @DisplayName("★ 成对：树的 impact 必须与「可见项目过多」那个不同")
    void 两个截断来源的impact必须不同() {
        String visibleScopeImpact = projectAdapter.truncatedDegradation().impact();
        String treeImpact = service.treeDegradations(new RequirementTreeView(List.of(), 5000L, true))
                .get(0)
                .impact();

        // 两个来源对用户的下一步动作不同 ⇒ impact 必须不同，否则前端只能给同一句文案。
        assertThat(treeImpact).isNotEqualTo(visibleScopeImpact);
        assertThat(visibleScopeImpact).isEqualTo(VISIBLE_SCOPE_IMPACT);
    }

    @Test
    @DisplayName("未截断时不得凭空产生降级（反向对照）")
    void 未截断时为空() {
        assertThat(service.treeDegradations(new RequirementTreeView(List.of(), 10L, false))).isEmpty();
    }

    @Test
    @DisplayName("树为 null 时为空（控制器可能传 null）")
    void 空树为空() {
        assertThat(service.treeDegradations(null)).isEmpty();
    }

    private static <T> ObjectProvider<T> provider(T value) {
        @SuppressWarnings("unchecked")
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(value);
        return provider;
    }
}

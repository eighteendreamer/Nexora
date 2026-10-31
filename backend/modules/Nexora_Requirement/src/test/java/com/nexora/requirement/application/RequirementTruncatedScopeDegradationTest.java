package com.nexora.requirement.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.nexora.core.common.response.Degradation;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.tenant.TenantContext;
import com.nexora.project.api.ProjectQueryFacade;
import com.nexora.project.api.ProjectVisibilityFacade;
import com.nexora.project.api.VisibleProjects;
import com.nexora.requirement.domain.model.RequirementVisibility;
import com.nexora.requirement.domain.repository.RequirementRepository;
import com.nexora.requirement.domain.service.RequirementAccessPolicy;
import com.nexora.requirement.infrastructure.OrganizationFacadeAdapter;
import com.nexora.requirement.infrastructure.ProjectFacadeAdapter;
import com.nexora.requirement.infrastructure.RequirementSettings;
import com.nexora.requirement.infrastructure.SystemFacadeAdapter;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 「可见项目被截断」在<strong>需求池</strong>里必须真的产生一条降级记录。
 *
 * <h2>缺陷形态（2026-10-31，第一百五十三轮）</h2>
 *
 * <p>M07 的 {@code truncatedDegradation()} <strong>只有一个调用点</strong>：
 * {@code RequirementHierarchyQueryService#treeDegradations} —— 它的触发条件是
 * <strong>需求树节点数超过上限</strong>，与「可见项目过多」是<strong>两件事</strong>。
 *
 * <p>而 {@link RequirementAccessGuard#degradations()} 的注释写着「由读用例在解析出
 * {@code truncated} 之后追加」—— <strong>需求池列表没有追加</strong>。
 * 于是「可见项目超过上限 → 列表被收窄成与我相关的需求」这件事
 * 在界面上<strong>没有任何提示</strong>，短列表与「系统里只有这些需求」完全一样。
 *
 * <h2>⚠️ 为什么需要请求上下文</h2>
 *
 * <p>降级记录走 {@code DegradationCollector}（请求级属性），非 HTTP 线程里
 * {@code record} 是空操作。不挂 {@link ServletRequestAttributes} 的话，
 * 本类会「怎么改都不红」—— 那是假绿。
 */
class RequirementTruncatedScopeDegradationTest {

    private static final long TENANT = 7L;
    private static final long USER = 42L;
    private static final int LIMIT = 200;
    private static final String TRUNCATED_IMPACT = "VISIBLE_SCOPE_TRUNCATED";

    private ProjectVisibilityFacade visibilityFacade;
    private RequirementAccessGuard guard;

    @BeforeEach
    void setUp() {
        TenantContext.set(String.valueOf(TENANT));
        RequestContextHolder.setRequestAttributes(
                new ServletRequestAttributes(new MockHttpServletRequest()));

        visibilityFacade = mock(ProjectVisibilityFacade.class);
        ProjectFacadeAdapter projectAdapter = new ProjectFacadeAdapter(
                provider(mock(ProjectQueryFacade.class)), provider(visibilityFacade));

        CurrentOperatorResolver operatorResolver = mock(CurrentOperatorResolver.class);
        when(operatorResolver.resolve()).thenReturn(String.valueOf(USER));

        RequirementSettings settings = mock(RequirementSettings.class);
        when(settings.visibleProjectLimit(TENANT)).thenReturn(LIMIT);

        guard = new RequirementAccessGuard(
                mock(RequirementRepository.class),
                projectAdapter,
                mock(OrganizationFacadeAdapter.class),
                mock(SystemFacadeAdapter.class),
                operatorResolver,
                mock(RequirementAccessPolicy.class),
                settings);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    @DisplayName("可见项目被截断：需求池的可见性带降级记录，且仍收窄为「与我相关」")
    void 截断时必须产生一条截断降级() {
        when(visibilityFacade.visibleProjects(anyLong(), anyLong(), anyInt()))
                .thenReturn(new VisibleProjects(false, List.of(101L, 102L), true));

        RequirementVisibility visibility = guard.listVisibility();

        // ① 收窄动作本身仍然成立（不能为了「有提示」把收窄去掉）
        assertThat(visibility.truncated()).isTrue();

        // ② 降级记录必须出现
        assertThat(impacts()).contains(TRUNCATED_IMPACT);
    }

    @Test
    @DisplayName("未截断时不得凭空产生截断降级（反向对照）")
    void 未截断时不得产生截断降级() {
        when(visibilityFacade.visibleProjects(anyLong(), anyLong(), anyInt()))
                .thenReturn(new VisibleProjects(false, List.of(101L), false));

        guard.listVisibility();

        assertThat(impacts()).doesNotContain(TRUNCATED_IMPACT);
    }

    @Test
    @DisplayName("治理者（不受限）永不产生截断降级")
    void 治理者不产生截断降级() {
        when(visibilityFacade.visibleProjects(anyLong(), anyLong(), anyInt()))
                .thenReturn(VisibleProjects.all());

        guard.listVisibility();

        assertThat(impacts()).doesNotContain(TRUNCATED_IMPACT);
    }

    /**
     * 项目内列表（{@code projectRequirements}）与详情走的 {@code visibility()}
     * <strong>不得</strong>记录截断降级 —— 它们由 URL 指定项目，
     * 明确「不受 {@code visible-project.limit} 影响」。
     */
    @Test
    @DisplayName("项目内路径（visibility）不产生截断降级")
    void 项目内路径不产生截断降级() {
        when(visibilityFacade.visibleProjects(anyLong(), anyLong(), anyInt()))
                .thenReturn(new VisibleProjects(false, List.of(101L), true));

        RequirementVisibility visibility = guard.visibility();

        assertThat(visibility.truncated()).isTrue();
        assertThat(impacts()).doesNotContain(TRUNCATED_IMPACT);
    }

    private List<String> impacts() {
        return guard.degradations().stream().map(Degradation::impact).toList();
    }

    private static <T> ObjectProvider<T> provider(T value) {
        @SuppressWarnings("unchecked")
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(value);
        return provider;
    }
}

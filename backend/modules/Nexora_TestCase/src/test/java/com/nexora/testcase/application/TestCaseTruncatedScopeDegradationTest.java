package com.nexora.testcase.application;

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
import com.nexora.testcase.domain.repository.TestCaseRepository;
import com.nexora.testcase.domain.repository.TestProjectRepository;
import com.nexora.testcase.infrastructure.OrganizationFacadeAdapter;
import com.nexora.testcase.infrastructure.ProjectFacadeAdapter;
import com.nexora.testcase.infrastructure.RequirementFacadeAdapter;
import com.nexora.testcase.infrastructure.TaskFacadeAdapter;
import com.nexora.testcase.infrastructure.TestCaseSettings;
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
 * 「可见项目被截断」必须<strong>真的</strong>产生一条降级记录（池视图）。
 *
 * <h2>缺陷形态（2026-10-31）</h2>
 *
 * <p>M06 的 {@code VisibleProjects.truncated = true} 表示「可见项目超过上限，
 * 集合不完整」。契约要求调用方<strong>必须降级</strong>，不能当完整集合用。
 *
 * <p>⚠️ 实测：{@code ProjectFacadeAdapter#truncatedDegradation()} <strong>零调用方</strong>；
 * 本类的 {@code degradations()} 注释写着「由读用例在解析出 {@code truncated} 之后追加」，
 * 而<strong>没有任何读用例追加</strong>。于是池视图（{@code GET /api/v1/testcases}）
 * 只覆盖 M06 给出的<strong>那一部分</strong>项目，界面上却没有任何提示 ——
 * 「只看到一部分用例」与「系统里只有这些用例」完全一样。
 *
 * <p>⚠️ 与 M08 的差别（也是本模块 {@code hint} 必须改的原因）：M08 在截断时把可见性
 * 收窄成「与我相关的任务」（{@code TaskVisibility.truncatedToSelf}），
 * <strong>本模块没有这个动作</strong> —— 用例没有「分配给我」的概念。原 {@code hint}
 * 照抄了 M08 的「已按「与我相关」过滤」，那是对用户说了一句没发生的事。
 *
 * <h2>⚠️ 为什么需要请求上下文</h2>
 *
 * <p>降级记录走 {@code DegradationCollector}（请求级属性），非 HTTP 线程里
 * {@code record} 是空操作。不挂 {@link ServletRequestAttributes} 的话，
 * 本类会「怎么改都不红」—— 那是假绿。
 */
class TestCaseTruncatedScopeDegradationTest {

    private static final long TENANT = 7L;
    private static final long USER = 42L;
    private static final int LIMIT = 200;
    private static final String TRUNCATED_IMPACT = "VISIBLE_SCOPE_TRUNCATED";

    private ProjectVisibilityFacade visibilityFacade;
    private TestCaseAccessGuard guard;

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

        TestCaseSettings settings = mock(TestCaseSettings.class);
        when(settings.visibleProjectLimit(TENANT)).thenReturn(LIMIT);

        guard = new TestCaseAccessGuard(
                mock(TestCaseRepository.class),
                mock(TestProjectRepository.class),
                projectAdapter,
                mock(OrganizationFacadeAdapter.class),
                mock(RequirementFacadeAdapter.class),
                mock(TaskFacadeAdapter.class),
                operatorResolver,
                settings);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    @DisplayName("可见项目被截断：池视图的可见性带降级记录")
    void 截断时必须产生一条截断降级() {
        when(visibilityFacade.visibleProjects(anyLong(), anyLong(), anyInt()))
                .thenReturn(new VisibleProjects(false, List.of(101L, 102L), true));

        VisibleProjects visible = guard.listVisibleProjects();

        // ① 可见集合本身仍是「部分集合」（降级不改变查询条件，只补一条说明）
        assertThat(visible.truncated()).isTrue();
        assertThat(visible.projectIds()).containsExactly(101L, 102L);

        // ② 降级记录必须出现
        assertThat(impacts()).contains(TRUNCATED_IMPACT);
    }

    @Test
    @DisplayName("未截断时不得凭空产生截断降级（反向对照）")
    void 未截断时不得产生截断降级() {
        when(visibilityFacade.visibleProjects(anyLong(), anyLong(), anyInt()))
                .thenReturn(new VisibleProjects(false, List.of(101L), false));

        guard.listVisibleProjects();

        assertThat(impacts()).doesNotContain(TRUNCATED_IMPACT);
    }

    @Test
    @DisplayName("治理者（不受限）永不产生截断降级")
    void 治理者不产生截断降级() {
        when(visibilityFacade.visibleProjects(anyLong(), anyLong(), anyInt()))
                .thenReturn(VisibleProjects.all());

        guard.listVisibleProjects();

        assertThat(impacts()).doesNotContain(TRUNCATED_IMPACT);
    }

    /**
     * 项目内列表（{@code listByProject} / {@code listByTestProject}）用的
     * {@link TestCaseAccessGuard#visibleProjectIds()} <strong>不得</strong>记录截断降级。
     *
     * <p>那些视图由 URL 指定项目、已经过 {@code requireProjectReadable}，
     * 不存在「列表被收窄」这回事 —— 在那里挂这条降级就是一句假话。
     */
    @Test
    @DisplayName("项目内列表（visibleProjectIds）不产生截断降级")
    void 项目内列表不产生截断降级() {
        when(visibilityFacade.visibleProjects(anyLong(), anyLong(), anyInt()))
                .thenReturn(new VisibleProjects(false, List.of(101L), true));

        guard.visibleProjectIds();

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

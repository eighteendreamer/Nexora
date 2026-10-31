package com.nexora.task.application;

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
import com.nexora.task.domain.model.TaskVisibility;
import com.nexora.task.domain.repository.TaskRepository;
import com.nexora.task.domain.service.TaskAccessPolicy;
import com.nexora.task.infrastructure.OrganizationFacadeAdapter;
import com.nexora.task.infrastructure.ProjectFacadeAdapter;
import com.nexora.task.infrastructure.RequirementFacadeAdapter;
import com.nexora.task.infrastructure.SystemFacadeAdapter;
import com.nexora.task.infrastructure.TaskSettings;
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
 * 「可见项目被截断」必须<strong>真的</strong>产生一条降级记录。
 *
 * <h2>这个缺陷长什么样（2026-10-31）</h2>
 *
 * <p>契约 {@code 04-api-contract.md} §1.7 把「可见项目过多」列为<strong>条件性</strong>降级：
 * M06 的 {@code VisibleProjects.truncated = true} 时，调用方<strong>必须</strong>降级，
 * 不能把它当成完整集合。本模块的降级动作是
 * {@link TaskVisibility#truncatedToSelf}（列表收窄为「与我相关的任务」）。
 *
 * <p>⚠️ 而实测：{@code ProjectFacadeAdapter#truncatedDegradation()} <strong>零调用方</strong>。
 * 本类的 {@code degradations()} 注释写着「由读用例在解析出 {@code truncated} 之后追加」，
 * {@code TaskQueryService#list} 的 Javadoc 也逐字写着「额外追加一条降级记录」——
 * <strong>两处都写了，一处都没做</strong>。后果：
 *
 * <ul>
 *   <li>用户可见项目超过上限时，任务池<strong>静默</strong>只返回其中一部分项目里的任务；</li>
 *   <li>前端那条「你可见的项目过多，本次列表已收窄…」的提示<strong>永远不出现</strong>
 *       （它等的是一个后端从不发送的 {@code impact}）；</li>
 *   <li>于是「列表变短了」与「系统里只有这些任务」在界面上<strong>完全一样</strong>——
 *       这正是本仓反复修的同一类病：<strong>拿不到证据时不要陈述事实</strong>。</li>
 * </ul>
 *
 * <h2>为什么在守卫层测，而不是在适配器层</h2>
 *
 * <p>适配器的 {@code truncatedDegradation()} 一直是正确的 —— 它只是<strong>没人调用</strong>。
 * 适配器测试证明不了「有没有调用方」，只有从守卫入口
 * （{@link TaskAccessGuard#listVisibility()}）走一遍、再看
 * {@link TaskAccessGuard#degradations()} 里有没有它，才证明这条链是通的。
 *
 * <h2>⚠️ 为什么需要请求上下文</h2>
 *
 * <p>降级记录走 {@code DegradationCollector}（请求级属性），非 HTTP 线程里
 * {@code record} 是<strong>空操作</strong>。这里显式挂一个
 * {@link ServletRequestAttributes}，否则本类会「怎么改都不红」—— 那是假绿。
 */
class TaskTruncatedScopeDegradationTest {

    private static final long TENANT = 7L;
    private static final long USER = 42L;
    private static final int LIMIT = 200;
    private static final String TRUNCATED_IMPACT = "VISIBLE_SCOPE_TRUNCATED";

    private ProjectVisibilityFacade visibilityFacade;
    private ProjectFacadeAdapter projectAdapter;
    private TaskAccessGuard guard;

    @BeforeEach
    void setUp() {
        TenantContext.set(String.valueOf(TENANT));
        // 请求上下文：没有它 DegradationCollector.record 是空操作，测试会假绿
        RequestContextHolder.setRequestAttributes(
                new ServletRequestAttributes(new MockHttpServletRequest()));

        visibilityFacade = mock(ProjectVisibilityFacade.class);
        projectAdapter = new ProjectFacadeAdapter(
                provider(mock(ProjectQueryFacade.class)), provider(visibilityFacade));

        CurrentOperatorResolver operatorResolver = mock(CurrentOperatorResolver.class);
        when(operatorResolver.resolve()).thenReturn(String.valueOf(USER));

        TaskSettings settings = mock(TaskSettings.class);
        when(settings.visibleProjectLimit(TENANT)).thenReturn(LIMIT);

        guard = new TaskAccessGuard(
                mock(TaskRepository.class),
                projectAdapter,
                mock(OrganizationFacadeAdapter.class),
                mock(SystemFacadeAdapter.class),
                mock(RequirementFacadeAdapter.class),
                operatorResolver,
                mock(TaskAccessPolicy.class),
                settings);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    @DisplayName("可见项目被截断：列表用的可见性带降级记录，且条件确实收窄为「与我相关」")
    void 截断时必须产生一条截断降级() {
        when(visibilityFacade.visibleProjects(anyLong(), anyLong(), anyInt()))
                .thenReturn(new VisibleProjects(false, List.of(101L, 102L), true));

        TaskVisibility visibility = guard.listVisibility();

        // ① 收窄动作本身仍然成立（不能为了「有提示」把收窄去掉）
        assertThat(visibility.truncated()).isTrue();

        // ② 降级记录必须出现 —— 否则界面上的短列表与「确实只有这些」无法区分
        assertThat(impacts()).contains(TRUNCATED_IMPACT);
    }

    @Test
    @DisplayName("未截断时不得凭空产生截断降级（反向对照）")
    void 未截断时不得产生截断降级() {
        when(visibilityFacade.visibleProjects(anyLong(), anyLong(), anyInt()))
                .thenReturn(new VisibleProjects(false, List.of(101L), false));

        TaskVisibility visibility = guard.listVisibility();

        assertThat(visibility.truncated()).isFalse();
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
     * 详情路径（{@code visibility()}）<strong>不得</strong>产生截断降级。
     *
     * <p>详情页没有「列表被收窄」这回事 —— 在那里挂一条「本次列表只覆盖一部分项目」
     * 就是一句假话。这条用例钉住「只给列表用的入口」这个设计。
     */
    @Test
    @DisplayName("详情路径（visibility）不产生截断降级")
    void 详情路径不产生截断降级() {
        when(visibilityFacade.visibleProjects(anyLong(), anyLong(), anyInt()))
                .thenReturn(new VisibleProjects(false, List.of(101L), true));

        TaskVisibility visibility = guard.visibility();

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

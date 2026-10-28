package com.nexora.requirement.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.Degradation;
import com.nexora.core.common.response.DegradationCollector;
import com.nexora.project.api.ProjectQueryFacade;
import com.nexora.project.api.ProjectVisibilityFacade;
import com.nexora.requirement.domain.RequirementErrorCode;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * M06 门面调用失败时的错误翻译（需求模块）。
 *
 * <p><strong>守的缺陷（真实存在于本轮修复前）</strong>：{@code ProjectFacadeAdapter}
 * 只判断「Bean 是否存在」，<strong>没有捕获任何 {@code DataAccessException}</strong>。
 * 于是运行期故障时：
 * <ul>
 *   <li>写路径冒到全局处理器变成 <strong>500</strong>，而契约 §1.7.2 与错误码定义
 *       （{@code REQUIREMENT_PROJECT_UNAVAILABLE}「M06 的 Facade 调用失败」）要求 <strong>503</strong>；</li>
 *   <li>读路径不产生 {@code degradations}，前端只能看到「空列表」却不知道原因。</li>
 * </ul>
 *
 * <p><strong>两类失败必须分开</strong>（与 M02/M04 的适配器同一条判据）：
 * 门面<strong>抛出</strong> = 调用失败；门面<strong>返回空 / false</strong> = 有效答案
 * （项目不存在 → 404，项目已归档 → 409）。把后者也翻成 503 会让用户去等一个
 * 永远不会恢复的「故障」。
 *
 * <p><strong>另一条边界</strong>：{@code isProjectVisible} 是读路径里的<strong>判定</strong>入口，
 * 调用方把 {@code false} 翻译成 404。它失败时<strong>不能</strong>返回 {@code false}——
 * 那会把「项目模块挂了」说成「这个项目不存在」。
 */
class ProjectFacadeAdapterErrorTranslationTest {

    private static <T> ObjectProvider<T> provider(T value) {
        @SuppressWarnings("unchecked")
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(value);
        return provider;
    }

    private static ProjectFacadeAdapter adapter(ProjectQueryFacade query,
                                                ProjectVisibilityFacade visibility) {
        return new ProjectFacadeAdapter(provider(query), provider(visibility));
    }

    private static ProjectQueryFacade brokenQuery() {
        ProjectQueryFacade facade = mock(ProjectQueryFacade.class);
        DataAccessException failure = new DataAccessResourceFailureException("project 库不可用");
        when(facade.findById(anyLong(), anyLong())).thenThrow(failure);
        when(facade.isProjectWritable(anyLong(), anyLong())).thenThrow(failure);
        when(facade.projectRoleOf(anyLong(), anyLong(), anyLong())).thenThrow(failure);
        when(facade.findAllByIds(anyLong(), org.mockito.ArgumentMatchers.any()))
                .thenThrow(failure);
        return facade;
    }

    private static ProjectVisibilityFacade brokenVisibility() {
        ProjectVisibilityFacade facade = mock(ProjectVisibilityFacade.class);
        DataAccessException failure = new DataAccessResourceFailureException("project 库不可用");
        when(facade.visibleProjects(anyLong(), anyLong(), anyInt())).thenThrow(failure);
        when(facade.isProjectVisible(anyLong(), anyLong(), anyLong())).thenThrow(failure);
        return facade;
    }

    @AfterEach
    void clearRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    private static void bindRequest() {
        RequestContextHolder.setRequestAttributes(
                new ServletRequestAttributes(new MockHttpServletRequest()));
    }

    // ── 写路径：调用失败 → 503 ────────────────────────────────────────────

    @Test
    void 写路径查询项目失败按503拒绝并保留根因() {
        ProjectQueryFacade query = brokenQuery();

        assertThatThrownBy(() -> adapter(query, mock(ProjectVisibilityFacade.class))
                .requireVisibleProject(7L, 5L))
                .isInstanceOfSatisfying(NexoraException.class, error -> {
                    assertThat(error.getErrorCode())
                            .isEqualTo(RequirementErrorCode.REQUIREMENT_PROJECT_UNAVAILABLE);
                    assertThat(error.getCause()).isInstanceOf(DataAccessException.class);
                });
    }

    @Test
    void 写路径查询项目可写性失败按503拒绝而不是报已归档() {
        ProjectQueryFacade query = brokenQuery();

        assertThatThrownBy(() -> adapter(query, mock(ProjectVisibilityFacade.class))
                .requireWritableProject(7L, 5L))
                .as("报 409「项目已归档」会让用户去恢复归档，而真正的问题是项目模块挂了")
                .isInstanceOfSatisfying(NexoraException.class, error ->
                        assertThat(error.getErrorCode())
                                .isEqualTo(RequirementErrorCode.REQUIREMENT_PROJECT_UNAVAILABLE));
    }

    @Test
    void 项目不存在仍是404而不是503() {
        ProjectQueryFacade query = mock(ProjectQueryFacade.class);
        when(query.findById(anyLong(), anyLong())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> adapter(query, mock(ProjectVisibilityFacade.class))
                .requireVisibleProject(7L, 5L))
                .as("门面返回空是有效答案（项目不存在），不是依赖故障")
                .isInstanceOfSatisfying(NexoraException.class, error ->
                        assertThat(error.getErrorCode())
                                .isEqualTo(RequirementErrorCode.REQUIREMENT_PROJECT_NOT_FOUND));
    }

    @Test
    void 项目已归档仍是409而不是503() {
        ProjectQueryFacade query = mock(ProjectQueryFacade.class);
        when(query.isProjectWritable(anyLong(), anyLong())).thenReturn(false);

        assertThatThrownBy(() -> adapter(query, mock(ProjectVisibilityFacade.class))
                .requireWritableProject(7L, 5L))
                .isInstanceOfSatisfying(NexoraException.class, error ->
                        assertThat(error.getErrorCode())
                                .isEqualTo(RequirementErrorCode.REQUIREMENT_PROJECT_ARCHIVED));
    }

    @Test
    void 写路径失败不产生降级记录() {
        // 写路径是拒绝，不是降级：记一条「已降级」会让响应里出现与事实相反的提示
        assertThatThrownBy(() -> adapter(brokenQuery(), mock(ProjectVisibilityFacade.class))
                .requireVisibleProject(7L, 5L))
                .isInstanceOf(NexoraException.class);

        assertThat(DegradationCollector.collected()).isEmpty();
    }

    // ── 读路径：调用失败 → 降级 + degradations ─────────────────────────────

    @Test
    void 读路径可见范围查询失败降级为空并进入degradations() {
        bindRequest();
        ProjectFacadeAdapter adapter =
                adapter(mock(ProjectQueryFacade.class), brokenVisibility());

        assertThat(adapter.visibleProjects(7L, 9L, 100).projectIds())
                .as("失败方向必须指向「什么都看不见」，不能是 all()")
                .isEmpty();
        assertThat(adapter.visibleProjects(7L, 9L, 100).unrestricted()).isFalse();

        assertThat(adapter.degradations())
                .extracting(Degradation::impact)
                .contains("VISIBLE_SCOPE_UNAVAILABLE");
    }

    @Test
    void 读路径项目角色查询失败降级为空并进入degradations() {
        bindRequest();
        ProjectFacadeAdapter adapter =
                adapter(brokenQuery(), mock(ProjectVisibilityFacade.class));

        assertThat(adapter.projectRoleOf(7L, 5L, 9L)).isEmpty();

        assertThat(adapter.degradations())
                .as("myRole 为空会让按钮消失，必须告诉前端是降级而不是「你不是成员」")
                .extracting(Degradation::impact)
                .contains("PROJECT_ROLE_READ_FAILED");
    }

    @Test
    void 读路径项目信息查询失败降级为空并进入degradations() {
        bindRequest();
        ProjectFacadeAdapter adapter =
                adapter(brokenQuery(), mock(ProjectVisibilityFacade.class));

        assertThat(adapter.findProjectQuietly(7L, 5L)).isEmpty();
        assertThat(adapter.projectNames(7L, List.of(5L, 6L))).isEqualTo(Map.of());
        assertThat(adapter.isProjectWritable(7L, 5L)).isFalse();

        assertThat(adapter.degradations())
                .extracting(Degradation::impact)
                .contains("PROJECT_READ_FAILED");
    }

    @Test
    void 项目可见性判定失败按503拒绝而不是报项目不存在() {
        assertThatThrownBy(() -> adapter(mock(ProjectQueryFacade.class), brokenVisibility())
                .isProjectVisible(7L, 9L, 5L))
                .as("返回 false 会被调用方翻译成 404，等于说「这个项目不存在」")
                .isInstanceOfSatisfying(NexoraException.class, error ->
                        assertThat(error.getErrorCode())
                                .isEqualTo(RequirementErrorCode.REQUIREMENT_PROJECT_UNAVAILABLE));
    }

    @Test
    void 三类运行期降级互不吞并且与装配期记录并存() {
        // 降级按 dependency + impact 去重：共用同一个 impact 会让提示取决于调用顺序
        bindRequest();
        ProjectFacadeAdapter adapter =
                adapter(brokenQuery(), brokenVisibility());

        adapter.visibleProjects(7L, 9L, 100);
        adapter.projectRoleOf(7L, 5L, 9L);
        adapter.findProjectQuietly(7L, 5L);

        assertThat(adapter.degradations())
                .extracting(Degradation::impact)
                .containsExactlyInAnyOrder(
                        "VISIBLE_SCOPE_UNAVAILABLE",
                        "PROJECT_ROLE_READ_FAILED",
                        "PROJECT_READ_FAILED");
    }
}

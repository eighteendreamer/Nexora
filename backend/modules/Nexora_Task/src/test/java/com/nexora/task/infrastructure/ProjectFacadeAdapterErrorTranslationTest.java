package com.nexora.task.infrastructure;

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
import com.nexora.task.api.TaskApiErrorCode;
import com.nexora.task.domain.TaskErrorCode;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * M06 门面<strong>调用失败</strong>时的错误翻译与降级（任务模块）。
 *
 * <p>守的是「门面 Bean 在、调用抛 {@link DataAccessException}」这一分支：
 * M06 的 {@code ProjectQueryFacadeImpl} / {@code ProjectVisibilityFacadeImpl}
 * <strong>不做</strong>异常翻译，读库失败时把 Spring 的数据访问异常原样抛给调用方。
 * 本适配器此前只判断 Bean 是否存在，于是这条分支一路冒到全局处理器变成 <strong>500</strong>，
 * 而契约 §1.7 首句写的是「而不是 500」。
 *
 * <p><strong>三个方向必须分开</strong>：
 * <ul>
 *   <li>写路径（{@code require*}）：拒绝，503 并保留根因；</li>
 *   <li>读路径（{@code find*Quietly} 等）：降级为空 + {@code degradations}；</li>
 *   <li>{@link ProjectFacadeAdapter#isProjectVisible}：<strong>判定</strong>入口，
 *       失败抛 503——返回 {@code false} 会被调用方翻译成 404「项目不存在」。</li>
 * </ul>
 *
 * <p>只捕 {@code DataAccessException}：项目禁止 {@code catch RuntimeException}
 * （checkstyle IllegalCatch），且把编程错误包成 503 会掩盖真实缺陷。
 */
class ProjectFacadeAdapterErrorTranslationTest {

    private static final long TENANT = 7L;
    private static final long USER = 42L;
    private static final long PROJECT = 100L;

    @AfterEach
    void clearRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    /** 绑定一个请求上下文，让 {@code DegradationCollector} 真正收集。 */
    private static void bindRequest() {
        RequestContextHolder.setRequestAttributes(
                new ServletRequestAttributes(new MockHttpServletRequest()));
    }

    private static <T> ObjectProvider<T> provider(T value) {
        @SuppressWarnings("unchecked")
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(value);
        return provider;
    }

    private static ProjectFacadeAdapter adapter(
            ProjectQueryFacade query, ProjectVisibilityFacade visibility) {
        return new ProjectFacadeAdapter(provider(query), provider(visibility));
    }

    private static ProjectFacadeAdapter adapter(ProjectQueryFacade query) {
        return adapter(query, mock(ProjectVisibilityFacade.class));
    }

    private static List<String> impacts() {
        return DegradationCollector.collected().stream()
                .map(Degradation::impact)
                .toList();
    }

    // ── 写路径：拒绝（503） ───────────────────────────────────────────────

    @Test
    void 写路径读取项目失败按503拒绝并保留根因() {
        ProjectQueryFacade query = mock(ProjectQueryFacade.class);
        DataAccessException failure = new DataAccessResourceFailureException("库不可用");
        when(query.findById(anyLong(), anyLong())).thenThrow(failure);

        assertThatThrownBy(() -> adapter(query).requireVisibleProject(TENANT, PROJECT))
                .isInstanceOfSatisfying(NexoraException.class, error -> {
                    assertThat(error.getErrorCode())
                            .isEqualTo(TaskApiErrorCode.API_DEPENDENCY_MISSING);
                    assertThat(error.getErrorCode().httpStatus())
                            .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(error.getCause()).isSameAs(failure);
                });
    }

    @Test
    void 写路径项目不存在仍报404而不是503() {
        ProjectQueryFacade query = mock(ProjectQueryFacade.class);
        when(query.findById(TENANT, PROJECT)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> adapter(query).requireVisibleProject(TENANT, PROJECT))
                .isInstanceOfSatisfying(NexoraException.class, error ->
                        assertThat(error.getErrorCode())
                                .isEqualTo(TaskErrorCode.TASK_PROJECT_NOT_FOUND));
    }

    @Test
    void 写路径项目已归档仍报409而不是503() {
        ProjectQueryFacade query = mock(ProjectQueryFacade.class);
        when(query.isProjectWritable(TENANT, PROJECT)).thenReturn(false);

        assertThatThrownBy(() -> adapter(query).requireWritableProject(TENANT, PROJECT))
                .isInstanceOfSatisfying(NexoraException.class, error ->
                        assertThat(error.getErrorCode())
                                .isEqualTo(TaskErrorCode.TASK_PROJECT_ARCHIVED));
    }

    @Test
    void 写路径校验可写性失败时报503而不是已归档() {
        ProjectQueryFacade query = mock(ProjectQueryFacade.class);
        when(query.isProjectWritable(anyLong(), anyLong()))
                .thenThrow(new DataAccessResourceFailureException("库不可用"));

        // ⚠️ 关键：M06 把「不存在」与「已归档」都压成 false，若这里降级成 false，
        //    一次依赖故障会被报成 409「项目已归档」——一个不存在的事实。
        assertThatThrownBy(() -> adapter(query).requireWritableProject(TENANT, PROJECT))
                .isInstanceOfSatisfying(NexoraException.class, error ->
                        assertThat(error.getErrorCode())
                                .isEqualTo(TaskApiErrorCode.API_DEPENDENCY_MISSING));
    }

    @Test
    void 写路径校验标签归属失败时报503而不是标签不属于该项目() {
        ProjectQueryFacade query = mock(ProjectQueryFacade.class);
        when(query.labelsOf(anyLong(), anyLong()))
                .thenThrow(new DataAccessResourceFailureException("库不可用"));

        // ⚠️ 关键：若这里复用读路径（降级为空列表），每个**合法**标签都会被判成
        //    「标签不属于该项目」（400）——用户会以为自己的标签坏了。
        assertThatThrownBy(() -> adapter(query)
                .requireLabelsInProject(TENANT, PROJECT, List.of(1L, 2L)))
                .isInstanceOfSatisfying(NexoraException.class, error ->
                        assertThat(error.getErrorCode())
                                .isEqualTo(TaskApiErrorCode.API_DEPENDENCY_MISSING));
    }

    @Test
    void 写路径校验迭代归属失败时报503而不是迭代不属于该项目() {
        ProjectQueryFacade query = mock(ProjectQueryFacade.class);
        when(query.cyclesOf(anyLong(), anyLong()))
                .thenThrow(new DataAccessResourceFailureException("库不可用"));

        assertThatThrownBy(() -> adapter(query).requireCycleInProject(TENANT, PROJECT, 9L))
                .isInstanceOfSatisfying(NexoraException.class, error ->
                        assertThat(error.getErrorCode())
                                .isEqualTo(TaskApiErrorCode.API_DEPENDENCY_MISSING));
    }

    @Test
    void 写路径拒绝时不产生降级记录() {
        bindRequest();
        ProjectQueryFacade query = mock(ProjectQueryFacade.class);
        when(query.findById(anyLong(), anyLong()))
                .thenThrow(new DataAccessResourceFailureException("库不可用"));

        assertThatThrownBy(() -> adapter(query).requireVisibleProject(TENANT, PROJECT))
                .isInstanceOf(NexoraException.class);
        // 写请求已经整体失败，响应里不会带 data，也就不需要 degradations。
        // 这条反向断言防的是「为了补降级而顺手在写路径也 record」——
        // 那会让同一个失败同时表现为「拒绝」与「降级」，语义自相矛盾。
        assertThat(impacts()).isEmpty();
    }

    // ── 读路径：降级 ─────────────────────────────────────────────────────

    @Test
    void 可见范围读取失败时降级为看不见并记录独立impact() {
        bindRequest();
        ProjectVisibilityFacade visibility = mock(ProjectVisibilityFacade.class);
        when(visibility.visibleProjects(anyLong(), anyLong(), anyInt()))
                .thenThrow(new DataAccessResourceFailureException("库不可用"));

        var visible = adapter(mock(ProjectQueryFacade.class), visibility)
                .visibleProjects(TENANT, USER, 200);

        assertThat(visible.unrestricted()).isFalse();
        assertThat(visible.projectIds()).isEmpty();
        assertThat(impacts()).containsExactly("VISIBLE_SCOPE_UNAVAILABLE");
    }

    @Test
    void 项目快照读取失败时降级为空并记录() {
        bindRequest();
        ProjectQueryFacade query = mock(ProjectQueryFacade.class);
        when(query.findById(anyLong(), anyLong()))
                .thenThrow(new DataAccessResourceFailureException("库不可用"));

        assertThat(adapter(query).findProjectQuietly(TENANT, PROJECT)).isEmpty();
        assertThat(impacts()).containsExactly("PROJECT_READ_FAILED");
    }

    @Test
    void 标签读取失败时返回空Optional而不是空列表() {
        bindRequest();
        ProjectQueryFacade query = mock(ProjectQueryFacade.class);
        when(query.labelsOf(anyLong(), anyLong()))
                .thenThrow(new DataAccessResourceFailureException("库不可用"));

        // ⚠️ 「读不到」与「项目没有标签」必须可区分：都返回空列表会让详情页
        //    把每个标签渲染成「已删除」——一句凭空的断言。
        assertThat(adapter(query).findLabelsQuietly(TENANT, PROJECT)).isEmpty();
        assertThat(impacts()).containsExactly("LINK_METADATA_UNRESOLVED");
    }

    @Test
    void 标签读取成功但确实没有标签时返回存在但为空() {
        ProjectQueryFacade query = mock(ProjectQueryFacade.class);
        when(query.labelsOf(TENANT, PROJECT)).thenReturn(List.of());

        assertThat(adapter(query).findLabelsQuietly(TENANT, PROJECT))
                .contains(List.of());
    }

    @Test
    void 成员读取失败时返回空Optional并记录() {
        bindRequest();
        ProjectQueryFacade query = mock(ProjectQueryFacade.class);
        when(query.membersOf(anyLong(), anyLong()))
                .thenThrow(new DataAccessResourceFailureException("库不可用"));

        assertThat(adapter(query).findMembersQuietly(TENANT, PROJECT)).isEmpty();
        assertThat(impacts()).containsExactly("PROJECT_MEMBER_READ_FAILED");
    }

    @Test
    void 角色读取失败时降级为空并记录() {
        bindRequest();
        ProjectQueryFacade query = mock(ProjectQueryFacade.class);
        when(query.projectRoleOf(anyLong(), anyLong(), anyLong()))
                .thenThrow(new DataAccessResourceFailureException("库不可用"));

        assertThat(adapter(query).projectRoleOf(TENANT, PROJECT, 5L)).isEmpty();
        assertThat(impacts()).containsExactly("PROJECT_ROLE_READ_FAILED");
    }

    @Test
    void 可写性读取失败时按不可写处理并记录() {
        bindRequest();
        ProjectQueryFacade query = mock(ProjectQueryFacade.class);
        when(query.isProjectWritable(anyLong(), anyLong()))
                .thenThrow(new DataAccessResourceFailureException("库不可用"));

        assertThat(adapter(query).isProjectWritable(TENANT, PROJECT)).isFalse();
        assertThat(impacts()).containsExactly("PROJECT_READ_FAILED");
    }

    // ── 判定入口：必须抛 503 ─────────────────────────────────────────────

    @Test
    void 可见性判定失败时抛503而不是返回不可见() {
        ProjectVisibilityFacade visibility = mock(ProjectVisibilityFacade.class);
        when(visibility.isProjectVisible(anyLong(), anyLong(), anyLong()))
                .thenThrow(new DataAccessResourceFailureException("库不可用"));

        // ⚠️ 返回 false 会被 TaskAccessGuard#requireProjectReadable 翻译成 404
        //    「项目不存在或无权访问」——用户会去找管理员要权限，而真相是模块挂了。
        assertThatThrownBy(() -> adapter(mock(ProjectQueryFacade.class), visibility)
                .isProjectVisible(TENANT, USER, PROJECT))
                .isInstanceOfSatisfying(NexoraException.class, error ->
                        assertThat(error.getErrorCode())
                                .isEqualTo(TaskApiErrorCode.API_DEPENDENCY_MISSING));
    }

    @Test
    void 可见性门面缺失时判定入口也抛503() {
        ProjectVisibilityFacade missing = null;

        assertThatThrownBy(() -> adapter(mock(ProjectQueryFacade.class), missing)
                .isProjectVisible(TENANT, USER, PROJECT))
                .isInstanceOfSatisfying(NexoraException.class, error ->
                        assertThat(error.getErrorCode())
                                .isEqualTo(TaskApiErrorCode.API_DEPENDENCY_MISSING));
    }

    // ── 去重与共存 ───────────────────────────────────────────────────────

    @Test
    void 三个读降级的impact互不吞并() {
        bindRequest();
        ProjectQueryFacade query = mock(ProjectQueryFacade.class);
        when(query.findById(anyLong(), anyLong()))
                .thenThrow(new DataAccessResourceFailureException("boom"));
        when(query.labelsOf(anyLong(), anyLong()))
                .thenThrow(new DataAccessResourceFailureException("boom"));
        when(query.projectRoleOf(anyLong(), anyLong(), anyLong()))
                .thenThrow(new DataAccessResourceFailureException("boom"));

        ProjectFacadeAdapter adapter = adapter(query);
        adapter.findProjectQuietly(TENANT, PROJECT);
        adapter.findLabelsQuietly(TENANT, PROJECT);
        adapter.projectRoleOf(TENANT, PROJECT, 5L);

        // 若三者共用一个 impact，去重会只剩一条，前端就只能看到其中一种缺失。
        assertThat(impacts()).containsExactlyInAnyOrder(
                "PROJECT_READ_FAILED", "LINK_METADATA_UNRESOLVED", "PROJECT_ROLE_READ_FAILED");
    }

    @Test
    void 运行期降级与装配期降级并存() {
        bindRequest();
        ProjectQueryFacade query = mock(ProjectQueryFacade.class);
        when(query.labelsOf(anyLong(), anyLong()))
                .thenThrow(new DataAccessResourceFailureException("boom"));
        // 可见性门面缺失 ⇒ 装配期就有一条 DEPENDENCY_UNAVAILABLE
        ProjectFacadeAdapter adapter = adapter(query, null);

        adapter.findLabelsQuietly(TENANT, PROJECT);

        assertThat(adapter.degradations()).extracting(Degradation::impact)
                .containsExactlyInAnyOrder("DEPENDENCY_UNAVAILABLE", "LINK_METADATA_UNRESOLVED");
    }

    @Test
    void 编程错误不被翻译成503() {
        ProjectQueryFacade query = mock(ProjectQueryFacade.class);
        NullPointerException programmingError = new NullPointerException("拼写错误");
        when(query.findById(anyLong(), anyLong())).thenThrow(programmingError);

        assertThatThrownBy(() -> adapter(query).requireVisibleProject(TENANT, PROJECT))
                .isSameAs(programmingError);
    }
}

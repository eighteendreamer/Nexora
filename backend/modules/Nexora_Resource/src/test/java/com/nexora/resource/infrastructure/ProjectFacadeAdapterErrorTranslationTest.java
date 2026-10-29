package com.nexora.resource.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.project.api.ProjectQueryFacade;
import com.nexora.project.api.ProjectSnapshot;
import com.nexora.project.api.ProjectVisibilityFacade;
import com.nexora.project.api.VisibleProjects;
import com.nexora.resource.domain.ResourceErrorCode;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;

/**
 * M06 门面调用失败时的错误翻译（资源模块）。
 *
 * <p>本适配器同时服务<strong>读</strong>与<strong>写判定</strong>：
 * <ul>
 *   <li>读：列表页的建议候选（{@link ProjectFacadeAdapter#visibleProjects}）、
 *       已确认关联的项目名（{@link ProjectFacadeAdapter#projectsByIds}）。
 *       失败<strong>降级为空</strong>——设计 §2.10 规定「项目名显示 {@code #12}」；</li>
 *   <li>写判定：确认关联前校验目标项目（{@link ProjectFacadeAdapter#requireVisibleProject}）。
 *       失败<strong>503</strong>。</li>
 * </ul>
 *
 * <p>可达性：M06 的 {@code ProjectQueryFacadeImpl} / {@code ProjectVisibilityFacadeImpl}
 * <strong>不做</strong>数据访问异常翻译，读库失败原样抛出。此前本适配器<strong>零捕获</strong>，
 * 于是「门面在、调用失败」会冒到 {@code GlobalExceptionHandler} 的兜底分支变成 <strong>500</strong>。
 *
 * <p><strong>写判定为什么不能降级</strong>：见
 * {@link #写判定查询失败报503而非400目标项目不存在()} 的注释。
 */
class ProjectFacadeAdapterErrorTranslationTest {

    private static final long TENANT = 7L;
    private static final long USER = 100L;
    private static final long PROJECT = 55L;

    private static DataAccessResourceFailureException boom() {
        return new DataAccessResourceFailureException("模拟 M06 读库失败");
    }

    private static ProjectFacadeAdapter adapter(
            ProjectQueryFacade query, ProjectVisibilityFacade visibility) {
        return new ProjectFacadeAdapter(query, visibility);
    }

    // ---------------------------------------------------------------- 写判定：503

    @Test
    @DisplayName("写判定查询失败：503 而非 400「目标项目不存在」")
    void 写判定查询失败报503而非400目标项目不存在() {
        ProjectQueryFacade query = mock(ProjectQueryFacade.class);
        ProjectVisibilityFacade visibility = mock(ProjectVisibilityFacade.class);
        when(visibility.visibleProjects(anyLong(), anyLong(), anyInt())).thenThrow(boom());
        ProjectFacadeAdapter adapter = adapter(query, visibility);

        assertThatThrownBy(() -> adapter.requireVisibleProject(TENANT, USER, PROJECT))
                .isInstanceOfSatisfying(NexoraException.class, exception -> {
                    // ⚠️ 必须是 503：降级成空 Optional 会被 confirmLink 翻成
                    //    RESOURCE_PROJECT_NOT_FOUND（400「关联的目标项目不存在」）——
                    //    用户会去核对一个本来正确的项目 id，或怀疑自己没有权限。
                    assertThat(exception.getErrorCode())
                            .isEqualTo(ResourceErrorCode.RESOURCE_DEPENDENCY_UNAVAILABLE);
                    assertThat(exception.getErrorCode().httpStatus())
                            .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(exception.getCause())
                            .isInstanceOf(DataAccessResourceFailureException.class);
                });
    }

    @Test
    @DisplayName("写判定在 unrestricted 分支查详情失败：仍 503")
    void 写判定Unrestricted分支失败仍503() {
        ProjectQueryFacade query = mock(ProjectQueryFacade.class);
        ProjectVisibilityFacade visibility = mock(ProjectVisibilityFacade.class);
        when(visibility.visibleProjects(anyLong(), anyLong(), anyInt()))
                .thenReturn(VisibleProjects.all());
        when(query.findById(anyLong(), anyLong())).thenThrow(boom());
        ProjectFacadeAdapter adapter = adapter(query, visibility);

        // 数据范围为 ALL 时也要确认项目确实存在，这一步同样不能降级：
        // 降级成空会被报成「项目不存在」，而真相是查库失败
        assertThatThrownBy(() -> adapter.requireVisibleProject(TENANT, USER, PROJECT))
                .isInstanceOfSatisfying(NexoraException.class, exception ->
                        assertThat(exception.getErrorCode())
                                .isEqualTo(ResourceErrorCode.RESOURCE_DEPENDENCY_UNAVAILABLE));
    }

    @Test
    @DisplayName("目标项目存在但不在可见范围内：返回空（有效业务答案，不报 503）")
    void 目标项目不可见返回空而非503() {
        ProjectQueryFacade query = mock(ProjectQueryFacade.class);
        ProjectVisibilityFacade visibility = mock(ProjectVisibilityFacade.class);
        when(visibility.visibleProjects(anyLong(), anyLong(), anyInt()))
                .thenReturn(new VisibleProjects(false, List.of(1L, 2L), false));
        ProjectFacadeAdapter adapter = adapter(query, visibility);

        assertThat(adapter.requireVisibleProject(TENANT, USER, PROJECT)).isEmpty();
        // 「不可见」是正常结果，不该白跑一次 findById
        verifyNoInteractions(query);
    }

    @Test
    @DisplayName("目标项目可见且存在：返回快照")
    void 目标项目可见返回快照() {
        ProjectQueryFacade query = mock(ProjectQueryFacade.class);
        ProjectVisibilityFacade visibility = mock(ProjectVisibilityFacade.class);
        when(visibility.visibleProjects(anyLong(), anyLong(), anyInt()))
                .thenReturn(new VisibleProjects(false, List.of(PROJECT), false));
        when(query.findById(anyLong(), anyLong()))
                .thenReturn(Optional.of(mock(ProjectSnapshot.class)));
        ProjectFacadeAdapter adapter = adapter(query, visibility);

        assertThat(adapter.requireVisibleProject(TENANT, USER, PROJECT)).isPresent();
    }

    @Test
    @DisplayName("写判定拿不到用户：直接返回空且不调门面")
    void 写判定无用户短路() {
        ProjectQueryFacade query = mock(ProjectQueryFacade.class);
        ProjectVisibilityFacade visibility = mock(ProjectVisibilityFacade.class);
        ProjectFacadeAdapter adapter = adapter(query, visibility);

        assertThat(adapter.requireVisibleProject(TENANT, 0L, PROJECT)).isEmpty();
        // 拿不到用户就证明不了可见性——这是「拒绝」而不是「故障」，
        // 因此返回空（最终报 400 项目不可见），不报 503
        verifyNoInteractions(visibility, query);
    }

    // ---------------------------------------------------------------- 读路径：降级

    @Test
    @DisplayName("读路径查可见项目失败：降级为空列表")
    void 查可见项目失败降级为空() {
        ProjectQueryFacade query = mock(ProjectQueryFacade.class);
        ProjectVisibilityFacade visibility = mock(ProjectVisibilityFacade.class);
        when(visibility.visibleProjects(anyLong(), anyLong(), anyInt())).thenThrow(boom());
        ProjectFacadeAdapter adapter = adapter(query, visibility);

        // 列表页照常打开，只是暂时没有建议；方向是「更少」，不会越权
        assertThat(adapter.visibleProjects(TENANT, USER)).isEmpty();
    }

    @Test
    @DisplayName("读路径批量查项目名失败：降级为空列表（界面显示 #12）")
    void 批量查项目名失败降级为空() {
        ProjectQueryFacade query = mock(ProjectQueryFacade.class);
        ProjectVisibilityFacade visibility = mock(ProjectVisibilityFacade.class);
        when(query.findAllByIds(anyLong(), anyCollection())).thenThrow(boom());
        ProjectFacadeAdapter adapter = adapter(query, visibility);

        assertThat(adapter.projectsByIds(TENANT, List.of(1L, 2L))).isEmpty();
    }

    @Test
    @DisplayName("读路径确实没有可见项目：不算降级，返回空")
    void 没有可见项目返回空() {
        ProjectQueryFacade query = mock(ProjectQueryFacade.class);
        ProjectVisibilityFacade visibility = mock(ProjectVisibilityFacade.class);
        when(visibility.visibleProjects(anyLong(), anyLong(), anyInt()))
                .thenReturn(VisibleProjects.none());
        ProjectFacadeAdapter adapter = adapter(query, visibility);

        assertThat(adapter.visibleProjects(TENANT, USER)).isEmpty();
        // 空 id 集不能在进 facade 之前漏过去：findAllByIds 拿到空集合会报错
        verifyNoInteractions(query);
    }

    @Test
    @DisplayName("读路径无用户：短路返回空且不调门面")
    void 读路径无用户短路() {
        ProjectQueryFacade query = mock(ProjectQueryFacade.class);
        ProjectVisibilityFacade visibility = mock(ProjectVisibilityFacade.class);
        ProjectFacadeAdapter adapter = adapter(query, visibility);

        assertThat(adapter.visibleProjects(TENANT, 0L)).isEmpty();
        assertThat(adapter.projectsByIds(TENANT, List.of())).isEmpty();
        verifyNoInteractions(visibility, query);
    }

    @Test
    @DisplayName("unrestricted 走 findAllByTenant（projectIds 为空不能走 findAllByIds）")
    void unrestricted走按租户查询() {
        ProjectQueryFacade query = mock(ProjectQueryFacade.class);
        ProjectVisibilityFacade visibility = mock(ProjectVisibilityFacade.class);
        when(visibility.visibleProjects(anyLong(), anyLong(), anyInt()))
                .thenReturn(VisibleProjects.all());
        when(query.findAllByTenant(anyLong(), anyInt())).thenReturn(List.of());
        ProjectFacadeAdapter adapter = adapter(query, visibility);

        adapter.visibleProjects(TENANT, USER);

        // unrestricted=true 时 projectIds 是空的（表示「不加过滤」），
        // 走 findAllByIds 会因空集合报错——数据范围 ALL 的用户会静默看不到任何建议
        org.mockito.Mockito.verify(query).findAllByTenant(anyLong(), anyInt());
        org.mockito.Mockito.verify(query, org.mockito.Mockito.never())
                .findAllByIds(anyLong(), anyCollection());
    }

    @Test
    @DisplayName("编程错误不被翻译成 503")
    void 编程错误不翻译() {
        ProjectQueryFacade query = mock(ProjectQueryFacade.class);
        ProjectVisibilityFacade visibility = mock(ProjectVisibilityFacade.class);
        when(visibility.visibleProjects(anyLong(), anyLong(), anyInt()))
                .thenThrow(new IllegalStateException("这不是数据访问异常"));
        ProjectFacadeAdapter adapter = adapter(query, visibility);

        // 只捕具体的数据访问异常：宽泛捕获 RuntimeException 会把缺陷伪装成「依赖不可用」
        assertThatThrownBy(() -> adapter.requireVisibleProject(TENANT, USER, PROJECT))
                .isInstanceOf(IllegalStateException.class);
    }
}
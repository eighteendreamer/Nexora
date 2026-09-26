package com.nexora.project.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.project.api.ProjectApiErrorCode;
import com.nexora.project.api.VisibleProjects;
import com.nexora.project.application.ProjectAccessGuard;
import com.nexora.project.domain.model.Project;
import com.nexora.project.domain.model.ProjectCode;
import com.nexora.project.domain.model.ProjectName;
import com.nexora.project.domain.model.ProjectQuery;
import com.nexora.project.domain.model.ProjectStatus;
import com.nexora.project.domain.model.ProjectVisibility;
import com.nexora.project.domain.repository.ProjectRepository;
import java.util.List;
import java.util.stream.LongStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * {@link ProjectVisibilityFacadeImpl} 的单元测试。
 *
 * <p>它验证三件事：
 *
 * <ol>
 *   <li><strong>分支正确</strong>：{@code ALL} → 不受限（不查库）；{@code NONE} → 空范围；
 *       受限 → 可见 id 集合；超过 limit → {@code truncated = true}；</li>
 *   <li><strong>复用的是守卫给出的可见性</strong>：门面把 {@code guard.visibilityOf(...)}
 *       的返回值<strong>原样</strong>交给仓储（同一实例、同一组方法），
 *       因此与项目列表的结果不可能不一致——这是本门面最核心的约束；</li>
 *   <li><strong>参数防御</strong>：非法参数立刻失败，而不是退化成「空结果」。
 *       注意 {@code tenantId = 0} <strong>不是</strong>非法参数——它是平台保留租户
 *       （O-19 决议：允许查询，返回空集），单独由 {@code 租户零返回空集} 覆盖；</li>
 * </ol>
 */
@ExtendWith(MockitoExtension.class)
class ProjectVisibilityFacadeImplTest {

    private static final long TENANT_ID = 9_500_401L;
    /** 平台保留租户，与 {@code Role.PLATFORM_TENANT_ID} 一致（O-19）。 */
    private static final long PLATFORM_TENANT_ID = 0L;
    private static final long USER_ID = 4_200_001L;
    private static final long ORGANIZATION_ID = 7_700_001L;

    @Mock
    private ProjectAccessGuard guard;

    @Mock
    private ProjectRepository projectRepository;

    private ProjectVisibilityFacadeImpl facade;

    @BeforeEach
    void setUp() {
        facade = new ProjectVisibilityFacadeImpl(guard, projectRepository);
    }

    @Test
    @DisplayName("数据范围为 ALL 时返回不受限范围且不查库")
    void 不受限时不查库() {
        when(guard.visibilityOf(TENANT_ID, USER_ID)).thenReturn(ProjectVisibility.all());

        VisibleProjects result = facade.visibleProjects(TENANT_ID, USER_ID, 100);

        assertThat(result.unrestricted()).isTrue();
        assertThat(result.projectIds()).isEmpty();
        assertThat(result.truncated()).isFalse();
        verifyNoInteractions(projectRepository);
    }

    @Test
    @DisplayName("数据范围为 NONE 时返回空范围且不查库")
    void 不可见时不查库() {
        when(guard.visibilityOf(TENANT_ID, USER_ID)).thenReturn(ProjectVisibility.none());

        VisibleProjects result = facade.visibleProjects(TENANT_ID, USER_ID, 100);

        assertThat(result.unrestricted()).isFalse();
        assertThat(result.projectIds()).isEmpty();
        assertThat(result.truncated()).isFalse();
        verifyNoInteractions(projectRepository);
    }

    @Test
    @DisplayName("受限范围返回可见项目 id，未超过 limit 时不标记截断")
    void 受限范围返回可见项目() {
        ProjectVisibility visibility = ProjectVisibility.organization(List.of(ORGANIZATION_ID));
        when(guard.visibilityOf(TENANT_ID, USER_ID)).thenReturn(visibility);
        when(projectRepository.query(eq(TENANT_ID), any(ProjectQuery.class), eq(visibility)))
                .thenReturn(List.of(project(11L), project(12L)));
        when(projectRepository.count(eq(TENANT_ID), any(ProjectQuery.class), eq(visibility)))
                .thenReturn(2L);

        VisibleProjects result = facade.visibleProjects(TENANT_ID, USER_ID, 10);

        assertThat(result.unrestricted()).isFalse();
        assertThat(result.projectIds()).containsExactly(11L, 12L);
        assertThat(result.truncated()).isFalse();
    }

    @Test
    @DisplayName("可见项目超过 limit 时按 limit 截断并标记 truncated")
    void 超过上限时截断() {
        ProjectVisibility visibility = ProjectVisibility.organization(List.of(ORGANIZATION_ID));
        when(guard.visibilityOf(TENANT_ID, USER_ID)).thenReturn(visibility);
        when(projectRepository.query(eq(TENANT_ID), any(ProjectQuery.class), eq(visibility)))
                .thenReturn(List.of(project(11L), project(12L)));
        when(projectRepository.count(eq(TENANT_ID), any(ProjectQuery.class), eq(visibility)))
                .thenReturn(5L);

        VisibleProjects result = facade.visibleProjects(TENANT_ID, USER_ID, 2);

        assertThat(result.projectIds()).containsExactly(11L, 12L);
        assertThat(result.truncated()).isTrue();
    }

    @Test
    @DisplayName("可见项目超过单页上限时翻页收集，直到凑满 limit")
    void 跨页收集可见项目() {
        ProjectVisibility visibility = ProjectVisibility.departments(List.of(5L));
        when(guard.visibilityOf(TENANT_ID, USER_ID)).thenReturn(visibility);
        // 单页上限 100：limit = 150 → 第一页 100 条、第二页 50 条
        when(projectRepository.query(
                        eq(TENANT_ID), argThat(query -> query.pageNumber() == 1), eq(visibility)))
                .thenReturn(idsFrom(1L, 100));
        when(projectRepository.query(
                        eq(TENANT_ID), argThat(query -> query.pageNumber() == 2), eq(visibility)))
                .thenReturn(idsFrom(101L, 150));
        when(projectRepository.count(eq(TENANT_ID), any(ProjectQuery.class), eq(visibility)))
                .thenReturn(150L);

        VisibleProjects result = facade.visibleProjects(TENANT_ID, USER_ID, 150);

        assertThat(result.projectIds()).hasSize(150);
        assertThat(result.projectIds().get(0)).isEqualTo(1L);
        assertThat(result.projectIds().get(149)).isEqualTo(150L);
        assertThat(result.truncated()).isFalse();
    }

    @Test
    @DisplayName("把守卫解析出的可见性原样交给仓储（与项目列表同源）")
    void 复用守卫的可见性() {
        ProjectVisibility visibility = ProjectVisibility.self("4200001");
        when(guard.visibilityOf(TENANT_ID, USER_ID)).thenReturn(visibility);
        when(projectRepository.query(eq(TENANT_ID), any(ProjectQuery.class), eq(visibility)))
                .thenReturn(List.of(project(11L)));
        when(projectRepository.count(eq(TENANT_ID), any(ProjectQuery.class), eq(visibility)))
                .thenReturn(1L);

        facade.visibleProjects(TENANT_ID, USER_ID, 10);

        ArgumentCaptor<ProjectVisibility> captured = ArgumentCaptor.forClass(ProjectVisibility.class);
        verify(projectRepository).query(eq(TENANT_ID), any(ProjectQuery.class), captured.capture());
        // 同一实例：门面不重新推导可见性，避免与项目列表产生两套真相
        assertThat(captured.getValue()).isSameAs(visibility);
    }

    @Test
    @DisplayName("isProjectVisible 用守卫解析出的可见性判定")
    void 单项目可见性复用守卫() {
        ProjectVisibility visibility = ProjectVisibility.organization(List.of(ORGANIZATION_ID));
        when(guard.visibilityOf(TENANT_ID, USER_ID)).thenReturn(visibility);
        when(projectRepository.isVisible(TENANT_ID, 11L, visibility)).thenReturn(true);
        when(projectRepository.isVisible(TENANT_ID, 12L, visibility)).thenReturn(false);

        assertThat(facade.isProjectVisible(TENANT_ID, USER_ID, 11L)).isTrue();
        assertThat(facade.isProjectVisible(TENANT_ID, USER_ID, 12L)).isFalse();
    }

    @Test
    @DisplayName("非法参数立即失败，不退化成空结果")
    void 参数非法立即失败() {
        assertThatThrownBy(() -> facade.visibleProjects(-1L, USER_ID, 10))
                .isInstanceOf(NexoraException.class)
                .extracting(exception -> ((NexoraException) exception).getErrorCode())
                .isEqualTo(ProjectApiErrorCode.API_DEPENDENCY_MISSING);
        assertThatThrownBy(() -> facade.visibleProjects(TENANT_ID, 0L, 10))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> facade.visibleProjects(TENANT_ID, USER_ID, 0))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> facade.isProjectVisible(TENANT_ID, USER_ID, 0L))
                .isInstanceOf(NexoraException.class);
        verifyNoInteractions(guard, projectRepository);
    }

    @Test
    @DisplayName("O-19：租户 0 是合法入参，返回空集且不查库")
    void 租户零返回空集() {
        // 决议（2026-09-26）：允许租户 0 查询，返回空集。
        // 断言「不查库」是刻意的——空集是**平台租户下确实没有项目**这个事实，
        // 而不是「查询恰好返回空」的巧合。若实现改成透传查询，
        // 在租户 0 下会意外读到「所有无租户归属的行」（如果有），那是越权形状
        VisibleProjects visible = facade.visibleProjects(PLATFORM_TENANT_ID, USER_ID, 10);

        assertThat(visible.unrestricted())
                .as("必须返回受限空集，而不是 all()——all() 会让调用方查出全库项目")
                .isFalse();
        assertThat(visible.projectIds()).isEmpty();
        assertThat(visible.truncated())
                .as("空集不是「被截断」的结果，截断标记不能置位")
                .isFalse();
        // 与 isProjectVisible 必须一致，否则出现「列表空、详情却能打开」的静默越权
        assertThat(facade.isProjectVisible(PLATFORM_TENANT_ID, USER_ID, 11L)).isFalse();

        verifyNoInteractions(guard, projectRepository);
    }

    /**
     * 构造一个带标识的项目（其余字段与可见性判定无关）。
     *
     * @param id 项目标识
     * @return 项目
     */
    private static Project project(long id) {
        return new Project(
                id,
                TENANT_ID,
                ORGANIZATION_ID,
                new ProjectCode("P" + id),
                new ProjectName("项目 " + id),
                null,
                ProjectStatus.ACTIVE,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                0L);
    }

    /**
     * 构造一段连续标识的项目列表（含首尾）。
     *
     * @param from 起始标识
     * @param to   结束标识
     * @return 项目列表
     */
    private static List<Project> idsFrom(long from, long to) {
        return LongStream.rangeClosed(from, to)
                .mapToObj(ProjectVisibilityFacadeImplTest::project)
                .toList();
    }
}

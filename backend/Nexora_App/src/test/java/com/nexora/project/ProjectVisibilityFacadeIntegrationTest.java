package com.nexora.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

import com.nexora.AbstractIntegrationTest;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.tenant.TenantContext;
import com.nexora.iam.api.DataScopeSnapshot;
import com.nexora.iam.api.IamQueryFacade;
import com.nexora.project.api.ProjectVisibilityFacade;
import com.nexora.project.api.VisibleProjects;
import com.nexora.project.application.ProjectQueryService;
import com.nexora.project.application.query.ProjectListView;
import com.nexora.project.domain.model.Project;
import com.nexora.project.domain.model.ProjectCode;
import com.nexora.project.domain.model.ProjectName;
import com.nexora.project.domain.repository.ProjectRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link ProjectVisibilityFacade} 与项目列表的<strong>一致性</strong>集成测试。
 *
 * <p>它验证的是本门面最核心的约束：<strong>「同一个用户，门面给出的可见范围」
 * 与「项目列表给出的项目集合」必须一致</strong>。两处不一致的后果是——
 * M07 的需求页与 M06 的项目页对同一个人给出不同的可见范围，而<strong>两边都不报错</strong>，
 * 任何单元测试也发现不了（因为各自都是「正确」的）。
 *
 * <p>为此本测试<strong>同时</strong>调用两条真实路径并逐项比对：
 *
 * <pre>
 * 门面：ProjectVisibilityFacade.visibleProjects(...)
 *         → ProjectAccessGuard.visibilityOf(tenantId, userId)   ← 显式主体
 *         → ProjectRepository.query / count
 * 列表：ProjectQueryService.list(..., status=ALL)
 *         → ProjectAccessGuard.visibility()                    ← 上下文主体
 *         → ProjectRepository.query / count
 * </pre>
 *
 * <p>M03 的数据范围通过 {@link MockitoBean} 固定为受控快照，从而让用例可以稳定地
 * 分别覆盖 {@code ORGANIZATION}（按企业）、{@code SELF}（按本人）、{@code ALL}
 * （不受限）三种分支——否则要构造真实部门树与角色分配，且会重复 M03 的测试。
 *
 * <p><strong>为什么用 {@code status=ALL} 比对</strong>：可见性是<strong>状态无关</strong>的
 * （归档项目仍可读，只是默认不进列表）。因此与列表比对时要把默认的
 * 「只看 {@code ACTIVE}」放开，否则会把「状态过滤」误读成「可见性不一致」。
 */
@Transactional
class ProjectVisibilityFacadeIntegrationTest extends AbstractIntegrationTest {

    private static final long TENANT_ID = 9_500_501L;
    private static final long OTHER_TENANT_ID = 9_500_502L;
    private static final long ORGANIZATION_A = 7_700_101L;
    private static final long ORGANIZATION_B = 7_700_102L;
    private static final long USER_ID = 4_200_501L;
    private static final String OPERATOR = "system";

    @MockitoBean
    private IamQueryFacade iamQueryFacade;

    /**
     * 操作人解析器替换为 mock。
     *
     * <p>项目列表走的是「上下文主体」（{@code ProjectAccessGuard.visibility()}），
     * 而当前操作人来自 Sa-Token 会话——非 Web 的集成测试里没有请求上下文，
     * {@code StpUtil} 会抛「SaTokenContext 未初始化」。mock 让它返回
     * {@code null}（等价于匿名），从而让列表路径可被调用；
     * 数据范围已由 {@link #固定数据范围} 固定，因此「谁在调用」不影响结果。
     */
    @MockitoBean
    private CurrentOperatorResolver operatorResolver;

    @Autowired
    private ProjectVisibilityFacade visibilityFacade;

    @Autowired
    private ProjectQueryService projectQueryService;

    @Autowired
    private ProjectRepository projectRepository;

    /**
     * 让 M03 对任意主体返回同一个受控数据范围。
     *
     * @param snapshot 数据范围快照
     */
    private void 固定数据范围(DataScopeSnapshot snapshot) {
        when(iamQueryFacade.resolveDataScope(anyLong(), anyLong(), anyLong()))
                .thenReturn(Optional.of(snapshot));
    }

    /**
     * 建一个项目并返回其标识。
     *
     * @param tenantId       租户标识
     * @param organizationId 归属企业
     * @param code           项目编码
     * @param operator       创建人（{@code SELF} 数据范围的 {@code created_by} 依据）
     * @return 项目标识
     */
    private long 建项目(long tenantId, long organizationId, String code, String operator) {
        Project project = Project.create(
                tenantId, organizationId, new ProjectCode(code), new ProjectName("项目 " + code),
                null, null, null, null, operator);
        return projectRepository.save(project).id();
    }

    /**
     * 项目列表接口（{@code status=ALL}）给出的项目标识集合。
     *
     * @return 项目标识列表
     */
    private List<Long> 列表可见项目() {
        return projectQueryService.list(null, "ALL", null, null, null, 1, 100).items().stream()
                .map(ProjectListView::id)
                .toList();
    }

    @Test
    @DisplayName("按企业范围：门面给出的可见项目与项目列表完全一致")
    void 按企业范围与列表一致() {
        固定数据范围(new DataScopeSnapshot("ORGANIZATION", List.of(ORGANIZATION_A), List.of(), null));
        long 企业A项目 = 建项目(TENANT_ID, ORGANIZATION_A, "VF1", OPERATOR);
        建项目(TENANT_ID, ORGANIZATION_B, "VF2", OPERATOR);
        建项目(OTHER_TENANT_ID, ORGANIZATION_A, "VF3", OPERATOR);

        TenantContext.set(String.valueOf(TENANT_ID));
        try {
            VisibleProjects 门面 = visibilityFacade.visibleProjects(TENANT_ID, USER_ID, 1000);
            List<Long> 列表 = 列表可见项目();

            assertThat(门面.unrestricted()).isFalse();
            assertThat(门面.truncated()).isFalse();
            assertThat(门面.projectIds()).containsExactlyInAnyOrderElementsOf(列表);
            assertThat(门面.projectIds()).containsExactly(企业A项目);
        } finally {
            TenantContext.clear();
        }
    }

    @Test
    @DisplayName("按本人范围：门面与列表都只给出本人创建的项目")
    void 按本人范围与列表一致() {
        固定数据范围(new DataScopeSnapshot("SELF", List.of(), List.of(), USER_ID));
        long 我的项目 = 建项目(TENANT_ID, ORGANIZATION_A, "VF4", String.valueOf(USER_ID));
        建项目(TENANT_ID, ORGANIZATION_A, "VF5", "999999");

        TenantContext.set(String.valueOf(TENANT_ID));
        try {
            VisibleProjects 门面 = visibilityFacade.visibleProjects(TENANT_ID, USER_ID, 1000);

            assertThat(门面.projectIds()).containsExactlyInAnyOrderElementsOf(列表可见项目());
            assertThat(门面.projectIds()).containsExactly(我的项目);
        } finally {
            TenantContext.clear();
        }
    }

    @Test
    @DisplayName("不受限范围：门面标记 unrestricted，列表给出本租户全部项目")
    void 不受限范围与列表一致() {
        固定数据范围(new DataScopeSnapshot("ALL", List.of(), List.of(), null));
        long 项目一 = 建项目(TENANT_ID, ORGANIZATION_A, "VF6", OPERATOR);
        long 项目二 = 建项目(TENANT_ID, ORGANIZATION_B, "VF7", OPERATOR);
        建项目(OTHER_TENANT_ID, ORGANIZATION_A, "VF8", OPERATOR);

        TenantContext.set(String.valueOf(TENANT_ID));
        try {
            VisibleProjects 门面 = visibilityFacade.visibleProjects(TENANT_ID, USER_ID, 1000);

            assertThat(门面.unrestricted()).isTrue();
            assertThat(门面.truncated()).isFalse();
            // 不受限时不展开 id，等价于「本租户全部项目」——与列表（status=ALL）一致
            assertThat(列表可见项目()).containsExactlyInAnyOrder(项目一, 项目二);
        } finally {
            TenantContext.clear();
        }
    }

    @Test
    @DisplayName("可见项目超过 limit 时截断，但总数与列表一致")
    void 超过上限时截断() {
        固定数据范围(new DataScopeSnapshot("ORGANIZATION", List.of(ORGANIZATION_A), List.of(), null));
        建项目(TENANT_ID, ORGANIZATION_A, "VF9", OPERATOR);
        建项目(TENANT_ID, ORGANIZATION_A, "VF10", OPERATOR);

        TenantContext.set(String.valueOf(TENANT_ID));
        try {
            VisibleProjects 门面 = visibilityFacade.visibleProjects(TENANT_ID, USER_ID, 1);

            assertThat(门面.projectIds()).hasSize(1);
            assertThat(门面.truncated()).isTrue();
            assertThat(列表可见项目()).hasSize(2);
        } finally {
            TenantContext.clear();
        }
    }

    @Test
    @DisplayName("单个项目可见性判定与范围一致")
    void 单项目可见性与范围一致() {
        固定数据范围(new DataScopeSnapshot("ORGANIZATION", List.of(ORGANIZATION_A), List.of(), null));
        long 可见项目 = 建项目(TENANT_ID, ORGANIZATION_A, "VF11", OPERATOR);
        long 不可见项目 = 建项目(TENANT_ID, ORGANIZATION_B, "VF12", OPERATOR);

        assertThat(visibilityFacade.isProjectVisible(TENANT_ID, USER_ID, 可见项目)).isTrue();
        assertThat(visibilityFacade.isProjectVisible(TENANT_ID, USER_ID, 不可见项目)).isFalse();
    }
}

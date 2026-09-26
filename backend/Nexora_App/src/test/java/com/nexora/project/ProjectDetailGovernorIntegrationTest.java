package com.nexora.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

import com.nexora.AbstractIntegrationTest;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.tenant.TenantContext;
import com.nexora.iam.api.DataScopeSnapshot;
import com.nexora.iam.api.IamQueryFacade;
import com.nexora.project.adapter.input.web.dto.ProjectDetailResponse;
import com.nexora.project.adapter.input.web.dto.ProjectListItemResponse;
import com.nexora.project.application.ProjectQueryService;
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
 * 项目详情的<strong>治理者标记</strong>（{@code governor}）集成测试。
 *
 * <p>它守的是缺陷 O-25：后端按治理者规则（决策 D78）放行写操作，而项目详情
 * <strong>不返回该标记</strong>时，前端只能按 {@code myRole} 显隐按钮——
 * 于是租户管理员 / 平台方在自己有权操作的项目里<strong>所有写操作按钮都点不动，
 * 且没有任何错误信息</strong>。
 *
 * <p>三条断言各自守一个方向：
 *
 * <ol>
 *   <li><strong>数据范围为 {@code ALL} → {@code governor = true}</strong>：
 *       这是被挡住的那批用户；同时断言 {@code myRole} 仍为 {@code null}
 *       ——治理者不是成员，两者<strong>不合并</strong>；</li>
 *   <li><strong>普通成员（数据范围为 {@code SELF}）→ {@code governor = false}</strong>：
 *       不能因为「有写权限」就一律放行，否则界面会对无权的人显示按钮；</li>
 *   <li><strong>跨租户不得为 {@code true}</strong>：在租户 A 是治理者，
 *       不代表在租户 B 也是。治理者标记由<strong>当前租户</strong>的数据范围解析得出，
 *       这条断言防止将来有人把它改成「按用户全局判定」。</li>
 * </ol>
 *
 * <p>M03 的数据范围通过 {@link MockitoBean} 固定为受控快照（与
 * {@code ProjectVisibilityFacadeIntegrationTest} 同一做法）：要构造真实角色分配与
 * 数据范围会重复 M03 的测试，而本测试要守的是「M06 有没有如实把既有判定透出」。
 */
@Transactional
class ProjectDetailGovernorIntegrationTest extends AbstractIntegrationTest {

    private static final long TENANT_ID = 9_500_601L;
    private static final long OTHER_TENANT_ID = 9_500_602L;
    private static final long ORGANIZATION_ID = 7_700_201L;
    private static final long GOVERNOR_USER_ID = 4_200_601L;
    private static final long MEMBER_USER_ID = 4_200_602L;

    @MockitoBean
    private IamQueryFacade iamQueryFacade;

    @MockitoBean
    private CurrentOperatorResolver operatorResolver;

    @Autowired
    private ProjectQueryService projectQueryService;

    @Autowired
    private ProjectRepository projectRepository;

    /**
     * 固定「当前登录用户」。
     *
     * @param userId 用户标识
     */
    private void 以(long userId) {
        when(operatorResolver.resolve()).thenReturn(String.valueOf(userId));
    }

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
     * @param tenantId 租户标识
     * @param code     项目编码
     * @param operator 创建人（{@code SELF} 数据范围的 {@code created_by} 依据）
     * @return 项目标识
     */
    private long 建项目(long tenantId, String code, String operator) {
        Project project = Project.create(
                tenantId, ORGANIZATION_ID, new ProjectCode(code), new ProjectName("项目 " + code),
                null, null, null, null, operator);
        return projectRepository.save(project).id();
    }

    /**
     * 项目详情响应（走真实的查询用例与响应映射）。
     *
     * @param projectId 项目标识
     * @return 详情响应
     */
    private ProjectDetailResponse 详情(long projectId) {
        return ProjectDetailResponse.from(projectQueryService.detail(projectId, false));
    }

    @Test
    @DisplayName("数据范围为全部：详情返回 governor=true，且 myRole 仍为 null（治理者不是成员）")
    void 治理者详情标记为真() {
        固定数据范围(new DataScopeSnapshot("ALL", List.of(), List.of(), null));
        以(GOVERNOR_USER_ID);
        long projectId = 建项目(TENANT_ID, "GV1", "system");

        TenantContext.set(String.valueOf(TENANT_ID));
        try {
            ProjectDetailResponse 响应 = 详情(projectId);

            assertThat(响应.governor()).isTrue();
            // 治理者不是成员：myRole 如实为 null，两者不合并（否则「我的角色」会失真）
            assertThat(响应.myRole()).isNull();
        } finally {
            TenantContext.clear();
        }
    }

    @Test
    @DisplayName("普通成员（数据范围为仅本人）：详情返回 governor=false")
    void 普通成员详情标记为假() {
        固定数据范围(new DataScopeSnapshot("SELF", List.of(), List.of(), MEMBER_USER_ID));
        以(MEMBER_USER_ID);
        long projectId = 建项目(TENANT_ID, "GV2", String.valueOf(MEMBER_USER_ID));

        TenantContext.set(String.valueOf(TENANT_ID));
        try {
            assertThat(详情(projectId).governor()).isFalse();
        } finally {
            TenantContext.clear();
        }
    }

    @Test
    @DisplayName("跨租户：在租户 A 是治理者，不代表在租户 B 也是")
    void 跨租户不得为治理者() {
        以(GOVERNOR_USER_ID);
        // 租户 A：ALL（治理者）；租户 B：无生效分配 → M03 折叠为 SELF（fail-closed）
        when(iamQueryFacade.resolveDataScope(anyLong(), anyLong(), anyLong()))
                .thenAnswer(invocation -> {
                    long tenantId = invocation.getArgument(0);
                    if (tenantId == TENANT_ID) {
                        return Optional.of(new DataScopeSnapshot("ALL", List.of(), List.of(), null));
                    }
                    return Optional.of(new DataScopeSnapshot(
                            "SELF", List.of(), List.of(), GOVERNOR_USER_ID));
                });
        long 别的租户项目 = 建项目(OTHER_TENANT_ID, "GV3", String.valueOf(GOVERNOR_USER_ID));

        TenantContext.set(String.valueOf(TENANT_ID));
        try {
            assertThat(详情(建项目(TENANT_ID, "GV4", "system")).governor()).isTrue();
        } finally {
            TenantContext.clear();
        }

        TenantContext.set(String.valueOf(OTHER_TENANT_ID));
        try {
            // 项目可见（created_by 命中 SELF 分支），但治理者标记必须是 false
            assertThat(详情(别的租户项目).governor()).isFalse();
        } finally {
            TenantContext.clear();
        }
    }

    /**
     * 项目**列表**响应里的治理者标记。
     *
     * <p>与详情同源（都取自 {@code ProjectAccessGuard.governor()}），但列表项原先
     * <strong>没有该字段</strong>——于是「创建需求」对话框只能按 {@code myRole} 判断，
     * 对治理者误报「后端会拒绝创建」（O-25 的遗留部分，2026-09-26 修复）。
     * 这组断言守的就是「列表项也必须如实透出同一个事实」。
     *
     * <p>因为治理者是<strong>用户级事实</strong>，「每一项都相同」本身也是可断言的性质：
     * 只给第一项加字段、或按项目逐个推导出不同值，都会被下面第二条断言抓到。
     */

    @Test
    @DisplayName("列表：数据范围为全部时每一项 governor=true（且 myRole 仍为 null）")
    void 治理者列表每项都带标记() {
        固定数据范围(new DataScopeSnapshot("ALL", List.of(), List.of(), null));
        以(GOVERNOR_USER_ID);
        建项目(TENANT_ID, "GL1", "system");
        建项目(TENANT_ID, "GL2", "system");

        TenantContext.set(String.valueOf(TENANT_ID));
        try {
            List<ProjectListItemResponse> 列表 = 列表();

            assertThat(列表).isNotEmpty();
            // 每一项都为 true —— 治理者与具体项目无关，不存在「这个项目里我不是治理者」
            assertThat(列表).allSatisfy(item -> assertThat(item.governor()).isTrue());
            // 治理者不是成员：myRole 如实为 null，两字段不合并
            assertThat(列表).allSatisfy(item -> assertThat(item.myRole()).isNull());
        } finally {
            TenantContext.clear();
        }
    }

    @Test
    @DisplayName("列表：普通成员（仅本人）每一项 governor=false")
    void 普通成员列表每项标记为假() {
        固定数据范围(new DataScopeSnapshot("SELF", List.of(), List.of(), MEMBER_USER_ID));
        以(MEMBER_USER_ID);
        建项目(TENANT_ID, "GL3", String.valueOf(MEMBER_USER_ID));

        TenantContext.set(String.valueOf(TENANT_ID));
        try {
            List<ProjectListItemResponse> 列表 = 列表();

            assertThat(列表).isNotEmpty();
            assertThat(列表).allSatisfy(item -> assertThat(item.governor()).isFalse());
        } finally {
            TenantContext.clear();
        }
    }

    /**
     * 当前租户下的项目列表（走真实的查询用例与响应映射）。
     *
     * @return 列表项响应
     */
    private List<ProjectListItemResponse> 列表() {
        return projectQueryService
                .list(null, "ACTIVE", null, null, null, 1, 50)
                .items()
                .stream()
                .map(ProjectListItemResponse::from)
                .toList();
    }
}

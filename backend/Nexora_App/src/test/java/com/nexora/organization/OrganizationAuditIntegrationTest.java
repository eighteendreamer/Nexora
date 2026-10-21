package com.nexora.organization;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.AbstractIntegrationTest;
import com.nexora.core.tenant.TenantContext;
import com.nexora.organization.application.DepartmentCommandService;
import com.nexora.organization.application.InvitationCommandService;
import com.nexora.organization.application.OrganizationCommandService;
import com.nexora.organization.application.TeamCommandService;
import com.nexora.organization.application.command.CreateDepartmentCommand;
import com.nexora.organization.application.command.CreateOrganizationCommand;
import com.nexora.organization.application.command.CreateTeamCommand;
import com.nexora.organization.application.command.SendInvitationCommand;
import com.nexora.organization.application.command.UpdateDepartmentCommand;
import com.nexora.organization.domain.model.Department;
import com.nexora.organization.domain.model.Organization;
import com.nexora.organization.domain.model.Team;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@code O-38} 的<b>可观察结果</b>验证：原先没有审计的写操作，现在真的落进了 {@code audit.audit_log}。
 *
 * <h2>⚠️ 为什么光有「源码里有 CommandSupport.audit」不够</h2>
 * <p>{@link com.nexora.architecture.OrganizationAuditCoverageTest} 只能证明「调用了」，
 * 证明不了「落库了」。中间还隔着 {@code AuditEventPublisher} 的实现、
 * 租户上下文、字段填充三件事 —— 任何一件断了，审计表里都是空的，
 * 而源码扫描依旧全绿（{@code MEMORY.md} 2.2①：断言可观察结果）。
 *
 * <h2>⚠️ 为什么审计行要显式删</h2>
 * <p>审计写入走<b>独立事务</b>（{@code PersistentAuditEventPublisher} →
 * {@code AuditCommandService.record}，「独立事务 + 降级」），
 * <b>不随本类的测试事务回滚</b> → 不显式删就会一直堆在本地库里。
 */
@Transactional
@DisplayName("O-38：M02 原先没有审计的写操作，现在真的写进审计表")
class OrganizationAuditIntegrationTest extends AbstractIntegrationTest {

    private static final long TENANT_ID = 9_500_701L;

    private static final String OPERATOR = "system";

    @Autowired
    private OrganizationCommandService organizationCommandService;

    @Autowired
    private DepartmentCommandService departmentCommandService;

    @Autowired
    private InvitationCommandService invitationCommandService;

    @Autowired
    private TeamCommandService teamCommandService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void 绑定租户上下文() {
        // ⚠️ 审计事件里的 tenant_id 取自 TenantContext（拦截器只在真实请求线程里绑定）
        TenantContext.set(String.valueOf(TENANT_ID));
    }

    @AfterEach
    void 清理审计行() {
        TenantContext.clear();
        jdbcTemplate.update("delete from audit.audit_log where tenant_id = ?", TENANT_ID);
    }

    /**
     * 查某个动作的审计行。
     *
     * @param action 动作名
     * @return 行列表（{@code resource_id} / {@code high_risk} / {@code detail}）
     */
    private List<Map<String, Object>> 审计行(String action) {
        return jdbcTemplate.queryForList(
                "select resource_id, high_risk, detail from audit.audit_log "
                        + "where tenant_id = ? and action = ? order by id",
                TENANT_ID, action);
    }

    private long 造企业(String code) {
        Organization organization = organizationCommandService.createOrganization(
                TENANT_ID,
                new CreateOrganizationCommand(code, "审计验证企业 " + code, null, null, null),
                OPERATOR);
        return organization.getId();
    }

    @Test
    @DisplayName("创建团队（原先零审计）→ 落一条 organization.team.create")
    void 创建团队写审计() {
        long organizationId = 造企业("audit-team");
        Team team = teamCommandService.createTeam(
                TENANT_ID,
                organizationId,
                new CreateTeamCommand("team-a", "研发一组", "审计验证"),
                OPERATOR);

        List<Map<String, Object>> rows = 审计行("organization.team.create");
        assertThat(rows).as("⚠️ 这条审计在 O-38 之前完全不存在").hasSize(1);
        assertThat(rows.get(0).get("resource_id")).isEqualTo(String.valueOf(team.getId()));
        assertThat(rows.get(0).get("high_risk")).isEqualTo(false);
        assertThat(String.valueOf(rows.get(0).get("detail"))).contains("team-a");
    }

    @Test
    @DisplayName("修改部门（原先零审计）→ 落一条 organization.department.update")
    void 修改部门写审计() {
        long organizationId = 造企业("audit-dept");
        Department department = departmentCommandService.createDepartment(
                TENANT_ID,
                organizationId,
                new CreateDepartmentCommand(null, "dept-a", "研发部", null, 0),
                OPERATOR);

        departmentCommandService.updateDepartment(
                TENANT_ID,
                organizationId,
                department.getId(),
                new UpdateDepartmentCommand("研发一部", null, null),
                OPERATOR);

        List<Map<String, Object>> rows = 审计行("organization.department.update");
        assertThat(rows).as("⚠️ 部门更新原先只有 create/move/disable 有审计").hasSize(1);
        assertThat(rows.get(0).get("resource_id")).isEqualTo(String.valueOf(department.getId()));
        assertThat(String.valueOf(rows.get(0).get("detail"))).contains("dept-a");
    }

    @Test
    @DisplayName("发出邀请（原先零审计）→ 落一条，且明细里的邮箱是脱敏的")
    void 邀请审计脱敏() {
        long organizationId = 造企业("audit-inv");
        invitationCommandService.sendInvitation(
                TENANT_ID,
                organizationId,
                new SendInvitationCommand("zhangsan@acme.com", null, 7),
                OPERATOR);

        List<Map<String, Object>> rows = 审计行("organization.invitation.send");
        assertThat(rows).as("⚠️ 这条审计在 O-38 之前完全不存在").hasSize(1);
        String detail = String.valueOf(rows.get(0).get("detail"));
        // ⚠️ 断言的是「完整邮箱不在里面」而不是「不含 @」—— 脱敏后仍带域名，
        //    用「不含 @」会把正确实现判红（守卫要钉能导致后果的那个东西）
        assertThat(detail).doesNotContain("zhangsan");
        assertThat(detail).contains("***@acme.com");
    }
}

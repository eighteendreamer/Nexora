package com.nexora.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.nexora.AbstractIntegrationTest;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import com.nexora.project.application.ProjectAccessGuard;
import com.nexora.project.application.ProjectCustomFieldService;
import com.nexora.project.application.command.ReplaceCustomFieldValuesCommand;
import com.nexora.project.domain.ProjectErrorCode;
import com.nexora.project.domain.model.Project;
import com.nexora.project.domain.model.ProjectAccessContext;
import com.nexora.project.domain.model.ProjectCode;
import com.nexora.project.domain.model.ProjectName;
import com.nexora.project.domain.model.ProjectRole;
import com.nexora.project.domain.repository.ProjectRepository;
import com.nexora.system.api.CustomFieldFacade;
import com.nexora.system.api.CustomFieldWriteFacade;
import com.nexora.system.application.CustomFieldCommandService;
import com.nexora.system.application.command.CreateCustomFieldDefinitionCommand;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 项目自定义字段「空集合 = 不修改」的回归守门（2026-10-28 契约修正）。
 *
 * <p>与 M07 的 {@code RequirementCustomFieldEmptyValuesIntegrationTest} 同构：
 * 两个模块对空集合必须给出<strong>同一个答案</strong>，否则同一个前端组件在两条业务线上
 * 会表现不一致，而这类差异不会报错，只会让「清空」在某些页面生效、另一些页面不生效。
 *
 * <p>只固定鉴权链路（{@link ProjectAccessGuard}）；仓储与 M04 门面均为真实实现，
 * 因为要断言的是「数据库里到底还剩什么」这一副作用。
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ProjectCustomFieldEmptyValuesIntegrationTest extends AbstractIntegrationTest {

    private static final long TENANT = 9_500_701L;
    private static final long ORGANIZATION = 7_700_701L;

    @Autowired
    private ProjectCustomFieldService service;

    @Autowired
    private ProjectRepository projectRepository;

    @Autowired
    private CustomFieldCommandService customFieldCommandService;

    @Autowired
    private CustomFieldFacade readFacade;

    @Autowired
    private CustomFieldWriteFacade writeFacade;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private ProjectAccessGuard guard;

    @BeforeEach
    void 清理并固定可写上下文() {
        jdbcTemplate.update("DELETE FROM core.sys_custom_field_value WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update(
                "DELETE FROM core.sys_custom_field_definition WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM project.project WHERE tenant_id = ?", TENANT);
        TenantContext.set(String.valueOf(TENANT));
    }

    @AfterEach
    void 清理租户上下文() {
        TenantContext.clear();
    }

    private Project givenWritableProject(String code) {
        Project project = projectRepository.save(Project.create(
                TENANT, ORGANIZATION, new ProjectCode(code), new ProjectName("字段宿主项目"),
                null, null, null, null, "system"));
        when(guard.tenantId()).thenReturn(TENANT);
        when(guard.operator()).thenReturn("system");
        when(guard.requireWritableProject(eq(project.id()), eq(ProjectRole.MEMBER)))
                .thenReturn(new ProjectAccessGuard.ProjectAccess(
                        project, ProjectAccessContext.of(ProjectRole.OWNER, false)));
        return project;
    }

    /**
     * 建一个启用字段，走应用层命令以便正确失效 M04 的定义缓存。
     *
     * @param required 是否必填
     * @return 字段标识
     */
    private long givenField(boolean required) {
        return customFieldCommandService.createDefinition(TENANT,
                new CreateCustomFieldDefinitionCommand(
                        "project",
                        "prj_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8),
                        "字段", "string", required, null, null, null, 0, true)).id();
    }

    @Test
    @DisplayName("提交空 values 不清空已有取值")
    void 空集合表示不修改() {
        Project project = givenWritableProject("PRJ701");
        long fieldId = givenField(true);
        writeFacade.replaceValues(TENANT, "project", project.id(), Map.of(fieldId, "已有值"));

        assertThatCode(() -> service.replaceValues(project.id(),
                new ReplaceCustomFieldValuesCommand(Map.of())))
                .doesNotThrowAnyException();

        assertThat(readFacade.values(TENANT, "project", project.id()))
                .as("空集合是「不修改」，不是「清空全部」")
                .containsEntry(fieldId, "已有值");
    }

    @Test
    @DisplayName("显式提交必填字段的空白值仍被拒绝")
    void 显式空白值仍受必填约束() {
        Project project = givenWritableProject("PRJ702");
        long fieldId = givenField(true);
        writeFacade.replaceValues(TENANT, "project", project.id(), Map.of(fieldId, "已有值"));

        assertThatThrownBy(() -> service.replaceValues(project.id(),
                new ReplaceCustomFieldValuesCommand(Map.of(fieldId, " "))))
                .isInstanceOf(NexoraException.class);

        assertThat(readFacade.values(TENANT, "project", project.id()))
                .containsEntry(fieldId, "已有值");
    }

    @Test
    @DisplayName("非空 values 仍是整体替换：未出现的字段被清空")
    void 非空集合仍是整体替换() {
        Project project = givenWritableProject("PRJ703");
        long keep = givenField(true);
        // 被丢弃的字段非必填，否则失败原因会变成「必填缺失」，测不到替换语义
        long drop = givenField(false);
        writeFacade.replaceValues(TENANT, "project", project.id(), Map.of(keep, "a", drop, "b"));

        service.replaceValues(project.id(),
                new ReplaceCustomFieldValuesCommand(Map.of(keep, "a2")));

        assertThat(readFacade.values(TENANT, "project", project.id()))
                .containsExactlyInAnyOrderEntriesOf(Map.of(keep, "a2"));
    }
}
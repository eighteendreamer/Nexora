package com.nexora.requirement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.nexora.AbstractIntegrationTest;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import com.nexora.requirement.application.RequirementAccessGuard;
import com.nexora.requirement.application.RequirementCustomFieldService;
import com.nexora.requirement.application.command.ReplaceRequirementCustomFieldValuesCommand;
import com.nexora.requirement.domain.RequirementErrorCode;
import com.nexora.requirement.domain.model.Requirement;
import com.nexora.requirement.domain.model.RequirementActor;
import com.nexora.requirement.domain.model.RequirementCode;
import com.nexora.requirement.domain.model.RequirementTitle;
import com.nexora.requirement.domain.model.RequirementType;
import com.nexora.requirement.domain.model.ProjectRole;
import com.nexora.requirement.domain.repository.RequirementRepository;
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
 * 需求自定义字段「空集合 = 不修改」的回归守门（2026-10-28 契约修正）。
 *
 * <p><strong>本类守的缺陷</strong>：原先 {@code values} 为空时应用层直接返回，
 * 既不校验必填、又把空集合交给 M04 的 {@code replaceValues}——后者先删光该需求的
 * 全部取值。于是「提交空表单」既能绕过 {@code REQUIREMENT_CUSTOM_FIELD_REQUIRED}，
 * 又能清空全部数据；而同一字段传空白值却被拒绝。同一条规则两个答案。
 *
 * <p><strong>为什么用真实数据库</strong>：「不写库」与「不清空已有取值」是
 * <em>副作用</em>断言，mock 掉仓储等于自证。因此保留真实的
 * {@link RequirementRepository} 与 M04 门面，只把<strong>鉴权链路</strong>
 * （{@link RequirementAccessGuard}）固定为一个合法的可写上下文——
 * 可见性与项目角色属于 M06 的测试范围，不该在这里重复构造。
 *
 * <p><strong>退出外层事务</strong>（{@code NOT_SUPPORTED}）：要观察「写入真的发生了什么」，
 * 必须在方法返回后独立回读；套在测试事务里会把断言对象和被测数据混在同一事务中。
 * 代价是数据不会自动回滚，故 {@link BeforeEach} 显式清理专用租户。
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class RequirementCustomFieldEmptyValuesIntegrationTest extends AbstractIntegrationTest {

    private static final long TENANT = 9_870_101L;
    private static final long EMPLOYEE = 8_700_101L;

    @Autowired
    private RequirementCustomFieldService service;

    @Autowired
    private RequirementRepository requirementRepository;

    @Autowired
    private CustomFieldFacade readFacade;

    @Autowired
    private CustomFieldWriteFacade writeFacade;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private CustomFieldCommandService customFieldCommandService;

    @MockitoBean
    private RequirementAccessGuard guard;

    @BeforeEach
    void 清理并固定可写上下文() {
        jdbcTemplate.update("DELETE FROM core.sys_custom_field_value WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update(
                "DELETE FROM core.sys_custom_field_definition WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM project.requirement WHERE tenant_id = ?", TENANT);
        TenantContext.set(String.valueOf(TENANT));
    }

    @AfterEach
    void 清理租户上下文() {
        TenantContext.clear();
    }

    /**
     * 建一条草稿并把访问守卫固定为「可写」。
     *
     * @param code 需求编码
     * @return 已落库的需求
     */
    private Requirement givenWritableRequirement(String code) {
        Requirement requirement = requirementRepository.insert(Requirement.createDraft(
                TENANT, new RequirementCode(code), new RequirementTitle("字段宿主"), null,
                RequirementType.STORY, null, null, null, 0, null, null, "system", EMPLOYEE));
        RequirementActor actor = RequirementActor.of("system", EMPLOYEE, ProjectRole.OWNER, false);
        when(guard.tenantId()).thenReturn(TENANT);
        when(guard.operator()).thenReturn("system");
        when(guard.requireWritableRequirement(eq(requirement.id()), eq(ProjectRole.MEMBER)))
                .thenReturn(new RequirementAccessGuard.RequirementAccess(requirement, actor));
        return requirement;
    }

    /**
     * 建一个启用字段，走<strong>应用层命令</strong>而不是直接写仓储。
     *
     * <p>必须走命令：M04 的读取门面按 {@code (tenantId, entityType)} 缓存定义，
     * 而失效由 {@code CustomFieldDefinitionChangedEvent} 触发。
     * 直接落库不会发事件，测试会读到「上一次缓存里的空列表」，
     * 表现为「字段明明建了，校验器却报 UNKNOWN」。
     *
     * @param required 是否必填
     * @return 字段标识
     */
    private long givenField(boolean required) {
        return customFieldCommandService.createDefinition(TENANT,
                new CreateCustomFieldDefinitionCommand(
                        "requirement",
                        "req_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8),
                        "字段", "string", required, null, null, null, 0, true)).id();
    }

    @Test
    @DisplayName("提交空 values 不清空已有取值，也不推进 version")
    void 空集合表示不修改() {
        Requirement requirement = givenWritableRequirement("REQ870101");
        long fieldId = givenField(true);
        writeFacade.replaceValues(TENANT, "requirement", requirement.id(), Map.of(fieldId, "已有值"));

        assertThatCode(() -> service.replaceValues(requirement.id(),
                new ReplaceRequirementCustomFieldValuesCommand(Map.of(), requirement.version())))
                .doesNotThrowAnyException();

        assertThat(readFacade.values(TENANT, "requirement", requirement.id()))
                .as("空集合是「不修改」，已有取值必须原样保留")
                .containsEntry(fieldId, "已有值");
        assertThat(requirementRepository.findById(TENANT, requirement.id()).orElseThrow().version())
                .as("没有发生变更，不应推进乐观锁版本")
                .isEqualTo(requirement.version());
    }

    @Test
    @DisplayName("null values 与空集合同义：不修改")
    void null集合表示不修改() {
        Requirement requirement = givenWritableRequirement("REQ870102");
        long fieldId = givenField(true);
        writeFacade.replaceValues(TENANT, "requirement", requirement.id(), Map.of(fieldId, "保留"));

        assertThatCode(() -> service.replaceValues(requirement.id(),
                new ReplaceRequirementCustomFieldValuesCommand(null, requirement.version())))
                .doesNotThrowAnyException();

        assertThat(readFacade.values(TENANT, "requirement", requirement.id()))
                .containsEntry(fieldId, "保留");
    }

    @Test
    @DisplayName("显式提交必填字段的空白值仍被拒绝，且不清空已有取值")
    void 显式空白值仍受必填约束() {
        Requirement requirement = givenWritableRequirement("REQ870103");
        long fieldId = givenField(true);
        writeFacade.replaceValues(TENANT, "requirement", requirement.id(), Map.of(fieldId, "已有值"));

        assertThatThrownBy(() -> service.replaceValues(requirement.id(),
                new ReplaceRequirementCustomFieldValuesCommand(
                        Map.of(fieldId, " "), requirement.version())))
                .isInstanceOfSatisfying(NexoraException.class, error ->
                        assertThat(error.getErrorCode())
                                .isEqualTo(RequirementErrorCode.REQUIREMENT_CUSTOM_FIELD_REQUIRED));

        assertThat(readFacade.values(TENANT, "requirement", requirement.id()))
                .as("被拒绝的写入不能留下副作用")
                .containsEntry(fieldId, "已有值");
        assertThat(requirementRepository.findById(TENANT, requirement.id()).orElseThrow().version())
                .isEqualTo(requirement.version());
    }

    @Test
    @DisplayName("提交非空 values 仍是整体替换：未出现的字段被清空")
    void 非空集合仍是整体替换() {
        Requirement requirement = givenWritableRequirement("REQ870104");
        long keep = givenField(true);
        // 被丢弃的字段刻意非必填：本用例只验证「整体替换会清掉未提交项」，
        // 若两个都必填，失败原因会变成必填缺失，测不到替换语义。
        long drop = givenField(false);
        writeFacade.replaceValues(TENANT, "requirement", requirement.id(),
                Map.of(keep, "a", drop, "b"));

        service.replaceValues(requirement.id(),
                new ReplaceRequirementCustomFieldValuesCommand(
                        Map.of(keep, "a2"), requirement.version()));

        assertThat(readFacade.values(TENANT, "requirement", requirement.id()))
                .containsExactlyInAnyOrderEntriesOf(Map.of(keep, "a2"));
        assertThat(requirementRepository.findById(TENANT, requirement.id()).orElseThrow().version())
                .isEqualTo(requirement.version() + 1);
    }
}
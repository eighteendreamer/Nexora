package com.nexora.requirement.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.requirement.application.command.CreateRequirementCommand;
import com.nexora.requirement.domain.RequirementErrorCode;
import com.nexora.requirement.domain.model.Requirement;
import com.nexora.requirement.domain.model.RequirementActor;
import com.nexora.requirement.domain.model.RequirementCode;
import com.nexora.requirement.domain.model.RequirementPath;
import com.nexora.requirement.domain.model.ProjectRole;
import com.nexora.requirement.domain.repository.RequirementRepository;
import com.nexora.requirement.domain.repository.RequirementTemplateRepository;
import com.nexora.requirement.domain.service.RequirementAccessPolicy;
import com.nexora.requirement.domain.service.RequirementCodePolicy;
import com.nexora.requirement.domain.service.RequirementHierarchyPolicy;
import com.nexora.requirement.domain.service.RequirementPriorityValidator;
import com.nexora.requirement.domain.service.RequirementReviewPolicy;
import com.nexora.requirement.infrastructure.OrganizationFacadeAdapter;
import com.nexora.requirement.infrastructure.SystemFacadeAdapter;
import org.junit.jupiter.api.Test;

/**
 * 创建需求时<strong>不能静默丢掉创建人员工标识</strong>。
 *
 * <p><strong>守的缺陷（真实存在于本轮修复前）</strong>：
 * {@code RequirementCommandService#create} 用 {@code guard.currentEmployeeId()} 取创建者员工标识，
 * 那是<strong>读路径</strong>方法——M02 运行期故障时降级为空，于是
 * {@code created_by_employee_id} 写成 {@code null} 且<strong>创建照常成功</strong>。
 *
 * <p>后果不是「少显示一个名字」，而是<strong>该需求的四眼原则永久失效</strong>：
 * {@link RequirementReviewPolicy#requireCanReview} 在
 * {@code createdByEmployeeId == null} 时<strong>直接放行</strong>
 * （{@code 01-module-design.md} §4.3.4 规定这条放行只用于「创建者没有员工档案」），
 * 于是创建者可以批准自己提的需求，而系统不会报任何错、审计里也没有标记。
 * 一次几秒的依赖抖动，会留下一条<strong>永远可以自批</strong>的需求。
 *
 * <p>判据同第八十九轮：<strong>只有门面抛出才算模块不可用</strong>。
 * 平台管理员<strong>确实没有</strong>员工档案（门面返回空 {@code Optional}）时，
 * 创建仍应成功——那是文档写明的可空原因。
 */
class RequirementCreateCreatorIdentityTest {

    private static CreateRequirementCommand titleOnly() {
        return new CreateRequirementCommand(
                null, "登录页文案调整", null, null, null, null, null, null, null, null);
    }

    private static RequirementCommandService service(RequirementAccessGuard guard,
                                                     RequirementRepository repository) {
        // 审计用的 actor（读路径）在这里不是被测对象，给它一个固定值避免 NPE 掩盖真实断言
        when(guard.actorOf(any(Requirement.class)))
                .thenReturn(RequirementActor.of("42", null, ProjectRole.MEMBER, false));

        RequirementCodePolicy codePolicy = mock(RequirementCodePolicy.class);
        when(codePolicy.next(any(Long.class))).thenReturn(new RequirementCode("REQ1"));

        RequirementCustomFieldService customFields = mock(RequirementCustomFieldService.class);
        return new RequirementCommandService(
                guard,
                repository,
                mock(RequirementTemplateRepository.class),
                codePolicy,
                mock(RequirementHierarchyPolicy.class),
                mock(RequirementPriorityValidator.class),
                customFields,
                mock(OrganizationFacadeAdapter.class),
                mock(SystemFacadeAdapter.class),
                mock(RequirementWriteSupport.class));
    }

    @Test
    void M02运行期失败时拒绝创建而不是留下一条可自批的需求() {
        RequirementAccessGuard guard = mock(RequirementAccessGuard.class);
        when(guard.tenantId()).thenReturn(7L);
        when(guard.operator()).thenReturn("42");
        // 写路径的严格解析：M02 抛异常时给出 503
        when(guard.requireCurrentEmployeeId())
                .thenThrow(new NexoraException(
                        RequirementErrorCode.REQUIREMENT_ORGANIZATION_UNAVAILABLE,
                        "组织模块不可用，无法记录创建人，已拒绝该写操作"));

        RequirementRepository repository = mock(RequirementRepository.class);
        // 修复前这里会被真的调用到（创建成功）；修复后请求在插入之前就被拒绝
        when(repository.insert(any(Requirement.class))).thenAnswer(invocation -> {
            Requirement draft = invocation.getArgument(0);
            return draft.withPersistedIdentity(100L, RequirementPath.root(100L));
        });

        assertThatThrownBy(() -> service(guard, repository).create(titleOnly()))
                .as("创建人身份丢失会让四眼原则永久失效，宁可拒绝创建（503）")
                .isInstanceOfSatisfying(NexoraException.class, error ->
                        assertThat(error.getErrorCode())
                                .isEqualTo(RequirementErrorCode.REQUIREMENT_ORGANIZATION_UNAVAILABLE));
    }

    @Test
    void 创建者没有员工档案时仍可创建并写入空的创建人员工标识() {
        RequirementAccessGuard guard = mock(RequirementAccessGuard.class);
        when(guard.tenantId()).thenReturn(7L);
        when(guard.operator()).thenReturn("42");
        // 门面「查得到答案：此人无员工档案」——返回空 Optional，不是异常
        when(guard.requireCurrentEmployeeId()).thenReturn(java.util.Optional.empty());

        RequirementRepository repository = mock(RequirementRepository.class);
        when(repository.insert(any(Requirement.class))).thenAnswer(invocation -> {
            Requirement draft = invocation.getArgument(0);
            return draft.withPersistedIdentity(100L, RequirementPath.root(100L));
        });

        assertThatCode(() -> service(guard, repository).create(titleOnly()))
                .as("平台管理员代建是文档写明的可空场景（01 §4.3.4），不能一并拒绝")
                .doesNotThrowAnyException();
    }

    @Test
    void 创建人员工标识为空时四眼原则放行这正是必须防止丢标识的原因() {
        Requirement requirement = Requirement.createDraft(
                        7L,
                        new RequirementCode("REQ1"),
                        new com.nexora.requirement.domain.model.RequirementTitle("登录页文案调整"),
                        null,
                        com.nexora.requirement.domain.model.RequirementType.STORY,
                        null,
                        5L,
                        null,
                        0,
                        null,
                        null,
                        "42",
                        null)
                .withPersistedIdentity(100L, RequirementPath.root(100L));

        // 同一个人：账号 42 创建的，现在也是账号 42 来批
        RequirementActor actor = RequirementActor.of("42", 77L, ProjectRole.OWNER, false);

        assertThatCode(() -> new RequirementReviewPolicy().requireCanReview(requirement, actor))
                .as("createdByEmployeeId 为 null 时策略直接放行——所以那个 null 不能由依赖故障产生")
                .doesNotThrowAnyException();
    }
}

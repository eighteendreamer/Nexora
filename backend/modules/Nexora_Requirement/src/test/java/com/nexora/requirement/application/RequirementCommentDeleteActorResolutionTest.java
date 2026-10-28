package com.nexora.requirement.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.requirement.domain.RequirementErrorCode;
import com.nexora.requirement.domain.model.Requirement;
import com.nexora.requirement.domain.model.RequirementCode;
import com.nexora.requirement.domain.model.RequirementPath;
import com.nexora.requirement.domain.model.RequirementTitle;
import com.nexora.requirement.domain.model.RequirementType;
import com.nexora.requirement.domain.repository.RequirementCommentRepository;
import com.nexora.requirement.infrastructure.OrganizationFacadeAdapter;
import com.nexora.requirement.infrastructure.RequirementSettings;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

/**
 * 「删除他人评论」的授权判定必须走<strong>写路径</strong>的 actor 解析。
 *
 * <p><strong>守的缺陷（真实存在于本轮修复前）</strong>：
 * {@code RequirementCommentCommandService#delete} 用 {@code guard.actorOf(...)} 判
 * 「作者本人 或 ≥ {@code OWNER} 或治理者」。该方法按<strong>读路径</strong>解析员工标识，
 * M02 运行期故障时降级为空 → 角色 {@code NONE} → 一个 {@code OWNER} 删别人的评论会收到
 * <strong>403</strong>「只有作者本人、项目负责人或治理者可以删除」。
 *
 * <p>403 在这里比在别处更容易误导：用户确实是项目负责人，界面也显示他是负责人，
 * 系统却说他「不是」——而真正的原因是组织模块挂了。
 *
 * <p><strong>为什么必须测服务层</strong>：守卫自己的测试只能证明
 * {@code requireActorOf} 的行为，证明不了「这个调用点选了它」。
 * 本测试让 {@code requireActorOf} 抛 503：若调用点改回 {@code actorOf}，
 * 该 stub 不再被触发（mock 返回 {@code null} → 后续 NPE），测试立即失败。
 */
class RequirementCommentDeleteActorResolutionTest {

    private static Requirement requirementInProject() {
        return Requirement.createDraft(
                        7L,
                        new RequirementCode("REQ1"),
                        new RequirementTitle("登录页文案调整"),
                        null,
                        RequirementType.STORY,
                        null,
                        5L,
                        null,
                        0,
                        null,
                        null,
                        "42",
                        null)
                .withPersistedIdentity(100L, RequirementPath.root(100L));
    }

    @Test
    void 删除他人评论在M02运行期失败时抛503而不是403() {
        Requirement requirement = requirementInProject();

        RequirementAccessGuard guard = mock(RequirementAccessGuard.class);
        when(guard.tenantId()).thenReturn(7L);
        when(guard.operator()).thenReturn("42");
        when(guard.requireVisibleRequirement(anyLong())).thenReturn(requirement);
        // 写路径的严格解析在 M02 故障时抛 503；若调用点用读路径方法，这条 stub 不会被触发
        when(guard.requireActorOf(any(Requirement.class)))
                .thenThrow(new NexoraException(
                        RequirementErrorCode.REQUIREMENT_ORGANIZATION_UNAVAILABLE,
                        "组织模块不可用，无法校验项目角色"));

        RequirementCommentCommandService service = new RequirementCommentCommandService(
                guard,
                mock(RequirementCommentRepository.class),
                mock(OrganizationFacadeAdapter.class),
                mock(RequirementSettings.class),
                mock(AuditEventPublisher.class),
                mock(ApplicationEventPublisher.class));

        assertThatThrownBy(() -> service.delete(100L, 900L))
                .as("M02 挂了是依赖不可用（503），不是「你不是负责人」（403）")
                .isInstanceOfSatisfying(NexoraException.class, error ->
                        assertThat(error.getErrorCode())
                                .isEqualTo(RequirementErrorCode.REQUIREMENT_ORGANIZATION_UNAVAILABLE));
    }
}

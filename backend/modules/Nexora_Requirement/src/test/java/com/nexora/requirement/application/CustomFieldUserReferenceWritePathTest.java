package com.nexora.requirement.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.organization.api.OrganizationQueryFacade;
import com.nexora.requirement.domain.RequirementErrorCode;
import com.nexora.requirement.domain.repository.RequirementRepository;
import com.nexora.requirement.domain.service.RequirementCustomFieldValidator;
import com.nexora.requirement.infrastructure.OrganizationFacadeAdapter;
import com.nexora.requirement.infrastructure.ProjectFacadeAdapter;
import com.nexora.requirement.infrastructure.SystemFacadeAdapter;
import com.nexora.system.api.CustomFieldDefinitionSnapshot;
import com.nexora.system.api.CustomFieldFacade;
import com.nexora.system.api.DictionaryFacade;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessResourceFailureException;

/**
 * 「写路径不得降级」的服务层守卫：自定义字段 {@code user} 引用校验。
 *
 * <p><strong>守的缺陷（真实存在于本轮修复前）</strong>：
 * {@code RequirementCustomFieldService#userExists} 是<strong>写</strong>路径的引用校验，
 * 却曾调用读路径的 {@code findEmployeeByUserIdQuietly}。该方法在 M02 运行期抛异常时
 * 会<strong>降级成「查不到」</strong>，于是校验返回 {@code false}，上游把
 * 「组织模块挂了」报成 400「引用的用户不存在」——用户会去改一个本来正确的输入。
 *
 * <p><strong>为什么必须在服务层测</strong>：单独测适配器的两个方法<strong>抓不到</strong>
 * 这个问题——变异验证确认过，把调用改回读路径方法时适配器测试仍全绿。
 * 缺陷在「服务层选了哪个方法」，只有经过 {@code validateValues} 才能真正守住。
 */
class CustomFieldUserReferenceWritePathTest {

    private static <T> ObjectProvider<T> provider(T value) {
        @SuppressWarnings("unchecked")
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(value);
        return provider;
    }

    @Test
    void user引用校验在M02运行期失败时抛503而不是报用户不存在() {
        // M04 正常：有 1 个启用的 user 类型字段，取值指向员工 42
        long fieldId = 901L;
        CustomFieldDefinitionSnapshot definition = new CustomFieldDefinitionSnapshot(
                fieldId, "requirement", "user_field", "用户字段", "user",
                true, null, null, null, 0, true);
        CustomFieldFacade customFieldFacade = mock(CustomFieldFacade.class);
        when(customFieldFacade.definitions(anyLong(), anyString()))
                .thenReturn(List.of(definition));

        // M02 运行期故障
        OrganizationQueryFacade organizationFacade = mock(OrganizationQueryFacade.class);
        when(organizationFacade.findEmployeeByUserId(anyLong(), anyString()))
                .thenThrow(new DataAccessResourceFailureException("organization 库不可用"));

        // 守卫与 M04 门面都要求租户上下文
        RequirementAccessGuard guard = mock(RequirementAccessGuard.class);
        when(guard.tenantId()).thenReturn(7L);
        RequirementCustomFieldService service = new RequirementCustomFieldService(
                guard,
                mock(RequirementRepository.class),
                new RequirementCustomFieldValidator(),
                mock(ProjectFacadeAdapter.class),
                new OrganizationFacadeAdapter(provider(organizationFacade)),
                new SystemFacadeAdapter(provider(null), provider(customFieldFacade), provider(null)),
                mock(AuditEventPublisher.class));

        assertThatThrownBy(() -> service.validateValues(null, Map.of(fieldId, "42")))
                .as("组织模块挂了必须报 503；报成「用户不存在」会让用户去改正确的输入")
                .isInstanceOfSatisfying(NexoraException.class, error ->
                        assertThat(error.getErrorCode())
                                .isEqualTo(RequirementErrorCode.REQUIREMENT_ORGANIZATION_UNAVAILABLE));
    }
}
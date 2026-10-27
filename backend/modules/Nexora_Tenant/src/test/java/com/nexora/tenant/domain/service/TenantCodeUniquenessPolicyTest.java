package com.nexora.tenant.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.tenant.domain.TenantErrorCode;
import com.nexora.tenant.domain.model.TenantCode;
import com.nexora.tenant.domain.repository.TenantRepository;
import org.junit.jupiter.api.Test;

/**
 * 租户编码唯一性策略测试，对应 Tenant/09-test-plan.md 第 2.3 节。
 *
 * <p>仅验证仓储查询与领域判定，不代替数据库唯一索引和并发创建测试。
 */
class TenantCodeUniquenessPolicyTest {

    private final TenantRepository repository = mock(TenantRepository.class);
    private final TenantCodeUniquenessPolicy policy = new TenantCodeUniquenessPolicy(repository);

    @Test
    void 已占用编码返回重复编码错误() {
        TenantCode code = TenantCode.of("acme");
        when(repository.existsByCode(code)).thenReturn(true);

        assertThatThrownBy(() -> policy.assertAvailable(code))
                .isInstanceOfSatisfying(NexoraException.class, error -> {
                    assertThat(error.getErrorCode()).isEqualTo(TenantErrorCode.TENANT_CODE_DUPLICATED);
                    assertThat(error.getMessage()).contains("acme");
                });
        verify(repository).existsByCode(code);
        verifyNoMoreInteractions(repository);
    }

    @Test
    void 未占用编码允许使用() {
        TenantCode code = TenantCode.of("globex");
        when(repository.existsByCode(code)).thenReturn(false);

        assertThatCode(() -> policy.assertAvailable(code)).doesNotThrowAnyException();
        verify(repository).existsByCode(code);
        verifyNoMoreInteractions(repository);
    }

    @Test
    void 每次按本次编码查询而非复用上次结果() {
        TenantCode occupied = TenantCode.of("acme");
        TenantCode available = TenantCode.of("globex");
        when(repository.existsByCode(occupied)).thenReturn(true);
        when(repository.existsByCode(available)).thenReturn(false);

        assertThatThrownBy(() -> policy.assertAvailable(occupied))
                .isInstanceOf(NexoraException.class);
        assertThatCode(() -> policy.assertAvailable(available)).doesNotThrowAnyException();
        verify(repository).existsByCode(occupied);
        verify(repository).existsByCode(available);
        verifyNoMoreInteractions(repository);
    }

    @Test
    void 仓储查询失败时不静默放行() {
        TenantCode code = TenantCode.of("acme");
        IllegalStateException failure = new IllegalStateException("repository unavailable");
        when(repository.existsByCode(code)).thenThrow(failure);

        assertThatThrownBy(() -> policy.assertAvailable(code)).isSameAs(failure);
    }

    @Test
    void 仓储为空时构造失败() {
        assertThatThrownBy(() -> new TenantCodeUniquenessPolicy(null))
                .isInstanceOf(NullPointerException.class);
    }
}

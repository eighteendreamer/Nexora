package com.nexora.tenant.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.tenant.domain.TenantErrorCode;
import com.nexora.tenant.domain.repository.TenantMemberRepository;
import org.junit.jupiter.api.Test;

/**
 * 所有者保底策略测试，对应 Tenant/09-test-plan.md 第 2.3 节。
 *
 * <p>验证领域判定及仓储入参，不代替数据库并发或租户隔离集成测试。
 */
class TenantOwnershipPolicyTest {

    private final TenantMemberRepository repository = mock(TenantMemberRepository.class);
    private final TenantOwnershipPolicy policy = new TenantOwnershipPolicy(repository);

    @Test
    void 最后一个所有者不可移除() {
        when(repository.countActiveOwners(42L)).thenReturn(1L);

        assertThatThrownBy(() -> policy.assertOwnerRetained(42L, true, false))
                .isInstanceOfSatisfying(NexoraException.class, error ->
                        assertThat(error.getErrorCode())
                                .isEqualTo(TenantErrorCode.TENANT_LAST_OWNER));
        verify(repository).countActiveOwners(42L);
        verifyNoMoreInteractions(repository);
    }

    @Test
    void 零所有者也拒绝减少所有者的操作() {
        when(repository.countActiveOwners(42L)).thenReturn(0L);

        assertThatThrownBy(() -> policy.assertOwnerRetained(42L, true, false))
                .isInstanceOfSatisfying(NexoraException.class, error ->
                        assertThat(error.getErrorCode())
                                .isEqualTo(TenantErrorCode.TENANT_LAST_OWNER));
    }

    @Test
    void 两个所有者允许移除其中一个() {
        when(repository.countActiveOwners(42L)).thenReturn(2L);

        assertThatCode(() -> policy.assertOwnerRetained(42L, true, false))
                .doesNotThrowAnyException();
        verify(repository).countActiveOwners(42L);
    }

    @Test
    void 非所有者操作不查询所有者数量() {
        policy.assertOwnerRetained(42L, false, false);

        verifyNoInteractions(repository);
    }

    @Test
    void 仍为所有者的操作不查询所有者数量() {
        policy.assertOwnerRetained(42L, true, true);

        verifyNoInteractions(repository);
    }

    @Test
    void 提升为所有者不查询所有者数量() {
        policy.assertOwnerRetained(42L, false, true);

        verifyNoInteractions(repository);
    }

    @Test
    void 按传入租户查询而非其他租户的数量() {
        when(repository.countActiveOwners(777L)).thenReturn(1L);
        when(repository.countActiveOwners(888L)).thenReturn(2L);

        assertThatThrownBy(() -> policy.assertOwnerRetained(777L, true, false))
                .isInstanceOf(NexoraException.class);
        assertThatCode(() -> policy.assertOwnerRetained(888L, true, false))
                .doesNotThrowAnyException();
        verify(repository).countActiveOwners(777L);
        verify(repository).countActiveOwners(888L);
        verifyNoMoreInteractions(repository);
    }

    @Test
    void 仓储为空时构造失败() {
        assertThatThrownBy(() -> new TenantOwnershipPolicy(null))
                .isInstanceOf(NullPointerException.class);
    }
}

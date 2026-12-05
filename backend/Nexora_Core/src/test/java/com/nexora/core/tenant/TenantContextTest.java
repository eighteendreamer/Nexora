package com.nexora.core.tenant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class TenantContextTest {

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    @Test
    void platformContextRemainsValidForPlatformRequests() {
        TenantContext.set("0");
        assertThat(TenantContext.requireId()).isZero();
    }

    @Test
    void businessValidationRejectsNonPositiveIdsWithoutMutatingContext() {
        TenantContext.set("7");
        for (long tenantId : new long[] {0L, -1L}) {
            assertThatThrownBy(() -> TenantContext.requireBusinessId(tenantId))
                    .isInstanceOf(NexoraException.class)
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.TENANT_REQUIRED);
        }
        assertThat(TenantContext.requireBusinessId(7L)).isEqualTo(7L);
        assertThat(TenantContext.requireId()).isEqualTo(7L);
    }
}

package com.nexora.tenant.domain.service;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.tenant.domain.TenantErrorCode;
import com.nexora.tenant.domain.model.TenantCode;
import com.nexora.tenant.domain.repository.TenantRepository;
import java.util.Objects;

/**
 * 租户编码唯一性策略。
 *
 * <p>为什么是领域服务而不是聚合内方法：编码唯一性需要查询仓储，
 * 跨越了单个聚合的边界。这类「需要外部信息才能判定的业务规则」
 * 正是领域服务的正当用途。
 */
public class TenantCodeUniquenessPolicy {

    private final TenantRepository tenantRepository;

    public TenantCodeUniquenessPolicy(TenantRepository tenantRepository) {
        this.tenantRepository = Objects.requireNonNull(tenantRepository, "租户仓储不能为空");
    }

    /**
     * 断言编码未被占用。
     *
     * @param code 租户编码
     * @throws NexoraException 编码已被占用
     */
    public void assertAvailable(TenantCode code) {
        if (tenantRepository.existsByCode(code)) {
            throw new NexoraException(
                    TenantErrorCode.TENANT_CODE_DUPLICATED,
                    "租户编码 " + code.value() + " 已被占用，请更换后重试");
        }
    }
}

package com.nexora.billing.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.billing.adapter.output.persistence.entity.BillingPaymentEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * BillingPayment Mapper（仅数据访问）。
 */
@Mapper
public interface BillingPaymentMapper extends BaseMapper<BillingPaymentEntity> {
}

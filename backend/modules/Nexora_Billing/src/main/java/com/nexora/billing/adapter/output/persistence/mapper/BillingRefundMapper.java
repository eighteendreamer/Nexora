package com.nexora.billing.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.billing.adapter.output.persistence.entity.BillingRefundEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * BillingRefund Mapper（仅数据访问）。
 */
@Mapper
public interface BillingRefundMapper extends BaseMapper<BillingRefundEntity> {
}

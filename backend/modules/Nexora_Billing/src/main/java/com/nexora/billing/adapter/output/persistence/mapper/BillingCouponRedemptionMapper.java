package com.nexora.billing.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.billing.adapter.output.persistence.entity.BillingCouponRedemptionEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * BillingCouponRedemption Mapper（仅数据访问）。
 */
@Mapper
public interface BillingCouponRedemptionMapper extends BaseMapper<BillingCouponRedemptionEntity> {
}

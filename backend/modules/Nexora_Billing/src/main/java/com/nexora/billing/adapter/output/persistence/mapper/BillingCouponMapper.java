package com.nexora.billing.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.billing.adapter.output.persistence.entity.BillingCouponEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * BillingCoupon Mapper（仅数据访问）。
 */
@Mapper
public interface BillingCouponMapper extends BaseMapper<BillingCouponEntity> {
}

package com.nexora.billing.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.billing.adapter.output.persistence.entity.BillingSubscriptionEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * BillingSubscription Mapper（仅数据访问）。
 */
@Mapper
public interface BillingSubscriptionMapper extends BaseMapper<BillingSubscriptionEntity> {
}

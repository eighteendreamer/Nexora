package com.nexora.billing.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.billing.adapter.output.persistence.entity.BillingPlanEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * BillingPlan Mapper（仅数据访问）。
 */
@Mapper
public interface BillingPlanMapper extends BaseMapper<BillingPlanEntity> {
}

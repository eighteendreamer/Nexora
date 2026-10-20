package com.nexora.billing.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.billing.adapter.output.persistence.entity.BillingUsageRecordEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * BillingUsageRecord Mapper（仅数据访问）。
 */
@Mapper
public interface BillingUsageRecordMapper extends BaseMapper<BillingUsageRecordEntity> {
}

package com.nexora.billing.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.billing.adapter.output.persistence.entity.BillingProductEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * BillingProduct Mapper（仅数据访问）。
 */
@Mapper
public interface BillingProductMapper extends BaseMapper<BillingProductEntity> {
}

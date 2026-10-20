package com.nexora.billing.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.billing.adapter.output.persistence.entity.BillingInvoiceEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * BillingInvoice Mapper（仅数据访问）。
 */
@Mapper
public interface BillingInvoiceMapper extends BaseMapper<BillingInvoiceEntity> {
}

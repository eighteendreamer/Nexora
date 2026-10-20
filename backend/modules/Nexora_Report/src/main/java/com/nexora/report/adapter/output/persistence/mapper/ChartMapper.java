package com.nexora.report.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.report.adapter.output.persistence.entity.ChartEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * Chart Mapper（仅数据访问）。
 */
@Mapper
public interface ChartMapper extends BaseMapper<ChartEntity> {
}

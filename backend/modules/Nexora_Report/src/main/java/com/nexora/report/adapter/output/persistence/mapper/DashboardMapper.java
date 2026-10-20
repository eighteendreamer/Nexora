package com.nexora.report.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.report.adapter.output.persistence.entity.DashboardEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * Dashboard Mapper（仅数据访问）。
 */
@Mapper
public interface DashboardMapper extends BaseMapper<DashboardEntity> {
}

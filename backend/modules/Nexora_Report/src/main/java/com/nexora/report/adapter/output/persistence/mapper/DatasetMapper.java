package com.nexora.report.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.report.adapter.output.persistence.entity.DatasetEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * Dataset Mapper（仅数据访问）。
 */
@Mapper
public interface DatasetMapper extends BaseMapper<DatasetEntity> {
}

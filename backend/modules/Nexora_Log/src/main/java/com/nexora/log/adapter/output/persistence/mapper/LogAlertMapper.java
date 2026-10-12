package com.nexora.log.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.log.adapter.output.persistence.entity.LogAlertEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * LogAlert Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 */
@Mapper
public interface LogAlertMapper extends BaseMapper<LogAlertEntity> {
}

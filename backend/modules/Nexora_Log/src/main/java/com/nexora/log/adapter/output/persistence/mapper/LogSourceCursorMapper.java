package com.nexora.log.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.log.adapter.output.persistence.entity.LogSourceCursorEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * LogSourceCursor Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 */
@Mapper
public interface LogSourceCursorMapper extends BaseMapper<LogSourceCursorEntity> {
}

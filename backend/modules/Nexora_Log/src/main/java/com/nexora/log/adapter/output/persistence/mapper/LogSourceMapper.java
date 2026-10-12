package com.nexora.log.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.log.adapter.output.persistence.entity.LogSourceEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * LogSource Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 * ⚠️ <strong>本 Mapper 不得被其它模块 import</strong>（跨模块只能用 {@code api} 门面）。
 */
@Mapper
public interface LogSourceMapper extends BaseMapper<LogSourceEntity> {
}

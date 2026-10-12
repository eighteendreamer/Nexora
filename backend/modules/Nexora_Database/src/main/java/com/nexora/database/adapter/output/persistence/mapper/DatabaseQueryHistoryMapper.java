package com.nexora.database.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.database.adapter.output.persistence.entity.DatabaseQueryHistoryEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 查询历史 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 *
 * <p>⚠️ 本表 append-only：仓储层不暴露 update/delete-by-id（09 有架构断言）。
 */
@Mapper
public interface DatabaseQueryHistoryMapper extends BaseMapper<DatabaseQueryHistoryEntity> {
}

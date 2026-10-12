package com.nexora.database.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.database.adapter.output.persistence.entity.DatabaseConnectionEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 数据库连接 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 *
 * <p>⚠️ 本表**有 jsonb 列**（{@code params}）——实体的 {@code @Column} 已配
 * {@code JsonbStringTypeHandler}（M04 踩过的「jsonb 列用 varchar 写」坑）。
 */
@Mapper
public interface DatabaseConnectionMapper extends BaseMapper<DatabaseConnectionEntity> {
}

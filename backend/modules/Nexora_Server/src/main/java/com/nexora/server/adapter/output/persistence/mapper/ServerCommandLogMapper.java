package com.nexora.server.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.server.adapter.output.persistence.entity.ServerCommandLogEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 命令执行日志 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 *
 * <p>本表**没有 jsonb 列**，因此不需要 {@code JsonbStringTypeHandler}。
 */
@Mapper
public interface ServerCommandLogMapper extends BaseMapper<ServerCommandLogEntity> {
}

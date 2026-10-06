package com.nexora.server.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.server.adapter.output.persistence.entity.ServerPortEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 服务器监听端口 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 *
 * <p>本表**没有 jsonb 列**，因此不需要 {@code JsonbStringTypeHandler}。
 */
@Mapper
public interface ServerPortMapper extends BaseMapper<ServerPortEntity> {
}

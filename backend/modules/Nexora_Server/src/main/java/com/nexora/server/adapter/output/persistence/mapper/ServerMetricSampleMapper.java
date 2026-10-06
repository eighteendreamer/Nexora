package com.nexora.server.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.server.adapter.output.persistence.entity.ServerMetricSampleEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 服务器指标样本 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 *
 * <p>本表**有 jsonb 列**，因此实体上的 jsonb 字段必须带
 * {@code @Column(typeHandler = JsonbStringTypeHandler.class)}。
 */
@Mapper
public interface ServerMetricSampleMapper extends BaseMapper<ServerMetricSampleEntity> {
}

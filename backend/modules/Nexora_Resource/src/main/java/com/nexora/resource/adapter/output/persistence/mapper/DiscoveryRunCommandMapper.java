package com.nexora.resource.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.resource.adapter.output.persistence.entity.DiscoveryRunCommandEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 发现命令结果 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 */
@Mapper
public interface DiscoveryRunCommandMapper extends BaseMapper<DiscoveryRunCommandEntity> {
}

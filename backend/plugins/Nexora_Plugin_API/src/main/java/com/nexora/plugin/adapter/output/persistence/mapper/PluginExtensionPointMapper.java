package com.nexora.plugin.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.plugin.adapter.output.persistence.entity.PluginExtensionPointEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * PluginExtensionPointMapper（扩展点，仅数据访问）。
 */
@Mapper
public interface PluginExtensionPointMapper extends BaseMapper<PluginExtensionPointEntity> {
}

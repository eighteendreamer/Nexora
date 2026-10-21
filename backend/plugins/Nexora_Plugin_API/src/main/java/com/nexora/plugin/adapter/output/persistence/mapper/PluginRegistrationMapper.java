package com.nexora.plugin.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.plugin.adapter.output.persistence.entity.PluginRegistrationEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * PluginRegistrationMapper（插件登记，仅数据访问）。
 */
@Mapper
public interface PluginRegistrationMapper extends BaseMapper<PluginRegistrationEntity> {
}

package com.nexora.ai.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.ai.adapter.output.persistence.entity.AiProviderEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * AiProviderMapper（仅数据访问）。
 */
@Mapper
public interface AiProviderMapper extends BaseMapper<AiProviderEntity> {
}

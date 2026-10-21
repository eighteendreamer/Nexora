package com.nexora.ai.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.ai.adapter.output.persistence.entity.AiInvocationEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * AiInvocationMapper（仅数据访问）。
 */
@Mapper
public interface AiInvocationMapper extends BaseMapper<AiInvocationEntity> {
}

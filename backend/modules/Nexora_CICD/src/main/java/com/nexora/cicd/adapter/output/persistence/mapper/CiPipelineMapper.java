package com.nexora.cicd.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.cicd.adapter.output.persistence.entity.CiPipelineEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 流水线 Mapper（仅数据访问）。
 *
 * <p>⚠️ 本表有**两个 jsonb 列**（{@code parsedJson} / {@code triggers}）——
 * 实体的 {@code @Column} 已配 {@code JsonbStringTypeHandler}。
 */
@Mapper
public interface CiPipelineMapper extends BaseMapper<CiPipelineEntity> {
}

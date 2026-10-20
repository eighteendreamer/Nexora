package com.nexora.artifact.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.artifact.adapter.output.persistence.entity.ArtifactEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 制品 Mapper（仅数据访问）。
 */
@Mapper
public interface ArtifactMapper extends BaseMapper<ArtifactEntity> {
}

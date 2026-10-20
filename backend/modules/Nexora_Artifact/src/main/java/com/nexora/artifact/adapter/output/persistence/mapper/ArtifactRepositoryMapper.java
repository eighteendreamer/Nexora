package com.nexora.artifact.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.artifact.adapter.output.persistence.entity.ArtifactRepositoryEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 制品仓库 Mapper（仅数据访问）。
 */
@Mapper
public interface ArtifactRepositoryMapper extends BaseMapper<ArtifactRepositoryEntity> {
}

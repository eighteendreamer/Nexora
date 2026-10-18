package com.nexora.deployment.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.deployment.adapter.output.persistence.entity.DeploymentReleaseEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 发布单 Mapper（仅数据访问）。
 */
@Mapper
public interface DeploymentReleaseMapper extends BaseMapper<DeploymentReleaseEntity> {
}

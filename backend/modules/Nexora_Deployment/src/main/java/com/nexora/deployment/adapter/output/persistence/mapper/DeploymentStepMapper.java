package com.nexora.deployment.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.deployment.adapter.output.persistence.entity.DeploymentStepEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 部署历史 Mapper（仅数据访问）。
 */
@Mapper
public interface DeploymentStepMapper extends BaseMapper<DeploymentStepEntity> {
}

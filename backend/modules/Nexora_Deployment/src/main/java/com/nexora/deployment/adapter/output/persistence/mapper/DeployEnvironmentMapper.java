package com.nexora.deployment.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.deployment.adapter.output.persistence.entity.DeployEnvironmentEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 环境 Mapper（仅数据访问）。
 */
@Mapper
public interface DeployEnvironmentMapper extends BaseMapper<DeployEnvironmentEntity> {
}

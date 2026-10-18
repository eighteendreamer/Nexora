package com.nexora.deployment.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.deployment.adapter.output.persistence.entity.DeployTargetEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 部署目标 Mapper（仅数据访问）。
 */
@Mapper
public interface DeployTargetMapper extends BaseMapper<DeployTargetEntity> {
}

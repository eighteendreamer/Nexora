package com.nexora.organization.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.organization.adapter.output.persistence.entity.TeamEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 团队 Mapper。
 */
@Mapper
public interface TeamMapper extends BaseMapper<TeamEntity> {
}

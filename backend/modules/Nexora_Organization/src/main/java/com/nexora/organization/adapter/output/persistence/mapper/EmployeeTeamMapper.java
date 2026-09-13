package com.nexora.organization.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.organization.adapter.output.persistence.entity.EmployeeTeamEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 员工-团队关系 Mapper。
 */
@Mapper
public interface EmployeeTeamMapper extends BaseMapper<EmployeeTeamEntity> {
}

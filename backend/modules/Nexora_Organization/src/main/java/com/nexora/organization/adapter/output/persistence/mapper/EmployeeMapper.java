package com.nexora.organization.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.organization.adapter.output.persistence.entity.EmployeeEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 员工 Mapper。
 */
@Mapper
public interface EmployeeMapper extends BaseMapper<EmployeeEntity> {
}

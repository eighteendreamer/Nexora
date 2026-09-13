package com.nexora.organization.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.organization.adapter.output.persistence.entity.EmployeeDepartmentEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 员工-部门关系 Mapper。
 */
@Mapper
public interface EmployeeDepartmentMapper extends BaseMapper<EmployeeDepartmentEntity> {
}

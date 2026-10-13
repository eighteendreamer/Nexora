package com.nexora.cicd.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.cicd.adapter.output.persistence.entity.CiVariableEntity;
import org.apache.ibatis.annotations.Mapper;

/** 变量 Mapper（仅数据访问）。 */
@Mapper
public interface CiVariableMapper extends BaseMapper<CiVariableEntity> {
}

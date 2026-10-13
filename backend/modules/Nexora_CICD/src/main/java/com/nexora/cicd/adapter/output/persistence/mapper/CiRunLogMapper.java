package com.nexora.cicd.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.cicd.adapter.output.persistence.entity.CiRunLogEntity;
import org.apache.ibatis.annotations.Mapper;

/** 运行日志 Mapper（仅数据访问；append-only）。 */
@Mapper
public interface CiRunLogMapper extends BaseMapper<CiRunLogEntity> {
}

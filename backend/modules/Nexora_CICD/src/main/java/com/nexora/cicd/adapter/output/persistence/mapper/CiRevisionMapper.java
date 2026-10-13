package com.nexora.cicd.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.cicd.adapter.output.persistence.entity.CiRevisionEntity;
import org.apache.ibatis.annotations.Mapper;

/** 定义修订 Mapper（仅数据访问；append-only）。 */
@Mapper
public interface CiRevisionMapper extends BaseMapper<CiRevisionEntity> {
}

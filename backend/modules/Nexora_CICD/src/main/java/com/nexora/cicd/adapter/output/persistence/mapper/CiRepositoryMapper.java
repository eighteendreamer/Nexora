package com.nexora.cicd.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.cicd.adapter.output.persistence.entity.CiRepositoryEntity;
import org.apache.ibatis.annotations.Mapper;

/** 仓库 Mapper（仅数据访问——实施文档 §51）。 */
@Mapper
public interface CiRepositoryMapper extends BaseMapper<CiRepositoryEntity> {
}

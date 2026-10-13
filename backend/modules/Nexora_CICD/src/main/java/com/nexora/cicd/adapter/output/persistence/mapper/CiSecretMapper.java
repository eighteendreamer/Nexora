package com.nexora.cicd.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.cicd.adapter.output.persistence.entity.CiSecretEntity;
import org.apache.ibatis.annotations.Mapper;

/** 秘密 Mapper（仅数据访问；值只以密文形态出现）。 */
@Mapper
public interface CiSecretMapper extends BaseMapper<CiSecretEntity> {
}

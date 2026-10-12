package com.nexora.database.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.database.adapter.output.persistence.entity.DatabaseCredentialEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 数据库凭据 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 */
@Mapper
public interface DatabaseCredentialMapper extends BaseMapper<DatabaseCredentialEntity> {
}

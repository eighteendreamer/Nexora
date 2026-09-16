package com.nexora.iam.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.iam.adapter.output.persistence.entity.RolePermissionEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 角色-权限点 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 */
@Mapper
public interface RolePermissionMapper extends BaseMapper<RolePermissionEntity> {
}

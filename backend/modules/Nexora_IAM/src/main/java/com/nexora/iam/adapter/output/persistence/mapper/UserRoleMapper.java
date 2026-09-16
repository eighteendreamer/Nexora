package com.nexora.iam.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.iam.adapter.output.persistence.entity.UserRoleEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户-角色分配 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 */
@Mapper
public interface UserRoleMapper extends BaseMapper<UserRoleEntity> {
}

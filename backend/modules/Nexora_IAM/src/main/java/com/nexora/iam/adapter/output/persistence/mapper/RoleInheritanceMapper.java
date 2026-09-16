package com.nexora.iam.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.iam.adapter.output.persistence.entity.RoleInheritanceEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 角色继承 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 */
@Mapper
public interface RoleInheritanceMapper extends BaseMapper<RoleInheritanceEntity> {
}

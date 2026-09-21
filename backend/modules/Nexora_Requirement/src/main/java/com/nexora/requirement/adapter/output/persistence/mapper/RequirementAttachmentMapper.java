package com.nexora.requirement.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.requirement.adapter.output.persistence.entity.RequirementAttachmentEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 需求附件 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 */
@Mapper
public interface RequirementAttachmentMapper extends BaseMapper<RequirementAttachmentEntity> {
}

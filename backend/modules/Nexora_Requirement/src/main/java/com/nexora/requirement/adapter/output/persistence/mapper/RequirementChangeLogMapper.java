package com.nexora.requirement.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.requirement.adapter.output.persistence.entity.RequirementChangeLogEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 需求变更记录 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 *
 * <p>变更记录<strong>只追加、不可变</strong>，因此仓储实现里不会出现
 * {@code updateByQuery} / {@code deleteByQuery} 的调用——这条纪律由
 * {@code RequirementChangeLogRepository} 的接口形状保证（它没有 update / delete 方法）。
 */
@Mapper
public interface RequirementChangeLogMapper extends BaseMapper<RequirementChangeLogEntity> {
}

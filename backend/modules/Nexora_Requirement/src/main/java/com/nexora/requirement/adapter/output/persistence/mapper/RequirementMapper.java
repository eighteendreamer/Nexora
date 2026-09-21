package com.nexora.requirement.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.requirement.adapter.output.persistence.entity.RequirementEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 需求 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 * 复杂查询通过 {@code QueryWrapper} 在仓储实现中组合。
 *
 * <p><strong>刻意不指定显式 bean 名</strong>：Mapper 的 bean 名默认取短类名，
 * 本模块的 6 个 Mapper 类名在全仓唯一（已核对），因此不需要
 * {@code @Component("...")} 消歧——只有出现同名类时才由后加入的模块负责改名。
 */
@Mapper
public interface RequirementMapper extends BaseMapper<RequirementEntity> {
}

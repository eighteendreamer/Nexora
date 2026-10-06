package com.nexora.testcase.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.testcase.adapter.output.persistence.entity.TestSuiteEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 测试套件 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 *
 * <p><strong>子树的前缀替换不走本 Mapper</strong>：{@code path = 前缀 || 剩余部分}
 * 不是「实体字段赋值」的形状，仓储层用原生 SQL 表达
 * （与 M07 的 {@code RequirementRepositoryImpl}、M08 的
 * {@code TaskRepositoryImpl.moveSubtree} 同一取舍）。
 *
 * <p>本表<strong>没有 {@code jsonb} 列</strong>。
 */
@Mapper
public interface TestSuiteMapper extends BaseMapper<TestSuiteEntity> {
}

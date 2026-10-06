package com.nexora.testcase.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.testcase.adapter.output.persistence.entity.TestCaseStepEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 测试步骤 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 *
 * <p><strong>本 Mapper 的 {@code insert} 会被批量调用</b>
 * （整组替换 = 先删后插）：仓储层用 {@code insertBatch} 或循环 {@code insert}，
 * 两者都必须在<strong>同一事务</strong>内。
 *
 * <p>本表<strong>没有 {@code jsonb} 列</strong>。
 */
@Mapper
public interface TestCaseStepMapper extends BaseMapper<TestCaseStepEntity> {
}

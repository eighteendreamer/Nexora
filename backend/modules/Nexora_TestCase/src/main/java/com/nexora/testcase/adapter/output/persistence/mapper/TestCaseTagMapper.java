package com.nexora.testcase.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.testcase.adapter.output.persistence.entity.TestCaseTagEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用例标签关联 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 *
 * <p>⚠️ <strong>本表的「主键」是复合的</strong>
 * （{@code (test_case_id, label_id)}，没有代理键），
 * 而 MyBatis-Flex 的 {@code updateById} / {@code deleteById} 只按单个 {@code @Id} 定位
 * ——<strong>用它们会改/删掉该用例的所有标签行</strong>。
 * 删除一律走 {@code QueryWrapper}（{@code tenant_id + test_case_id}）。
 *
 * <p>本表<strong>没有 {@code jsonb} 列</strong>。
 */
@Mapper
public interface TestCaseTagMapper extends BaseMapper<TestCaseTagEntity> {
}

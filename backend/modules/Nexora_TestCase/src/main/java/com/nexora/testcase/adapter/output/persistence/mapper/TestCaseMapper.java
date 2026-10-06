package com.nexora.testcase.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.testcase.adapter.output.persistence.entity.TestCaseEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 测试用例 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 *
 * <p>本表<strong>没有 {@code jsonb} 列</strong>
 * （jsonb 在 {@code test_case_version.snapshot}）。
 */
@Mapper
public interface TestCaseMapper extends BaseMapper<TestCaseEntity> {
}

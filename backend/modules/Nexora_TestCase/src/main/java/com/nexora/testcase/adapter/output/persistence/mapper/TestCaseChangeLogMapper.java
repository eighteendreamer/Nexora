package com.nexora.testcase.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.testcase.adapter.output.persistence.entity.TestCaseChangeLogEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用例变更记录 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 *
 * <p>⚠️ <strong>本 Mapper <u>不应</u>被用于 {@code update} / {@code delete}</strong>：
 * 变更记录只追加、不可变（没有 {@code updated_at} 列）。
 * 仓储接口也刻意只提供 {@code append} / {@code appendAll}。
 *
 * <p>本表<strong>没有 {@code jsonb} 列</strong>。
 */
@Mapper
public interface TestCaseChangeLogMapper extends BaseMapper<TestCaseChangeLogEntity> {
}

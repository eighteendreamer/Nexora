package com.nexora.testcase.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.testcase.adapter.output.persistence.entity.TestProjectEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 测试项目 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 *
 * <p>本表<strong>没有 {@code jsonb} 列</strong>，因此不需要
 * {@code JsonbStringTypeHandler}。
 */
@Mapper
public interface TestProjectMapper extends BaseMapper<TestProjectEntity> {
}

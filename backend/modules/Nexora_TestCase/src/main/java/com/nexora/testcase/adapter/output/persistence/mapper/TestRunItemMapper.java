package com.nexora.testcase.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.testcase.adapter.output.persistence.entity.TestRunItemEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 测试执行轮次明细 Mapper。
 */
@Mapper
public interface TestRunItemMapper extends BaseMapper<TestRunItemEntity> {
}

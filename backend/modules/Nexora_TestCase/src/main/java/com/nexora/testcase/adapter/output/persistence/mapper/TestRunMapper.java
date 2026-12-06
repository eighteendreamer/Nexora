package com.nexora.testcase.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.testcase.adapter.output.persistence.entity.TestRunEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 测试执行轮次 Mapper。
 */
@Mapper
public interface TestRunMapper extends BaseMapper<TestRunEntity> {
}

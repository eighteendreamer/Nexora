package com.nexora.testcase.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.testcase.adapter.output.persistence.entity.TestCaseVersionEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用例版本 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 *
 * <p>⚠️ <strong>{@code snapshot} 是 {@code jsonb}，写入路径必须经过实体上的
 * {@link com.nexora.core.common.persistence.JsonbStringTypeHandler}</strong>。
 * 用 MyBatis 默认的 {@code StringTypeHandler} 会生成
 * {@code column "snapshot" is of type jsonb but expression is of type character varying}——
 * 该场景已在真实 PostgreSQL 18 上<strong>实测复现</strong>。
 *
 * <p>⚠️ <strong>本 Mapper <u>不应</u>被用于 {@code update}</strong>：
 * 版本表只追加、不可变（没有 {@code updated_at} 列）。
 * 仓储接口也刻意只提供 {@code append}。
 */
@Mapper
public interface TestCaseVersionMapper extends BaseMapper<TestCaseVersionEntity> {
}

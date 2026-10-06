package com.nexora.testcase.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.testcase.adapter.output.persistence.entity.TestCaseLinkEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用例外部链接 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 *
 * <p>⚠️ <strong>{@code url} 列有安全边界 CHECK</strong>
 * （{@code ck_test_case_link_url_scheme}：{@code url ~ '^https?://'}）——
 * 它拦的是 {@code javascript:} / {@code data:} 这类会被前端渲染成可点链接的 scheme，
 * <strong>一个存储型 XSS 的入口</strong>。
 *
 * <p>本表<strong>没有 {@code jsonb} 列</strong>。
 */
@Mapper
public interface TestCaseLinkMapper extends BaseMapper<TestCaseLinkEntity> {
}

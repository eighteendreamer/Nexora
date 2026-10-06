package com.nexora.testcase.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.testcase.adapter.output.persistence.entity.TestCaseAttachmentEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用例附件 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 *
 * <p>⚠️ <strong>乐观锁更新必须用 {@code updateByQuery(entity, false, wrapper)}</strong>
 * （{@code ignoreNulls = false}）：「标记失败时清空 {@code storage_key}」是一个
 * 把列写成 {@code NULL} 的操作，用默认的 {@code ignoreNulls = true} 会让它
 * <strong>静默无效</strong>，然后被 {@code ck_test_case_attachment_failed_no_key} 拒绝——
 * 用户看到「附件不可修改」而真实原因是「键没被清掉」。
 *
 * <p>本表<strong>没有 {@code jsonb} 列</strong>
 * （{@code 02-domain-model.md} §8.3 明确不加 {@code metadata}）。
 */
@Mapper
public interface TestCaseAttachmentMapper extends BaseMapper<TestCaseAttachmentEntity> {
}

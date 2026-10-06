package com.nexora.testcase.application.command;

/**
 * 关联 / 解除关联任务的命令（对应 {@code PUT /api/v1/test-cases/{id}/task}）。
 *
 * <p>对应 {@code 04-api-contract.md} §8.2。与
 * {@link LinkRequirementCommand} <strong>逐字同形</strong>，但两者刻意不合并：
 * 它们的错误码虽然共用 {@code TEST_CASE_LINK_*}，但
 * <strong>校验的 Facade 不同</strong>（{@code TaskQueryFacade} vs
 * {@code RequirementQueryFacade}），且文案里的名词不同。
 * 合并后要传一个「名词」参数——那是把一个类型问题降级成字符串约定。
 *
 * <p>⚠️ <strong>{@code present} 的语义与 {@link LinkRequirementCommand} 相同</strong>
 * （「字段缺失」不改、「字段为 null」清空）。
 *
 * @param taskId  任务标识；{@code present = true} 时为 {@code null} 表示解除关联
 * @param present 请求体里是否提供了 {@code taskId}
 * @param version 乐观锁版本（必填）
 */
public record LinkTaskCommand(
        Long taskId,
        boolean present,
        Long version) {
}

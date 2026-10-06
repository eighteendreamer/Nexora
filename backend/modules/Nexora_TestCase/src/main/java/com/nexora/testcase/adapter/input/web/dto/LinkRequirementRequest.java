package com.nexora.testcase.adapter.input.web.dto;

import com.nexora.testcase.application.command.LinkRequirementCommand;
import jakarta.validation.constraints.NotNull;

/**
 * 关联 / 解除关联需求请求（{@code PUT /api/v1/test-cases/{id}/requirement}）。
 *
 * <p>对应 {@code 04-api-contract.md} §8.1。
 *
 * <p>⚠️ <strong>{@code requirementId} 允许为 {@code null}</strong>（解除关联），
 * 因此<strong>不能</strong>用 {@code @NotNull}。但「不传」与「传 null」
 * 在 {@code PUT} 的语义下<strong>不同</strong>：
 * <ul>
 *   <li>请求体里<strong>没有</strong> {@code requirementId} → 不改这一列</li>
 *   <li>显式传 {@code null} → <strong>清空</strong>（解除关联）</li>
 * </ul>
 *
 * <p>⚠️ <strong>这在 record 上无法自动区分</strong>（Jackson 反序列化后都是 {@code null}），
 * 因此本 DTO 用<strong>显式的 {@code present} 标志</strong>表达「请求体里提供了这个字段」。
 * 这个区分是决策 D30 的核心：
 * 统一成「缺失即清空」会<strong>误清空另一列</strong>
 * （「我只想改任务关联，不想动需求关联」是常见诉求）。
 *
 * @param requirementId 需求标识；{@code present = true} 时为 {@code null} 表示解除关联
 * @param present       请求体里是否提供了 {@code requirementId}
 * @param version       乐观锁版本（必填）
 */
public record LinkRequirementRequest(
        Long requirementId,
        Boolean present,

        @NotNull(message = "写请求必须携带版本号（乐观锁）")
        Long version) {

    /**
     * 转成应用层命令。
     *
     * <p>⚠️ {@code present} 缺省为 {@code true}：调用方既然构造了这个请求体，
     * 就说明它在表达「我要改这一列」。真正的「不传」应当在 DTO 层
     * 由 {@code present = false} 显式给出（由控制器按请求体是否含该键决定）。
     *
     * @return 关联命令
     */
    public LinkRequirementCommand toCommand() {
        return new LinkRequirementCommand(
                requirementId, present == null || present, version);
    }
}

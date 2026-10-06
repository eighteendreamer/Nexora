package com.nexora.testcase.adapter.input.web.dto;

import com.nexora.testcase.application.command.MoveTestSuiteCommand;
import jakarta.validation.constraints.NotNull;

/**
 * 移动测试套件请求（{@code POST /api/v1/test-suites/{id}/move}）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.4。<strong>高危 + 二次确认</strong>。
 *
 * <p>⚠️ <strong>{@code newParentId} 允许为 {@code null}</strong>（提升为根套件），
 * 因此它<strong>不能</strong>用 {@code @NotNull} ——
 * 而「不传」与「传 null」在这里<strong>语义相同</strong>（都是提升为根），
 * 所以不需要 {@code present} 标志。
 *
 * @param newParentId 新父套件，可为 {@code null}（提升为根）
 * @param version     乐观锁版本（必填）
 * @param confirmed   是否已二次确认（{@code true} 才放行）
 */
public record MoveTestSuiteRequest(
        Long newParentId,

        @NotNull(message = "写请求必须携带版本号（乐观锁）")
        Long version,

        Boolean confirmed) {

    /**
     * 转成应用层命令。
     *
     * @return 移动命令
     */
    public MoveTestSuiteCommand toCommand() {
        return new MoveTestSuiteCommand(newParentId, version, confirmed);
    }
}

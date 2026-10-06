package com.nexora.testcase.adapter.input.web.dto;

import com.nexora.testcase.application.command.TransitionCommand;
import jakarta.validation.constraints.NotNull;

/**
 * 用例状态流转请求（{@code POST /api/v1/test-cases/{id}/{activate|deprecate|archive}}）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.7。
 *
 * <p><strong>没有 {@code status} 字段</strong>：目标状态由<strong>端点名</strong>决定——
 * 一动作一端点让「端点名即意图」，且权限点可以按端点区分
 * （{@code testcase:archive} 独立于 {@code testcase:status:change}）。
 *
 * @param version   乐观锁版本（必填）
 * @param confirmed 是否已二次确认；<strong>只有 {@code archive} 需要</strong>
 */
public record TransitionRequest(
        @NotNull(message = "写请求必须携带版本号（乐观锁）")
        Long version,

        Boolean confirmed) {

    /**
     * 转成应用层命令。
     *
     * @return 流转命令
     */
    public TransitionCommand toCommand() {
        return new TransitionCommand(version, confirmed);
    }
}

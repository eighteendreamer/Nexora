package com.nexora.testcase.adapter.input.web.dto;

import com.nexora.testcase.application.command.LinkTaskCommand;
import jakarta.validation.constraints.NotNull;

/**
 * 关联 / 解除关联任务请求（{@code PUT /api/v1/test-cases/{id}/task}）。
 *
 * <p>对应 {@code 04-api-contract.md} §8.2。与
 * {@link LinkRequirementRequest} <strong>逐字同形</strong>，但两者刻意不合并：
 * 校验的 Facade 不同，且文案里的名词不同。
 *
 * @param taskId  任务标识；{@code present = true} 时为 {@code null} 表示解除关联
 * @param present 请求体里是否提供了 {@code taskId}
 * @param version 乐观锁版本（必填）
 */
public record LinkTaskRequest(
        Long taskId,
        Boolean present,

        @NotNull(message = "写请求必须携带版本号（乐观锁）")
        Long version) {

    /**
     * 转成应用层命令。
     *
     * @return 关联命令
     */
    public LinkTaskCommand toCommand() {
        return new LinkTaskCommand(taskId, present == null || present, version);
    }
}

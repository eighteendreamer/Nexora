package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.command.ReopenTaskCommand;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 重开任务请求（{@code DONE → REOPENED}，<strong>仅 Bug</strong>）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.1 与 §4.3。非 Bug 的任务重开会返回
 * {@code TASK_REOPEN_ONLY_FOR_BUG}（409）。
 *
 * <p><strong>理由必填</strong>：重开会清空 {@code completedAt} 并写
 * {@code reopenedAt} + {@code reopenReason}——它是「完成」这一历史事实的撤销，
 * 没有理由的重开在事后无法解释。它<strong>不要求二次确认</strong>（决策 D51 的反面：
 * 重开是可逆的，再次完成即可回到 {@code DONE}）。
 *
 * @param reason  重开理由（1–1000），必填
 * @param version 乐观锁版本，必填
 */
public record ReopenTaskRequest(
        @NotBlank(message = "重开任务必须说明理由")
        @Size(max = 1000, message = "重开理由不能超过 1000 个字符")
        String reason,
        @NotNull(message = "重开任务必须提供 version（乐观锁）")
        Long version) {

    /**
     * 转成应用层命令。
     *
     * @return 重开命令
     */
    public ReopenTaskCommand toCommand() {
        return new ReopenTaskCommand(reason, version);
    }
}

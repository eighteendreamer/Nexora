package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.command.MoveTaskCommand;
import jakarta.validation.constraints.NotNull;

/**
 * 移动任务请求（改父，<strong>高危</strong>，需二次确认）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.7。
 *
 * <p><strong>{@code parentId} 为 {@code null} = 移到根</strong>（合法）。
 * 与 {@link AssignTaskRequest} 同因用 {@code PUT} 表达槽位语义——
 * {@code PATCH} 无法区分「不改父」与「移到根」。
 *
 * <p><strong>为什么高危</strong>：移动会<strong>批量改写后代的物化路径</strong>
 * （一次操作可能影响整棵子树）。响应里的 {@code affectedCount} 让这个批量副作用可见
 * （契约 §3.7）。
 *
 * <p><strong>{@code confirmed} 用包装类型，且<u>不做</u>适配层归一</strong>：JSON 里缺少
 * 该字段时反序列化结果为 {@code null}，与显式 {@code false} 一样都走 428 ——
 * 「{@code null} 视为未确认」由 {@code CommandSupport.requireConfirmed} 唯一实现
 * （契约 {@code 04-api-contract.md} §1.8），适配层再归一就会多出第二套链路。
 *
 * @param version   乐观锁版本，必填
 * @param parentId  新父任务标识，可为 {@code null}（移到根）
 * @param confirmed 是否已二次确认，只有 {@code true} 才算已确认
 */
public record MoveTaskRequest(
        @NotNull(message = "移动任务必须提供 version（乐观锁）")
        Long version,
        Long parentId,
        Boolean confirmed) {

    /**
     * 转成应用层命令。
     *
     * @return 移动命令
     */
    public MoveTaskCommand toCommand() {
        return new MoveTaskCommand(version, parentId, confirmed);
    }
}

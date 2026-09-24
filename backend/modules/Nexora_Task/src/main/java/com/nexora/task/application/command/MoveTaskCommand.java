package com.nexora.task.application.command;

/**
 * 移动任务（改父）的命令（对应 {@code PUT /api/v1/tasks/{taskId}/parent}）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.7。<strong>高危动作</strong>
 * （会批量改后代的物化路径），要求二次确认。
 *
 * <p>六项校验（{@code 02-domain-model.md} §8.1）：父存在 / 父可见 / <strong>同项目</strong> /
 * 非自身 / <strong>不产生环</strong> / 深度不超限。
 *
 * @param version   乐观锁版本（必填）
 * @param parentId  新父任务，{@code null} 表示移到根
 * @param confirmed 二次确认标志（必须为 {@code true}，否则 428）
 */
public record MoveTaskCommand(Long version, Long parentId, Boolean confirmed) {
}

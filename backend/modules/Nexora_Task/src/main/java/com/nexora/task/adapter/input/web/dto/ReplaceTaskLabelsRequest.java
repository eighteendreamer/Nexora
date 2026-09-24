package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.command.ReplaceTaskLabelsCommand;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * 整体替换任务标签请求。
 *
 * <p>对应 {@code 04-api-contract.md} §8.4。
 *
 * <p><strong>「整体替换」与关联需求同因</strong>：未出现在 {@code labelIds} 里的
 * 标签关联会被解除。空数组 = 清空全部标签（合法）。
 *
 * <p>标签必须属于任务所在项目（一次 {@code labelsOf} 比对），数量上限（默认 10）
 * 由配置决定。校验在应用层完成，非法标签返回 {@code TASK_LABEL_NOT_IN_PROJECT}。
 *
 * @param version  乐观锁版本，必填
 * @param labelIds 目标标签标识集合，可为 {@code null}（等同清空）
 */
public record ReplaceTaskLabelsRequest(
        @NotNull(message = "替换标签必须提供 version（乐观锁）")
        Long version,
        List<Long> labelIds) {

    /**
     * 转成应用层命令。
     *
     * @return 替换命令
     */
    public ReplaceTaskLabelsCommand toCommand() {
        return new ReplaceTaskLabelsCommand(version, labelIds);
    }
}

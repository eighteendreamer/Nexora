package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.command.ChangeTaskTypeCommand;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 变更任务类型请求（<strong>高危</strong>，需二次确认）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.5。
 *
 * <p><strong>为什么单独一个端点而不是 {@code PATCH} 的一个字段</strong>：
 * 「改类型」会改变任务的<strong>可达状态集合</strong>（{@code BUG} 才能
 * {@code verify} / {@code reopen}），因此它需要自己的二次确认与自己的审计动作
 * （{@code task.type.change}）。把它藏在 {@code PATCH} 里会让「高危」这个属性丢失。
 *
 * <p><strong>{@code confirmed} 用包装类型，且<u>不做</u>适配层归一</strong>：JSON 里缺少
 * 该字段时反序列化结果为 {@code null}，与显式 {@code false} 一样都走 428 ——
 * 「{@code null} 视为未确认」由 {@code CommandSupport.requireConfirmed} 唯一实现
 * （契约 {@code 04-api-contract.md} §1.8），适配层再归一就会多出第二套链路。
 *
 * @param version   乐观锁版本，必填
 * @param taskType  目标类型（5 个取值之一），必填
 * @param confirmed 是否已二次确认，只有 {@code true} 才算已确认
 */
public record ChangeTaskTypeRequest(
        @NotNull(message = "变更任务类型必须提供 version（乐观锁）")
        Long version,
        @NotBlank(message = "变更任务类型必须提供 taskType")
        String taskType,
        Boolean confirmed) {

    /**
     * 转成应用层命令。
     *
     * @return 改类型命令
     */
    public ChangeTaskTypeCommand toCommand() {
        return new ChangeTaskTypeCommand(version, taskType, confirmed);
    }
}

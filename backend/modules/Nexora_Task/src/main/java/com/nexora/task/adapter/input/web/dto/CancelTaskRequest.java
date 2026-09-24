package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.command.CancelTaskCommand;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 取消任务请求（<strong>高危</strong>，需二次确认）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.1 与 §4.5。
 *
 * <p><strong>取消是任务的「删除」语义</strong>：M08 没有
 * {@code DELETE /tasks/{taskId}}（契约 §3.8）——任务被用例、工时、变更记录与审计
 * 引用，物理删除会让这些引用悬空。「不要这个任务了」用取消表达。
 *
 * <p><strong>{@code reason} 必填</strong>：取消是一条会进入审计与变更记录的
 * 事实，没有理由的取消在事后无法解释。
 *
 * <p><strong>{@code confirmed} 用包装类型并在适配层归一</strong>：JSON 里缺少该字段时
 * 反序列化结果为 {@code null}，与显式 {@code false} 是两种输入。应用层的
 * {@code CommandSupport.requireConfirmed} 接收原始 {@code boolean}，直接把 {@code null}
 * 交下去会抛 {@code NullPointerException}（500）而不是契约要求的 428。
 * 因此这里统一用 {@code Boolean.TRUE.equals(...)} 归一：<strong>只有显式
 * {@code true} 才算已确认</strong>，漏传与 {@code false} 一律走 428
 * （{@code 04-api-contract.md} §1.8、{@code 09-test-plan.md} 用例 178）。
 *
 * @param reason    取消理由（1–1000），必填
 * @param version   乐观锁版本，必填
 * @param confirmed 是否已二次确认，只有 {@code true} 才算已确认
 */
public record CancelTaskRequest(
        @NotBlank(message = "取消任务必须说明理由")
        @Size(max = 1000, message = "取消理由不能超过 1000 个字符")
        String reason,
        @NotNull(message = "取消任务必须提供 version（乐观锁）")
        Long version,
        Boolean confirmed) {

    /**
     * 转成应用层命令。
     *
     * @return 取消命令
     */
    public CancelTaskCommand toCommand() {
        return new CancelTaskCommand(reason, version, Boolean.TRUE.equals(confirmed));
    }
}

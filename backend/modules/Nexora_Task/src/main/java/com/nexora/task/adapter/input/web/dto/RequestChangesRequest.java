package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.command.RequestChangesCommand;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 请求修改请求（{@code REVIEW → IN_PROGRESS}）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.1：{@code request-changes} 的
 * <strong>理由必填</strong>——驳回而不说原因会让提交者无从修改。
 *
 * <p><strong>理由用 {@code @NotBlank} + {@code @Size} 而不是只靠应用层</strong>：
 * 空白理由在参数绑定阶段就该被拒，而不是走到领域层再报
 * {@code TASK_REASON_REQUIRED}——两者的区别是「请求体形状不对」与
 * 「业务规则不允许」，前端需要区分。
 *
 * @param reason  请求修改的理由（1–1000），必填
 * @param version 乐观锁版本，必填
 */
public record RequestChangesRequest(
        @NotBlank(message = "请求修改必须说明理由")
        @Size(max = 1000, message = "请求修改的理由不能超过 1000 个字符")
        String reason,
        @NotNull(message = "请求修改必须提供 version（乐观锁）")
        Long version) {

    /**
     * 转成应用层命令。
     *
     * @return 请求修改命令
     */
    public RequestChangesCommand toCommand() {
        return new RequestChangesCommand(reason, version);
    }
}

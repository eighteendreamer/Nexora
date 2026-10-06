package com.nexora.testcase.adapter.input.web.dto;

import com.nexora.testcase.application.command.ReplaceTagsCommand;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * 替换用例标签请求（{@code PUT /api/v1/test-cases/{id}/tags}）。
 *
 * <p>对应 {@code 04-api-contract.md} §7.2。<strong>整体替换</strong>。
 *
 * <p>⚠️ <strong>空数组 = 清空全部标签</strong>，与「不传」不同：
 * {@code PUT} 的语义是「这份列表就是全部」，因此没有「不传」这个状态。
 *
 * @param labelIds 新的标签标识列表（可为空 = 清空；上限 20）
 * @param version  乐观锁版本（必填）
 */
public record ReplaceTagsRequest(
        List<Long> labelIds,

        @NotNull(message = "写请求必须携带版本号（乐观锁）")
        Long version) {

    /**
     * 转成应用层命令。
     *
     * @return 替换命令
     */
    public ReplaceTagsCommand toCommand() {
        return new ReplaceTagsCommand(labelIds, version);
    }
}

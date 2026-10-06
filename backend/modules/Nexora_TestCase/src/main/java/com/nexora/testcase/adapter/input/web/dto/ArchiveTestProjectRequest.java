package com.nexora.testcase.adapter.input.web.dto;

import com.nexora.testcase.application.command.ArchiveTestProjectCommand;
import jakarta.validation.constraints.NotNull;

/**
 * 归档测试项目请求（{@code POST /api/v1/test-projects/{id}/archive}）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.3。<strong>高危 + 二次确认</strong>。
 *
 * @param version   乐观锁版本（必填）
 * @param confirmed 是否已二次确认（{@code true} 才放行；缺省或 {@code false} → 428）
 */
public record ArchiveTestProjectRequest(
        @NotNull(message = "写请求必须携带版本号（乐观锁）")
        Long version,

        Boolean confirmed) {

    /**
     * 转成应用层命令。
     *
     * @return 归档命令
     */
    public ArchiveTestProjectCommand toCommand() {
        return new ArchiveTestProjectCommand(version, confirmed);
    }
}

package com.nexora.testcase.adapter.input.web.dto;

import com.nexora.testcase.application.command.DeleteTestProjectCommand;

/**
 * 删除测试项目请求（{@code DELETE /api/v1/test-projects/{id}}）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.3。<strong>高危 + 二次确认</strong>。
 *
 * <p>⚠️ {@code DELETE} 的请求体在 HTTP 里是<strong>可选</strong>的，
 * 因此 {@code confirmed} 用 {@code @RequestParam} 而不是请求体——
 * 有些客户端（与部分代理）会丢弃 DELETE 的 body，
 * 那会让「我明明确认了」变成 428 且<strong>无从解释</strong>。
 *
 * @param confirmed 是否已二次确认（{@code true} 才放行）
 */
public record DeleteTestProjectRequest(
        Boolean confirmed) {

    /**
     * 转成应用层命令。
     *
     * @return 删除命令
     */
    public DeleteTestProjectCommand toCommand() {
        return new DeleteTestProjectCommand(confirmed);
    }
}

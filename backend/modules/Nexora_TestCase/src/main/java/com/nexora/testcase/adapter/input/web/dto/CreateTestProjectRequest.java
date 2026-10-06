package com.nexora.testcase.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 创建测试项目请求（{@code POST /api/v1/projects/{projectId}/test-projects}）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.1。
 *
 * @param name        名称（必填，1–128）
 * @param description 描述，可为 {@code null}（≤ 2000）
 */
public record CreateTestProjectRequest(
        @NotBlank(message = "测试项目名称不能为空")
        @Size(max = 128, message = "测试项目名称不能超过 128 个字符")
        String name,

        @Size(max = 2000, message = "测试项目描述不能超过 2000 个字符")
        String description) {
}

package com.nexora.testcase.adapter.input.web.dto;

import com.nexora.testcase.application.command.CreateTestSuiteCommand;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 创建测试套件请求（{@code POST /api/v1/test-projects/{id}/test-suites}）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.4。
 *
 * <p><strong>没有 {@code sortOrder}</strong>：新套件的排序值 = 同级最大 + 10——
 * 让客户端传会让「插入到中间」需要重排全组。
 *
 * @param parentId 父套件，可为 {@code null}（根套件）
 * @param name     名称（必填，1–128）
 */
public record CreateTestSuiteRequest(
        Long parentId,

        @NotBlank(message = "套件名称不能为空")
        @Size(max = 128, message = "套件名称不能超过 128 个字符")
        String name) {

    /**
     * 转成应用层命令。
     *
     * @param testProjectId 测试项目标识（来自路径）
     * @return 创建命令
     */
    public CreateTestSuiteCommand toCommand(long testProjectId) {
        return new CreateTestSuiteCommand(testProjectId, parentId, name);
    }
}

package com.nexora.testcase.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 创建测试执行轮次的请求体（{@code POST /api/v1/test-projects/{testProjectId}/runs}）。
 *
 * @param name        执行轮次名称
 * @param environment 执行环境（如 STAGING / QA），可为 {@code null}
 * @param testCaseIds 选中的用例标识列表；为空时默认纳入测试项目下的生效用例
 */
public record CreateTestRunRequest(
        @NotBlank(message = "执行轮次名称不能为空")
        @Size(max = 128, message = "执行轮次名称不能超过 128 个字符")
        String name,

        @Size(max = 64, message = "测试环境不能超过 64 个字符")
        String environment,

        List<Long> testCaseIds) {
}

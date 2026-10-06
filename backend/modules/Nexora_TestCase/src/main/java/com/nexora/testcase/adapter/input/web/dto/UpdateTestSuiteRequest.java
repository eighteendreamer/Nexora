package com.nexora.testcase.adapter.input.web.dto;

import com.nexora.testcase.application.command.UpdateTestSuiteCommand;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 更新测试套件请求（{@code PATCH /api/v1/test-suites/{id}}）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.4。
 *
 * <p><strong>「字段缺失」由值是否为 {@code null} 判断</strong>：
 * 套件的两个可改字段（名称、排序值）<strong>都不可清空</strong>
 * （名称是必填，排序值是数字），因此这里不需要 {@code clearXxx} 标志——
 * 不传即不修改。
 *
 * <p>⚠️ <strong>没有 {@code parentId}</strong>：移动套件是独立端点，
 * 它是高危且需要二次确认，藏进 {@code PATCH} 会让「高危」这个属性丢失。
 *
 * @param name      新名称，可为 {@code null}（不修改）
 * @param sortOrder 新排序值，可为 {@code null}（不修改）
 * @param version   乐观锁版本（必填）
 */
public record UpdateTestSuiteRequest(
        @Size(max = 128, message = "套件名称不能超过 128 个字符")
        String name,

        Integer sortOrder,

        @NotNull(message = "写请求必须携带版本号（乐观锁）")
        Long version) {

    /**
     * 转成应用层命令。
     *
     * @return 更新命令
     */
    public UpdateTestSuiteCommand toCommand() {
        Set<String> presentFields = new LinkedHashSet<>();
        if (name != null) {
            presentFields.add(UpdateTestSuiteCommand.FIELD_NAME);
        }
        if (sortOrder != null) {
            presentFields.add(UpdateTestSuiteCommand.FIELD_SORT_ORDER);
        }
        return new UpdateTestSuiteCommand(presentFields, name, sortOrder, version);
    }
}

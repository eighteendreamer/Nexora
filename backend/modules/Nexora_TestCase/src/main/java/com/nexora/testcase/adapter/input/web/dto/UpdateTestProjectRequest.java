package com.nexora.testcase.adapter.input.web.dto;

import com.nexora.testcase.application.command.UpdateTestProjectCommand;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 更新测试项目请求（{@code PATCH /api/v1/test-projects/{id}}）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.3。
 *
 * <p><strong>「字段缺失」与「字段为 {@code null}」的区分在这里落地</strong>
 * （契约 §3.3 的语义）：请求体里<strong>没有</strong> {@code name} 时，
 * Jackson 反序列化后 {@code name} 也是 {@code null} ——
 * 与「显式传 {@code null}」在 record 上<strong>无法区分</strong>。
 *
 * <p>因此本 DTO 用<strong>显式的 {@code clearDescription} 标志</strong>
 * 表达「清空描述」：
 * <ul>
 *   <li>不传 {@code name} → 不修改名称</li>
 *   <li>传 {@code clearDescription = true} → 清空描述</li>
 *   <li>传 {@code description} → 修改描述</li>
 * </ul>
 *
 * <p>⚠️ <strong>为什么不像 M08 那样用 {@code presentFields}</strong>：
 * M08 的 {@code TaskEditor} 需要区分 8 个字段，用集合更省；
 * M09 的测试项目只有 2 个字段，且其中只有描述可清空——
 * 一个布尔标志比一个集合更直白，且<strong>不会出现「集合里有字段但值是 null」的歧义</strong>。
 *
 * @param name             新名称，可为 {@code null}（不修改）
 * @param description      新描述，可为 {@code null}
 * @param clearDescription 是否清空描述（{@code true} 时忽略 {@code description}）
 * @param version          乐观锁版本（必填）
 */
public record UpdateTestProjectRequest(
        @Size(max = 128, message = "测试项目名称不能超过 128 个字符")
        String name,

        @Size(max = 2000, message = "测试项目描述不能超过 2000 个字符")
        String description,

        Boolean clearDescription,

        @NotNull(message = "写请求必须携带版本号（乐观锁）")
        Long version) {

    /**
     * 转成应用层命令。
     *
     * @return 更新命令
     */
    public UpdateTestProjectCommand toCommand() {
        Set<String> presentFields = new LinkedHashSet<>();
        if (name != null) {
            presentFields.add(UpdateTestProjectCommand.FIELD_NAME);
        }
        if (Boolean.TRUE.equals(clearDescription) || description != null) {
            presentFields.add(UpdateTestProjectCommand.FIELD_DESCRIPTION);
        }
        String effectiveDescription =
                Boolean.TRUE.equals(clearDescription) ? null : description;
        return new UpdateTestProjectCommand(
                presentFields, name, effectiveDescription, version);
    }
}

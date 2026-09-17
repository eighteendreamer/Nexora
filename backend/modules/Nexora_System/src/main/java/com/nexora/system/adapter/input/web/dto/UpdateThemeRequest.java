package com.nexora.system.adapter.input.web.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Map;

/**
 * 更新主题请求。
 *
 * <p>对应 {@code 04-api-contract.md} §9。**刻意不含 {@code tenantId}**：
 * 租户标识由 {@code TenantContext} 提供，不接受请求体自报（契约 §1.2）。
 *
 * <p>{@code variables} 用 {@code @NotNull} 而不是给默认空对象：漏传时宁可报错，
 * 也不接受被静默当成「清空所有变量」——那会把主题恢复成设计基线，
 * 而调用方以为只是改了个名称。
 *
 * <p>变量键的白名单校验<strong>不在注解里</strong>：白名单是领域不变式
 * （见 {@code ThemeVariables}），放在这里会出现「校验规则两处各写一份」，
 * 迟早漂移。请求体只保证「是个对象」。
 *
 * @param name      新名称，可为 {@code null}（沿用原名）
 * @param variables 主题变量（仅白名单键）
 */
public record UpdateThemeRequest(
        @Size(max = 64, message = "主题名称不能超过 64 个字符") String name,
        @NotNull(message = "必须显式声明主题变量") Map<String, String> variables) {
}

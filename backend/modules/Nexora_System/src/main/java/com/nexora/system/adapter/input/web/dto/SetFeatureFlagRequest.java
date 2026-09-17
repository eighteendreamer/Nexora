package com.nexora.system.adapter.input.web.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 设置功能开关请求。
 *
 * <p>对应 {@code 04-api-contract.md} §5。**刻意不含 {@code tenantId}**：
 * 契约示例的请求体里带 {@code tenantId}，但写接口只接受上下文或路径参数里的租户，
 * 不接受请求体自报租户（契约 §1.2）；租户标识由 {@code TenantContext} 提供。
 *
 * <p>{@code enabled} 用装箱类型 + {@code @NotNull}：漏传时宁可报错，
 * 也不接受被静默当作 {@code false} 把功能关掉（契约 §1.2）。
 *
 * @param enabled     目标状态
 * @param description 说明，可为 {@code null}
 */
public record SetFeatureFlagRequest(
        @NotNull(message = "必须显式声明开关状态") Boolean enabled,
        @Size(max = 512, message = "说明不能超过 512 个字符") String description) {
}

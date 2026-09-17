package com.nexora.system.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 设置系统参数请求。
 *
 * <p>对应 {@code 04-api-contract.md} §4.3。**刻意不含 {@code tenantId}**：
 * 写接口只接受上下文或路径参数里的租户，不接受请求体自报租户（契约 §1.2）。
 * 把它放进请求体，迟早会有人从请求体透传，跨租户写入就是这么来的。
 *
 * @param value       值；敏感项（{@code sensitive = true}）只接受 {@code vault://} 引用
 * @param valueType   值类型：STRING / NUMBER / BOOLEAN / JSON；已存在的配置键会沿用其
 *                    已声明的类型，此处只做一致性校验，可为 {@code null}
 * @param description 说明，可为 {@code null}
 */
public record SetSystemConfigRequest(
        @NotBlank(message = "配置值不能为空")
        @Size(max = 4096, message = "配置值不能超过 4096 个字符")
        String value,
        @Pattern(
                regexp = "STRING|NUMBER|BOOLEAN|JSON",
                message = "值类型只支持 STRING / NUMBER / BOOLEAN / JSON")
        String valueType,
        @Size(max = 512, message = "说明不能超过 512 个字符") String description) {
}

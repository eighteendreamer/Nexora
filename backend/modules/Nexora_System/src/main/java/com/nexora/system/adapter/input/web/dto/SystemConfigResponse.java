package com.nexora.system.adapter.input.web.dto;

import com.nexora.system.application.query.SystemConfigView;

/**
 * 系统参数响应（<strong>带来源标记</strong>）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.1。{@code origin} 与 {@code platformValue}
 * 不是装饰，而是管理界面能安全「恢复默认」的<strong>前提</strong>：
 * 没有它们，管理员改完配置就无法判断哪些是覆盖、哪些是继承（决策 D24）。
 *
 * <p><strong>{@code value} 与 {@code platformValue} 对敏感项一律返回掩码
 * {@code ******}，不回显真实值</strong>（契约 §4.4）。掩码在应用层读模型
 * {@link SystemConfigView} 中完成，本 DTO 只做透传，避免出现第二处掩码实现。
 *
 * @param key            配置键
 * @param value          生效值（租户覆盖优先，否则平台默认）；敏感项为掩码
 * @param valueType      值类型
 * @param description    说明，可为 {@code null}
 * @param sensitive      是否敏感
 * @param editable       是否允许在管理界面修改
 * @param origin         生效值的来源：TENANT / PLATFORM_DEFAULT
 * @param sourceTenantId 提供生效值的租户标识，平台默认为 {@code 0}
 * @param platformValue  平台默认值；平台未定义时为 {@code null}，敏感项为掩码
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record SystemConfigResponse(
        String key,
        String value,
        String valueType,
        String description,
        boolean sensitive,
        boolean editable,
        String origin,
        long sourceTenantId,
        String platformValue) {

    /**
     * 由读模型转换。
     *
     * @param view 系统参数读模型
     * @return 系统参数响应
     */
    public static SystemConfigResponse from(SystemConfigView view) {
        return new SystemConfigResponse(
                view.key(),
                view.value(),
                view.valueType(),
                view.description(),
                view.sensitive(),
                view.editable(),
                view.origin().name(),
                view.sourceTenantId(),
                view.platformValue());
    }
}

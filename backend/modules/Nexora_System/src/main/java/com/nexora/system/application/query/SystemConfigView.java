package com.nexora.system.application.query;

import com.nexora.system.domain.model.ConfigOrigin;
import com.nexora.system.domain.model.ResolvedConfig;
import com.nexora.system.domain.model.SystemConfig;

/**
 * 系统参数读模型（<strong>带来源标记</strong>）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.1。这里多出来的 {@code origin} 与
 * {@code platformValue} 不是装饰，而是管理界面能安全「恢复默认」的<strong>前提</strong>：
 * 没有它们，管理员改完配置就无法判断哪些是覆盖、哪些是继承，只能删掉再猜
 * 原来的值是什么（决策 D24）。
 *
 * <p>敏感值一律掩码：{@code value} 与 {@code platformValue} 都返回 {@code ******}，
 * 不回显真实值（{@code 02-domain-model.md} §11）。
 *
 * @param key            配置键
 * @param value          生效值（租户覆盖优先，否则平台默认）；敏感项掩码
 * @param valueType      值类型
 * @param description    说明
 * @param sensitive      是否敏感
 * @param editable       是否允许在管理界面修改
 * @param origin         生效值的来源
 * @param sourceTenantId 提供生效值的租户标识，平台默认为 {@code 0}
 * @param platformValue  平台默认值，平台未定义时为 {@code null}；敏感项掩码
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record SystemConfigView(
        String key,
        String value,
        String valueType,
        String description,
        boolean sensitive,
        boolean editable,
        ConfigOrigin origin,
        long sourceTenantId,
        String platformValue) {

    /** 敏感值掩码，与 {@code 04-api-contract.md} §4.4 一致。 */
    public static final String MASKED_VALUE = "******";

    /**
     * 由解析结果构造读模型。
     *
     * @param resolved      带来源的生效值（必须来自 {@code ConfigResolver}）
     * @param platformValue 平台默认记录，可为 {@code null}
     * @return 系统参数读模型
     */
    public static SystemConfigView of(
            ResolvedConfig<SystemConfig> resolved, SystemConfig platformValue) {
        SystemConfig effective = resolved.value();
        return new SystemConfigView(
                effective.key().value(),
                display(effective),
                effective.valueType().name(),
                effective.description(),
                effective.sensitive(),
                effective.editable(),
                resolved.origin(),
                resolved.sourceTenantId(),
                platformValue == null ? null : display(platformValue));
    }

    /** 是否为租户覆盖值（管理界面据此决定是否展示「恢复默认」按钮）。 */
    public boolean isTenantOverride() {
        return origin == ConfigOrigin.TENANT;
    }

    private static String display(SystemConfig config) {
        return config.sensitive() ? MASKED_VALUE : config.value();
    }
}

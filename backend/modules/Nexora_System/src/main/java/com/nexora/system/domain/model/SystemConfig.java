package com.nexora.system.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.system.domain.SystemErrorCode;
import java.util.Objects;

/**
 * 系统参数。
 *
 * <p>两级配置：{@code tenantId = 0} 为平台默认，租户可覆盖。
 *
 * @param tenantId    租户标识
 * @param key         配置键
 * @param value       值（统一字符串存储，按 {@code valueType} 解析）
 * @param valueType   值类型
 * @param description 说明
 * @param sensitive   是否敏感（敏感值禁止明文存储）
 * @param editable    是否允许在管理界面修改
 */
public record SystemConfig(
        long tenantId,
        ConfigKey key,
        String value,
        ConfigValueType valueType,
        String description,
        boolean sensitive,
        boolean editable) {

    /** 平台保留租户标识，用于承载平台默认值。 */
    public static final long PLATFORM_TENANT_ID = 0L;

    /** 敏感配置的引用前缀，与数据库 CHECK 约束保持一致。 */
    public static final String VAULT_PREFIX = "vault://";

    public SystemConfig {
        Objects.requireNonNull(key, "配置键不能为空");
        Objects.requireNonNull(valueType, "配置值类型不能为空");
        // 写入时校验值能否被声明类型解析：读时校验意味着错误在运行期才暴露，
        // 而那时改配置的人已经走了
        valueType.assertParsable(value);
        assertSensitiveNotPlaintext(sensitive, value);
    }

    /**
     * 构造配置。
     *
     * @param tenantId    租户标识
     * @param key         配置键
     * @param value       值
     * @param valueType   值类型
     * @param description 说明
     * @param sensitive   是否敏感
     * @param editable    是否可在界面修改
     * @return 配置
     */
    public static SystemConfig of(
            long tenantId,
            ConfigKey key,
            String value,
            ConfigValueType valueType,
            String description,
            boolean sensitive,
            boolean editable) {
        return new SystemConfig(tenantId, key, value, valueType, description, sensitive, editable);
    }

    /**
     * 敏感值必须走密钥管理，只存引用。
     *
     * <p>数据库侧有等价的 CHECK 约束兜底；这里再拦一道是为了给出**可读的错误信息**，
     * 而不是让管理员看到一条约束违例。
     *
     * @param sensitive 是否敏感
     * @param value     值
     */
    private static void assertSensitiveNotPlaintext(boolean sensitive, String value) {
        if (!sensitive || value == null || value.isBlank()) {
            return;
        }
        if (!value.startsWith(VAULT_PREFIX)) {
            throw new NexoraException(
                    SystemErrorCode.CONFIG_SENSITIVE_NOT_ALLOWED,
                    "敏感配置只接受密钥管理引用（以 " + VAULT_PREFIX + " 开头），不接受明文");
        }
    }

    /** 是否为平台默认值。 */
    public boolean isPlatformLevel() {
        return tenantId == PLATFORM_TENANT_ID;
    }

    /**
     * 断言允许在管理界面修改。
     *
     * @throws NexoraException 不允许修改时
     */
    public void assertEditable() {
        if (!editable) {
            throw new NexoraException(
                    SystemErrorCode.CONFIG_NOT_EDITABLE,
                    "配置 " + key.value() + " 只允许通过配置文件或环境变量注入");
        }
    }
}

package com.nexora.system.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.system.domain.SystemErrorCode;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 配置键值对象。
 *
 * <p>点分命名空间（如 {@code storage.upload.max-size}）：让管理界面能按前缀分组展示，
 * 也让配置的归属一眼可辨。**用前缀而不是独立的命名空间表**——前缀是零成本的，
 * 而多一张表就多一处要维护的一致性。
 *
 * @param value 配置键
 */
public record ConfigKey(String value) {

    private static final Pattern PATTERN = Pattern.compile("^[a-z][a-z0-9.-]{2,127}$");

    public ConfigKey {
        Objects.requireNonNull(value, "配置键不能为空");
        String normalized = value.trim();
        if (!PATTERN.matcher(normalized).matches()) {
            throw new NexoraException(
                    SystemErrorCode.CONFIG_KEY_INVALID,
                    "配置键必须小写字母开头、由小写字母数字与 . - 组成，长度 3–128，实际：" + normalized);
        }
        value = normalized;
    }

    /**
     * 构造配置键。
     *
     * @param value 配置键
     * @return 配置键值对象
     */
    public static ConfigKey of(String value) {
        return new ConfigKey(value);
    }

    /** 取命名空间前缀（最后一个点之前的部分），无点时返回空串。 */
    public String namespace() {
        int lastDot = value.lastIndexOf('.');
        return lastDot < 0 ? "" : value.substring(0, lastDot);
    }

    @Override
    public String toString() {
        return value;
    }
}

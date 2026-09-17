package com.nexora.system.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.system.domain.SystemErrorCode;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 自定义字段编码值对象（小写蛇形，如 {@code budget_amount}）。
 *
 * @param value 编码
 */
public record CustomFieldCode(String value) {

    private static final Pattern PATTERN = Pattern.compile("^[a-z][a-z0-9_]{1,63}$");

    public CustomFieldCode {
        Objects.requireNonNull(value, "字段编码不能为空");
        String normalized = value.trim();
        if (!PATTERN.matcher(normalized).matches()) {
            throw new NexoraException(
                    SystemErrorCode.CUSTOM_FIELD_CODE_DUPLICATED,
                    "字段编码必须小写字母开头、由小写字母数字与下划线组成，实际：" + normalized);
        }
        value = normalized;
    }

    /**
     * 构造字段编码。
     *
     * @param value 编码
     * @return 编码值对象
     */
    public static CustomFieldCode of(String value) {
        return new CustomFieldCode(value);
    }

    @Override
    public String toString() {
        return value;
    }
}

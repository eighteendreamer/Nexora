package com.nexora.system.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.system.domain.SystemErrorCode;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 功能开关编码值对象。
 *
 * @param value 编码
 */
public record FlagCode(String value) {

    private static final Pattern PATTERN = Pattern.compile("^[a-z][a-z0-9._-]{2,63}$");

    public FlagCode {
        Objects.requireNonNull(value, "开关编码不能为空");
        String normalized = value.trim();
        if (!PATTERN.matcher(normalized).matches()) {
            throw new NexoraException(
                    SystemErrorCode.FLAG_CODE_INVALID,
                    "开关编码必须小写字母开头、由小写字母数字与 . _ - 组成，长度 3–64，实际：" + normalized);
        }
        value = normalized;
    }

    /**
     * 构造开关编码。
     *
     * @param value 编码
     * @return 编码值对象
     */
    public static FlagCode of(String value) {
        return new FlagCode(value);
    }

    @Override
    public String toString() {
        return value;
    }
}

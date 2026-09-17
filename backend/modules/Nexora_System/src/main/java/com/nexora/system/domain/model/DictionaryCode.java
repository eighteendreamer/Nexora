package com.nexora.system.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.system.domain.SystemErrorCode;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 字典编码值对象（大写蛇形，如 {@code PROJECT_STATUS}）。
 *
 * @param value 编码
 */
public record DictionaryCode(String value) {

    private static final Pattern PATTERN = Pattern.compile("^[A-Z][A-Z0-9_]{1,63}$");

    public DictionaryCode {
        Objects.requireNonNull(value, "字典编码不能为空");
        String normalized = value.trim();
        if (!PATTERN.matcher(normalized).matches()) {
            throw new NexoraException(
                    SystemErrorCode.DICTIONARY_CODE_DUPLICATED,
                    "字典编码必须大写字母开头、由大写字母数字与下划线组成，实际：" + normalized);
        }
        value = normalized;
    }

    /**
     * 构造字典编码。
     *
     * @param value 编码
     * @return 编码值对象
     */
    public static DictionaryCode of(String value) {
        return new DictionaryCode(value);
    }

    @Override
    public String toString() {
        return value;
    }
}

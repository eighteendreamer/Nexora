package com.nexora.ai.domain.model;

import com.nexora.ai.domain.AiErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.regex.Pattern;

/**
 * Provider 编码（{@code 02} §二）。
 *
 * <p>⚠️ 正则与库层 {@code ck_ai_provider_code} **同源**（`03` §二 闸门 ①）。
 * 领域层可以更严，但**不能更松** —— 否则库里会出现领域层认为非法的值。
 *
 * @param value 编码
 */
public record ProviderCode(String value) {

    /** 与库层 CHECK 同源的正则。 */
    private static final Pattern PATTERN = Pattern.compile("^[a-z][a-z0-9-]{1,31}$");

    /**
     * 构造（校验）。
     *
     * @param value 编码
     */
    public ProviderCode {
        if (value == null || !PATTERN.matcher(value).matches()) {
            throw new NexoraException(
                    AiErrorCode.AI_PROVIDER_NOT_FOUND,
                    "模型编码必须以小写字母开头、只含小写字母数字与连字符、2–32 字符，实际：" + value);
        }
    }

    /**
     * 构造。
     *
     * @param value 编码
     * @return 值对象
     */
    public static ProviderCode of(String value) {
        return new ProviderCode(value == null ? null : value.trim());
    }
}

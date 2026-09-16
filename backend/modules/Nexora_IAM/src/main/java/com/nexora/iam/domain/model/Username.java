package com.nexora.iam.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.domain.IamErrorCode;
import java.util.regex.Pattern;

/**
 * 登录名值对象。
 *
 * <p>对应 {@code 02-domain-model.md} §8：{@code ^[a-zA-Z][a-zA-Z0-9_.-]{3,31}$}，
 * 租户内唯一。构造即校验，非法值无法被构造出来。
 *
 * <p>登录名创建后不可修改：它是审计与排障的稳定标识
 * （{@code 04-api-contract.md} §3）。
 *
 * @param value 登录名
 */
public record Username(String value) {

    /** 登录名格式：字母开头，允许字母、数字、下划线、点与连字符，总长 4–32。 */
    private static final Pattern PATTERN = Pattern.compile("^[a-zA-Z][a-zA-Z0-9_.-]{3,31}$");

    public Username {
        if (value == null || value.isBlank()) {
            throw new NexoraException(IamErrorCode.IAM_USERNAME_INVALID, "登录名不能为空");
        }
        String normalized = value.trim();
        if (!PATTERN.matcher(normalized).matches()) {
            throw new NexoraException(
                    IamErrorCode.IAM_USERNAME_INVALID,
                    "登录名需匹配 ^[a-zA-Z][a-zA-Z0-9_.-]{3,31}$，实际输入：" + normalized);
        }
        value = normalized;
    }

    /**
     * 构造登录名。
     *
     * @param value 登录名
     * @return 登录名值对象
     */
    public static Username of(String value) {
        return new Username(value);
    }

    @Override
    public String toString() {
        return value;
    }
}

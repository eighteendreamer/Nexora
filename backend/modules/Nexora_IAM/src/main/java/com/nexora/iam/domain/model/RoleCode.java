package com.nexora.iam.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.domain.IamErrorCode;
import java.util.regex.Pattern;

/**
 * 角色编码值对象。
 *
 * <p>对应 {@code 02-domain-model.md} §8：{@code ^[A-Z][A-Z0-9_]{1,31}$}。
 * 用大写下划线而非小写连字符，是为了与内置角色（{@code TENANT_OWNER}、
 * {@code ORG_ADMIN}）保持同一视觉口径——角色编码常出现在权限配置界面与审计里，
 * 与权限点编码（小写冒号分隔）刻意区分开。
 *
 * @param value 角色编码
 */
public record RoleCode(String value) {

    private static final Pattern PATTERN = Pattern.compile("^[A-Z][A-Z0-9_]{1,31}$");

    public RoleCode {
        if (value == null || value.isBlank()) {
            throw new NexoraException(IamErrorCode.IAM_ROLE_CODE_INVALID, "角色编码不能为空");
        }
        String normalized = value.trim();
        if (!PATTERN.matcher(normalized).matches()) {
            throw new NexoraException(
                    IamErrorCode.IAM_ROLE_CODE_INVALID,
                    "角色编码需匹配 ^[A-Z][A-Z0-9_]{1,31}$，实际输入：" + normalized);
        }
        value = normalized;
    }

    /**
     * 构造角色编码。
     *
     * @param value 角色编码
     * @return 角色编码值对象
     */
    public static RoleCode of(String value) {
        return new RoleCode(value);
    }

    @Override
    public String toString() {
        return value;
    }
}

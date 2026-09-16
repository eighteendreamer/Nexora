package com.nexora.iam.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.domain.IamErrorCode;
import java.util.regex.Pattern;

/**
 * 菜单编码值对象。
 *
 * <p>对应 {@code 02-domain-model.md} §8：{@code ^[a-z][a-z0-9-]*(:[a-z][a-z0-9-]*)*$}。
 * 与权限点编码相比，菜单编码不限制层次深度（菜单树可任意深），
 * 但仍要求全局唯一。
 *
 * @param value 菜单编码
 */
public record MenuCode(String value) {

    private static final int MAX_LENGTH = 96;

    private static final Pattern PATTERN =
            Pattern.compile("^[a-z][a-z0-9-]*(:[a-z][a-z0-9-]*)*$");

    public MenuCode {
        if (value == null || value.isBlank()) {
            throw new NexoraException(IamErrorCode.IAM_MENU_CODE_INVALID, "菜单编码不能为空");
        }
        String normalized = value.trim();
        if (normalized.length() > MAX_LENGTH) {
            throw new NexoraException(
                    IamErrorCode.IAM_MENU_CODE_INVALID,
                    "菜单编码长度不能超过 " + MAX_LENGTH + " 个字符，实际长度：" + normalized.length());
        }
        if (!PATTERN.matcher(normalized).matches()) {
            throw new NexoraException(
                    IamErrorCode.IAM_MENU_CODE_INVALID,
                    "菜单编码需匹配 ^[a-z][a-z0-9-]*(:[a-z][a-z0-9-]*)*$，实际输入：" + normalized);
        }
        value = normalized;
    }

    /**
     * 构造菜单编码。
     *
     * @param value 菜单编码
     * @return 菜单编码值对象
     */
    public static MenuCode of(String value) {
        return new MenuCode(value);
    }

    @Override
    public String toString() {
        return value;
    }
}

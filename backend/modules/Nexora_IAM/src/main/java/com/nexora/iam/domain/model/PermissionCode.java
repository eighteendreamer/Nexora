package com.nexora.iam.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.domain.IamErrorCode;
import java.util.regex.Pattern;

/**
 * 权限点编码值对象。
 *
 * <p>对应 {@code 02-domain-model.md} §8 与 §4.2 的受控三级扩展：
 * <pre>
 * 资源:动作               project:view / server:restart
 * 资源:子资源:动作         organization:department:manage
 * </pre>
 *
 * <p>刻意<strong>不支持</strong>通配符（决策 D15）：通配符会让「这个权限点是否被授予」
 * 变得不可静态枚举，而审计与授权上限判定都依赖显式集合。
 *
 * @param value 权限点编码
 */
public record PermissionCode(String value) {

    private static final int MAX_LENGTH = 96;

    /** 小写字母开头，用连字符分词，用冒号分层，层次为 2–3 段。 */
    private static final Pattern PATTERN =
            Pattern.compile("^[a-z][a-z0-9-]*(:[a-z][a-z0-9-]*){1,2}$");

    public PermissionCode {
        if (value == null || value.isBlank()) {
            throw new NexoraException(IamErrorCode.IAM_PERMISSION_CODE_INVALID, "权限点编码不能为空");
        }
        String normalized = value.trim();
        if (normalized.length() > MAX_LENGTH) {
            throw new NexoraException(
                    IamErrorCode.IAM_PERMISSION_CODE_INVALID,
                    "权限点编码长度不能超过 " + MAX_LENGTH + " 个字符，实际长度：" + normalized.length());
        }
        if (!PATTERN.matcher(normalized).matches()) {
            throw new NexoraException(
                    IamErrorCode.IAM_PERMISSION_CODE_INVALID,
                    "权限点编码需匹配 ^[a-z][a-z0-9-]*(:[a-z][a-z0-9-]*){1,2}$，实际输入："
                            + normalized);
        }
        value = normalized;
    }

    /**
     * 构造权限点编码。
     *
     * @param value 权限点编码
     * @return 权限点编码值对象
     */
    public static PermissionCode of(String value) {
        return new PermissionCode(value);
    }

    /**
     * 解析资源段（首段）。
     *
     * @return 资源名，如 {@code organization}
     */
    public String resource() {
        return value.substring(0, value.indexOf(':'));
    }

    @Override
    public String toString() {
        return value;
    }
}

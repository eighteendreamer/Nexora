package com.nexora.iam.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.domain.IamErrorCode;
import java.util.regex.Pattern;

/**
 * 菜单编码值对象。
 *
 * <p>对应 {@code 02-domain-model.md} §8：{@code ^[a-z][a-z0-9-]*(:[a-z][a-z0-9-]*)*$}。
 * 与权限点编码相比，菜单编码不限制层次深度（菜单树可任意深），但仍要求全局唯一。
 *
 * <p><strong>本模块只保留这个编码值对象，不再持有菜单结构</strong>（决策 D1）：
 * 菜单目录的权威来源是 M04 的 {@code core.sys_menu}，IAM 的
 * {@code iam_role_menu} 按编码引用它。因此这里校验的只是「编码格式」，
 * 「编码是否存在」由写入用例经 {@code MenuCatalogFacade} 判断——
 * 本模块没有能力也没有必要自己维护一份菜单清单。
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

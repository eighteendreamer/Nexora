package com.nexora.system.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.system.domain.SystemErrorCode;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 菜单编码值对象。
 *
 * <p>这是**跨模块引用的稳定标识**：M03 的角色-菜单关联按它建立。
 * 因此菜单结构变化（重建、换 id）不会打断已有角色配置——
 * 这也是把菜单从 M03 迁到 M04 的主要收益。
 *
 * @param value 编码
 */
public record MenuCode(String value) {

    private static final Pattern PATTERN =
            Pattern.compile("^[a-z][a-z0-9-]*(:[a-z][a-z0-9-]*)*$");

    public MenuCode {
        Objects.requireNonNull(value, "菜单编码不能为空");
        String normalized = value.trim();
        if (!PATTERN.matcher(normalized).matches()) {
            throw new NexoraException(
                    SystemErrorCode.MENU_CODE_INVALID,
                    "菜单编码必须是小写字母开头、以冒号分段，实际：" + normalized);
        }
        value = normalized;
    }

    /**
     * 构造菜单编码。
     *
     * @param value 编码
     * @return 编码值对象
     */
    public static MenuCode of(String value) {
        return new MenuCode(value);
    }

    @Override
    public String toString() {
        return value;
    }
}

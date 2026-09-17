package com.nexora.system.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.system.domain.SystemErrorCode;
import java.util.Objects;

/**
 * 主题。
 *
 * <p>两级配置：{@code tenantId = 0} 为平台默认主题，租户可覆盖成自己的品牌主题
 * （{@code 01-module-design.md} §「两级配置」）。
 *
 * <p>{@code isDefault} 表示该租户下的默认主题，用于前端初次进入时选中哪一套；
 * 它<strong>不是</strong>「平台默认」的意思——平台默认由 {@code tenantId = 0} 表达。
 *
 * @param tenantId   租户标识，{@code 0} 表示平台默认
 * @param code       主题编码
 * @param name       展示名称
 * @param variables  主题变量（白名单约束见 {@link ThemeVariables}）
 * @param isDefault  是否为该租户的默认主题
 */
public record Theme(
        long tenantId, ThemeCode code, String name, ThemeVariables variables, boolean isDefault) {

    /** 平台保留租户标识，用于承载平台默认主题。 */
    public static final long PLATFORM_TENANT_ID = 0L;

    public Theme {
        Objects.requireNonNull(code, "主题编码不能为空");
        Objects.requireNonNull(variables, "主题变量不能为空");
        if (name == null || name.isBlank()) {
            throw new NexoraException(SystemErrorCode.CONFIG_VALUE_INVALID, "主题名称不能为空");
        }
        name = name.trim();
    }

    /**
     * 构造主题。
     *
     * @param tenantId  租户标识
     * @param code      主题编码
     * @param name      名称
     * @param variables 主题变量
     * @param isDefault 是否默认主题
     * @return 主题
     */
    public static Theme of(
            long tenantId, ThemeCode code, String name, ThemeVariables variables, boolean isDefault) {
        return new Theme(tenantId, code, name, variables, isDefault);
    }

    /** 是否为平台级主题。 */
    public boolean isPlatformLevel() {
        return tenantId == PLATFORM_TENANT_ID;
    }

    /**
     * 修改名称与变量（编码不可改：它是前端的引用键与数据库主键的一部分）。
     *
     * @param newName      新名称，空白表示沿用
     * @param newVariables 新变量
     * @return 修改后的主题
     */
    public Theme update(String newName, ThemeVariables newVariables) {
        return new Theme(
                tenantId,
                code,
                newName == null || newName.isBlank() ? name : newName,
                newVariables,
                isDefault);
    }

    /**
     * 换到指定租户（用于把平台默认主题作为租户覆盖的落库载体）。
     *
     * @param newTenantId 目标租户标识
     * @return 换租户后的主题
     */
    public Theme withTenant(long newTenantId) {
        return new Theme(newTenantId, code, name, variables, isDefault);
    }
}

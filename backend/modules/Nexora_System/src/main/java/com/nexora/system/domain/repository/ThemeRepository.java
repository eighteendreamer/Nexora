package com.nexora.system.domain.repository;

import com.nexora.system.domain.model.Theme;
import com.nexora.system.domain.model.ThemeCode;
import java.util.List;
import java.util.Optional;

/**
 * 主题仓储。
 *
 * <p>两级配置，**所有方法都显式带 {@code tenantId}**，且不提供「不带租户查全部」的重载——
 * 与 {@link SystemConfigRepository} 同理：漏掉租户条件不会报错，
 * 只会让某个租户读到另一个租户的主题。
 */
public interface ThemeRepository {

    /**
     * 保存（存在则更新）。
     *
     * @param theme 主题
     * @return 保存后的主题
     */
    Theme save(Theme theme);

    /**
     * 按租户与编码查询。
     *
     * @param tenantId 租户标识，{@code 0} 表示平台默认
     * @param code     主题编码
     * @return 主题，不存在时为空
     */
    Optional<Theme> find(long tenantId, ThemeCode code);

    /**
     * 查某租户的全部主题（按编码排序）。
     *
     * @param tenantId 租户标识
     * @return 主题列表
     */
    List<Theme> findAll(long tenantId);
}

package com.nexora.system.adapter.input.web.dto;

import com.nexora.system.domain.model.Theme;
import java.util.Map;

/**
 * 主题响应。
 *
 * <p>对应 {@code 04-api-contract.md} §9。
 *
 * <p>{@code variables} 以 JSON 对象返回而不是字符串：前端直接把它当样式变量用，
 * 吐一个字符串会让它必须多做一次 {@code JSON.parse}，两边形状不一致也最容易
 * 在联调时被当成接口 bug。
 *
 * <p><strong>响应里只有白名单内的键</strong>：领域模型 {@code ThemeVariables}
 * 在读取侧同样做白名单校验，手工改库塞进去的越界键不会被放行到前端——
 * 前端会把它当内联样式用，越界即等于任意 CSS 注入。
 *
 * @param themeCode 主题编码
 * @param name      展示名称
 * @param variables 主题变量（仅白名单键）
 * @param isDefault 是否为该租户的默认主题
 */
public record ThemeResponse(
        String themeCode, String name, Map<String, String> variables, boolean isDefault) {

    /**
     * 由领域主题转换。
     *
     * @param theme 主题
     * @return 主题响应
     */
    public static ThemeResponse from(Theme theme) {
        return new ThemeResponse(
                theme.code().value(), theme.name(), theme.variables().values(), theme.isDefault());
    }
}

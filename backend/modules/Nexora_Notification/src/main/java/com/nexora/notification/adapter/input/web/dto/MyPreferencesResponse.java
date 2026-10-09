package com.nexora.notification.adapter.input.web.dto;

import com.nexora.notification.domain.model.NotificationPreference;
import java.util.List;

/**
 * 自己的偏好视图（{@code 04-api-contract} §3.5 端点 15）。
 *
 * <h2>⚠️ {@code defaultEnabled} 必须回显</h2>
 * <p>「不在列表里的组合 = 默认开启」这条规则<strong>必须写进响应</strong>——
 * 否则界面只能猜，而猜错的表现是「用户以为关掉了某个渠道、其实没有」。
 * （{@code 04} §3.5 原文：「{@code GET} 会回显『默认值来自哪里』」。）
 *
 * @param items          显式设置的偏好行
 * @param defaultEnabled ⚠️ 未出现在 {@code items} 里的组合的默认值（恒为 {@code true}）
 */
public record MyPreferencesResponse(List<Item> items, boolean defaultEnabled) {

    /**
     * 一条显式偏好。
     *
     * @param channel 渠道
     * @param category 分类
     * @param enabled 是否接收
     */
    public record Item(String channel, String category, boolean enabled) {

        /**
         * 由聚合构造。
         *
         * @param preference 偏好
         * @return 视图
         */
        public static Item from(NotificationPreference preference) {
            return new Item(
                    preference.channel().name(), preference.category().value(), preference.enabled());
        }
    }

    /**
     * 由偏好行构造。
     *
     * @param preferences 偏好行
     * @return 视图
     */
    public static MyPreferencesResponse from(List<NotificationPreference> preferences) {
        return new MyPreferencesResponse(
                preferences.stream().map(Item::from).toList(),
                // ⚠️ 恒为 true —— 与 ChannelPreferencePolicy 的核心规则同源
                true);
    }
}

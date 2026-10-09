package com.nexora.notification.application.command;

import java.util.List;

/**
 * 整体替换偏好的命令（{@code 04-api-contract} 端点 16）。
 *
 * <p>⚠️ 语义是「这份清单<strong>就是</strong>全部」—— <strong>不在列表里的组合 = 默认开启</strong>
 * （不是「关闭」）。反过来会让「新加一个渠道」使<strong>所有老用户默认收不到</strong>通知。
 *
 * @param items 完整清单（可为空 = 全部恢复默认）
 */
public record ReplacePreferencesCommand(List<Item> items) {

    /**
     * 一条偏好。
     *
     * @param channel  渠道名
     * @param category 分类
     * @param enabled  是否接收
     */
    public record Item(String channel, String category, Boolean enabled) {
    }
}

package com.nexora.notification.domain.service;

import com.nexora.notification.domain.model.NotificationChannel;
import com.nexora.notification.domain.model.NotificationPreference;
import com.nexora.notification.domain.model.PreferenceCategory;
import java.util.List;
import java.util.Objects;

/**
 * 渠道偏好判定（{@code 02-domain-model.md} §五 第 2 条）。
 *
 * <p>回答：「给定<strong>渠道 + 分类 + 这个人的偏好</strong>，该不该发？」
 *
 * <h2>⚠️ 为什么是领域服务而不是某个聚合的方法</h2>
 * <p>它要<strong>组合多行</strong>偏好 —— 单个 {@link NotificationPreference} 判不了
 * 「这个人对 EMAIL 渠道在 task 分类下的意愿」。
 *
 * <h2>⚠️⚠️ 核心规则：<u>没有行 = 默认开启</u></h2>
 * <p>⚠️ 反过来（没行 = 关闭）会让「<strong>新加一个渠道</strong>」使
 * <strong>所有老用户默认收不到</strong>通知 —— 而那时界面上看起来「什么都没改」。
 * 因此 {@code 04} §3.5 要求 {@code GET} 回显「默认值来自哪里」。
 *
 * <h2>⚠️ 它不做 I/O</h2>
 * <p>只吃<strong>已经加载好的</strong>偏好行，返回结果。
 * <strong>加载是 application 层的事</strong>（{@code MEMORY.md} 1.13：
 * 组合外部判定属 {@code application} 层）。
 *
 * <h2>⚠️ 它与 workflow 的关系：不冲突，是两次过滤</h2>
 * <p>{@code workflow} 说「<strong>应该发什么</strong>」（渠道清单），
 * 本类说「<strong>这个人愿不愿意收</strong>」——
 * 前者是租户级配置，后者是用户级意愿（{@code 04} §3.2）。
 */
public final class ChannelPreferencePolicy {

    /** 工具类，不实例化。 */
    private ChannelPreferencePolicy() {
        throw new AssertionError("工具类不可实例化");
    }

    /**
     * 从候选渠道里筛出「这个人愿意收」的那些。
     *
     * <p>⚠️ 返回的列表<strong>保持入参顺序</strong> —— 让「投递行的创建顺序」
     * 与「工作流里配的顺序」一致（便于排查，也让测试可预测）。
     *
     * <p>⚠️ 调用方用 {@code candidates.size() - result.size()} 得到
     * {@code suppressedCount}（{@code 02} §3.4 的那个字段）。
     *
     * @param preferences 该用户的<strong>全部</strong>偏好行（可为空 = 全用默认）
     * @param candidates  候选渠道（<strong>非空</strong>，通常来自工作流）
     * @param category    分类（通常是模板码的第一段）
     * @return 允许投递的渠道（<strong>保持入参顺序</strong>）
     * @throws NullPointerException 候选渠道或分类为 {@code null}
     */
    public static List<NotificationChannel> allowedChannels(
            List<NotificationPreference> preferences,
            List<NotificationChannel> candidates,
            PreferenceCategory category) {
        Objects.requireNonNull(preferences, "偏好行清单不可为 null（没有偏好时传空清单）");
        Objects.requireNonNull(candidates, "候选渠道不可为 null");
        Objects.requireNonNull(category, "分类不可为 null");

        return candidates.stream()
                .filter(channel -> allows(preferences, channel, category))
                .toList();
    }

    /**
     * 判断单个渠道是否被允许。
     *
     * <p>⚠️ 本方法是<strong>私有</strong>的：对外只暴露 {@link #allowedChannels} ——
     * 因为调用方永远要处理<strong>一整批</strong>渠道（工作流给的是一个清单），
     * 而「逐个问」会诱导调用方自己写循环与计数（那就是
     * {@code suppressedCount} 的第二份实现）。
     *
     * @param preferences 偏好行
     * @param channel     渠道
     * @param category    分类
     * @return 允许返回 {@code true}
     */
    private static boolean allows(
            List<NotificationPreference> preferences,
            NotificationChannel channel,
            PreferenceCategory category) {
        List<NotificationPreference> matched =
                preferences.stream().filter(preference -> preference.matches(channel, category)).toList();

        // ⚠️ 没有匹配的行 → **默认开启**（不是关闭）。
        //    反过来会让「新加一个渠道」使所有老用户默认收不到通知。
        if (matched.isEmpty()) {
            return true;
        }

        // ⚠️ 同一组合理论上只有一行（uk_notification_preference 保证）。
        //    若因历史数据出现多行，**任一行允许即允许** —— 与「没有行 = 允许」同向：
        //    **默认是「发」，关掉需要明确的表达**。
        return matched.stream().anyMatch(NotificationPreference::enabled);
    }
}

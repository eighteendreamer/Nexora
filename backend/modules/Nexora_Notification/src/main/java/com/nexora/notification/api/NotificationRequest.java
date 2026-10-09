package com.nexora.notification.api;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 发一条通知的请求（{@code 01-module-design} §一 的 {@code NotificationRequest}）。
 *
 * <h2>⚠️ 只给「模板码 + 变量」，<u>不给</u>渲染后的正文</h2>
 * <p>渲染是服务端的职责（{@code 04} §3.2）—— 让调用方传正文会让
 * 「渲染规则」有<strong>第二份实现</strong>，而两份实现迟早不一致，
 * 症状是「同一个模板在两条路径上渲染出不同的字」。
 *
 * <h2>⚠️ 字段一律用<u>裸类型</u></h2>
 * <p>{@code long} / {@code String} / {@code Map} —— <strong>不用本模块的值对象</strong>
 * （{@code TemplateCode} 之类）。理由与事件载荷相同：值对象会让调用方被迫依赖
 * 本模块的 {@code domain.model}，而那<strong>不是</strong>对外接口
 * （{@code MEMORY.md} 5.6）。
 *
 * @param recipientUserId 收件人<strong>账号</strong> id（⚠️ 不是邮箱/手机号 —— 见下）
 * @param templateCode    模板码（形如 {@code task.assigned}）
 * @param variables       模板变量（键 → 值）
 * @param channels        指定渠道；⚠️ <strong>为空表示「按工作流配置」</strong>
 */
public record NotificationRequest(
        long recipientUserId,
        String templateCode,
        Map<String, String> variables,
        List<String> channels) {

    /**
     * 紧凑构造器：只做「形状」校验，业务规则留给聚合。
     *
     * <p>⚠️ <strong>收件人用账号 id，不是邮箱/手机号</strong>（{@code 02} §2.2）：
     * 邮箱会变，快照会让历史通知指向<strong>已属于别人的旧地址</strong>。
     * 邮箱在<strong>投递那一刻</strong>由本模块从 IAM 取。
     *
     * @param recipientUserId 收件人账号 id
     * @param templateCode    模板码
     * @param variables       模板变量
     * @param channels        指定渠道，可为 {@code null} 或空
     */
    public NotificationRequest {
        if (recipientUserId <= 0) {
            throw new IllegalArgumentException("收件人账号必须为正数，实际：" + recipientUserId);
        }
        if (templateCode == null || templateCode.isBlank()) {
            throw new IllegalArgumentException("模板码不可为空");
        }
        // ⚠️ 防御性拷贝：调用方之后改原 Map/List 不该影响本请求
        variables =
                variables == null ? Map.of() : Map.copyOf(new LinkedHashMap<>(variables));
        channels = channels == null ? List.of() : List.copyOf(channels);
    }

    /**
     * 便捷构造：不指定渠道（按工作流配置）。
     *
     * @param recipientUserId 收件人账号 id
     * @param templateCode    模板码
     * @param variables       模板变量
     * @return 请求
     */
    public static NotificationRequest of(
            long recipientUserId, String templateCode, Map<String, String> variables) {
        return new NotificationRequest(recipientUserId, templateCode, variables, List.of());
    }

    /**
     * 是否指定了渠道。
     *
     * @return 指定了（非空）返回 {@code true}
     */
    public boolean hasExplicitChannels() {
        return !channels.isEmpty();
    }
}

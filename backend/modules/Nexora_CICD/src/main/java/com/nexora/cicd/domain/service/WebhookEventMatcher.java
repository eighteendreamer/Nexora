package com.nexora.cicd.domain.service;

import com.nexora.cicd.domain.model.PipelineTriggers;

/**
 * Webhook 匹配判定（**纯函数**——{@code 09} §3.7 的落点：事件名 + 分支，可直测）。
 *
 * <h2>⚠️ 匹配语义（{@code 04} §3.4 逐字）</h2>
 * <ol>
 *   <li>{@code triggers.webhook.events} 含该事件名（<strong>provider 原样字符串</strong>——
 *       不做白名单，那会随 provider 演进过期）；</li>
 *   <li>{@code triggers.webhook.branches} 为空<strong>或</strong>含该分支；</li>
 *   <li>事件名缺失 / webhook 未配置 → **不匹配**（fail-closed——宁可少触发不可错触发）。</li>
 * </ol>
 *
 * <h2>⚠️ 分支的解析：只认 {@code refs/heads/}</h2>
 * <p>载荷的 {@code ref} 字段形如 {@code refs/heads/main} / {@code refs/tags/v1.0}——
 * 只有 {@code refs/heads/} 前缀解析为分支；其余（含缺失 / 垃圾 body）→ {@code null} =
 * <strong>不匹配分支过滤</strong>（若 pipeline 配了 branches，则拒绝；
 * 若没配 branches（= 全部分支），事件名命中即触发——「缺失 = 不匹配分支过滤」逐字）。
 */
public final class WebhookEventMatcher {

    /** 分支 ref 的前缀。 */
    private static final String HEADS_PREFIX = "refs/heads/";

    private WebhookEventMatcher() {
    }

    /**
     * 判定一次 webhook 事件是否命中某条 webhook 触发配置。
     *
     * @param webhook   pipeline 的 webhook 配置（可空 = 未启用 → 不匹配）
     * @param eventName 事件名（provider 原样字符串；可空 → 不匹配）
     * @param branch    分支（{@link #parseBranch(String)} 的产物；可空 = 未解析出）
     * @return 是否命中
     */
    public static boolean matches(
            PipelineTriggers.WebhookTriggers webhook, String eventName, String branch) {
        if (webhook == null || eventName == null || eventName.isBlank()) {
            return false;
        }
        if (!webhook.events().contains(eventName)) {
            return false;
        }
        if (webhook.branches().isEmpty()) {
            return true;
        }
        return branch != null && webhook.branches().contains(branch);
    }

    /**
     * 从载荷的 {@code ref} 字段解析分支（只认 {@code refs/heads/}）。
     *
     * @param ref 载荷里的 ref 原文（可空 / 垃圾）
     * @return 分支名；非 heads 前缀或缺失 → {@code null}
     */
    public static String parseBranch(String ref) {
        if (ref == null || !ref.startsWith(HEADS_PREFIX)) {
            return null;
        }
        String branch = ref.substring(HEADS_PREFIX.length());
        return branch.isBlank() ? null : branch;
    }
}

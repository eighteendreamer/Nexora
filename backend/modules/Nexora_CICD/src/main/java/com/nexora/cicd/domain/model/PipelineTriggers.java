package com.nexora.cicd.domain.model;

import com.nexora.cicd.domain.CiErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.List;
import java.util.Objects;

/**
 * 触发配置（{@code 02-domain-model.md} §3.1 —— {@code ci_pipeline.triggers} 的 jsonb 读写形状）。
 *
 * <pre>
 * {"manual": true, "webhook": {"events": ["push"], "branches": ["main"]},
 *  "schedule": {"cron": "0 2 * * *"}}
 * </pre>
 *
 * <h2>⚠️ 不变式</h2>
 * <ul>
 *   <li><strong>至少启用一种触发</strong>（{@code 02} §3.3 不变式 4——否则「建了但永远不会跑」：
 *       fail-closed）；</li>
 *   <li>{@code webhook} 存在 → {@code events} <strong>非空</strong>（语义：匹配要求
 *       「events 含该事件名」——空 events = 永远不匹配 = 静默失效的配置，显式拒。
 *       ⚠️ 实现期细化：{@code 02} 只写了「至少一种」，这一条是它对「静默失效」纪律的落实）；</li>
 *   <li>{@code branches} 可空列表 = <strong>全部分支</strong>（{@code 04} §3.4 的匹配语义）；
 *       元素非空白；</li>
 *   <li>{@code schedule} 存在 → {@code cron} 非空（{@link CronExpression} 构造已校验形状）。</li>
 * </ul>
 *
 * <h2>⚠️ 事件名的取值：**provider 原样字符串**（不校验枚举）</h2>
 * <p>{@code 04} §3.4 逐字：「按 provider 原样字符串」——三个 provider 的事件名面不同
 * （Gitea/GitHub 是 {@code push}/{@code tag}/{@code pull_request} 等），平台<strong>不做
 * 白名单</strong>（那会随 provider 演进过期，且 webhook 载荷本来就是「我们读什么」的非严格契约）。
 * 形状约束只有：非空、≤ 64、无空白。
 *
 * @param manual   是否允许手动触发（界面 / API）
 * @param webhook  Webhook 触发配置（可空 = 未启用）
 * @param schedule 定时触发配置（可空 = 未启用）
 */
public record PipelineTriggers(boolean manual, WebhookTriggers webhook, ScheduleTriggers schedule) {

    public PipelineTriggers {
        if (!manual && webhook == null && schedule == null) {
            throw new NexoraException(
                    CiErrorCode.CI_DEFINITION_INVALID, "触发配置至少要启用一种（手动 / Webhook / 定时）");
        }
    }

    /**
     * Webhook 触发（{@code 04} §3.4 的匹配语义）。
     *
     * @param events   事件名列表（**非空**；provider 原样字符串）
     * @param branches 分支过滤（**可空列表 = 全部分支**）
     */
    public record WebhookTriggers(List<String> events, List<String> branches) {

        /** 单个事件名 / 分支名的长度上限（形状约束）。 */
        private static final int MAX_ITEM_LENGTH = 64;

        public WebhookTriggers {
            Objects.requireNonNull(events, "webhook.events 需要显式给出（空数组会被拒——见类注释）");
            if (events.isEmpty()) {
                throw new NexoraException(
                        CiErrorCode.CI_DEFINITION_INVALID,
                        "webhook 触发没有配置任何事件——它永远不会命中（要么给出事件，要么关掉 webhook）");
            }
            events = List.copyOf(requireItems(events, "事件名"));
            branches = branches == null ? List.of() : List.copyOf(requireItems(branches, "分支"));
        }

        private static List<String> requireItems(List<String> items, String field) {
            for (String item : items) {
                if (item == null || item.isBlank() || item.length() > MAX_ITEM_LENGTH) {
                    throw new NexoraException(
                            CiErrorCode.CI_DEFINITION_INVALID,
                            field + "必须是 1–" + MAX_ITEM_LENGTH + " 字符的非空文本");
                }
                for (int index = 0; index < item.length(); index++) {
                    if (Character.isWhitespace(item.charAt(index))) {
                        throw new NexoraException(
                                CiErrorCode.CI_DEFINITION_INVALID, field + "不得包含空白字符：" + item);
                    }
                }
            }
            return items;
        }
    }

    /**
     * 定时触发。
     *
     * @param cron 5 段式表达式（{@link CronExpression}——形状在构造器校验，全量语法在应用层）
     */
    public record ScheduleTriggers(CronExpression cron) {

        public ScheduleTriggers {
            Objects.requireNonNull(cron, "schedule.cron 不能为空");
        }
    }
}

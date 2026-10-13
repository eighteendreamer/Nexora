package com.nexora.cicd.application.command;

import java.util.List;

/**
 * 触发配置的**请求形状**（{@code 04} §3.1 的 JSON——服务层经它构造
 * {@code PipelineTriggers} 并跑 cron 全量校验）。
 *
 * <pre>
 * {"manual": true, "webhook": {"events": ["push"], "branches": ["main"]},
 *  "schedule": {"cron": "0 2 * * *"}}
 * </pre>
 *
 * <p>⚠️ 与 domain 的 {@code PipelineTriggers} **刻意分开**：本记录是「请求说什么」，
 * 领域对象是「校验后的合法形态」——cron 的**全量语法**校验在应用层
 * （{@code CronGrammar}），请求层不做。
 *
 * @param manual   是否允许手动触发
 * @param webhook  Webhook 配置（可空）
 * @param schedule 定时配置（可空）
 */
public record TriggersSpec(boolean manual, WebhookSpec webhook, ScheduleSpec schedule) {

    /**
     * Webhook 配置（{@code 04} §3.4 的匹配语义）。
     *
     * @param events   事件名列表（provider 原样字符串）
     * @param branches 分支过滤（空 = 全部分支）
     */
    public record WebhookSpec(List<String> events, List<String> branches) {
    }

    /**
     * 定时配置。
     *
     * @param cron 5 段式表达式
     */
    public record ScheduleSpec(String cron) {
    }
}

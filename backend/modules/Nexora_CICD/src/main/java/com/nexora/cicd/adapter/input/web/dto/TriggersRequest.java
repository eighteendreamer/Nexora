package com.nexora.cicd.adapter.input.web.dto;

import com.nexora.cicd.application.command.TriggersSpec;
import java.util.List;

/**
 * 触发配置的请求形状（{@code 04} §3.1 的 JSON）。
 *
 * <pre>
 * {"manual": true, "webhook": {"events": ["push"], "branches": ["main"]},
 *  "schedule": {"cron": "0 2 * * *"}}
 * </pre>
 *
 * <p>⚠️ 请求层**不做** cron 语法校验（全量语法在应用层——单一可信实现；
 * 形状校验在值对象层）。
 *
 * @param manual   是否允许手动触发
 * @param webhook  Webhook 配置（可空）
 * @param schedule 定时配置（可空）
 */
public record TriggersRequest(boolean manual, WebhookRequest webhook, ScheduleRequest schedule) {

    /**
     * Webhook 配置。
     *
     * @param events   事件名（provider 原样字符串）
     * @param branches 分支过滤（空 = 全部分支）
     */
    public record WebhookRequest(List<String> events, List<String> branches) {
    }

    /**
     * 定时配置。
     *
     * @param cron 5 段式表达式
     */
    public record ScheduleRequest(String cron) {
    }

    /**
     * 转命令形状。
     *
     * @return 命令形状
     */
    public TriggersSpec toSpec() {
        return new TriggersSpec(
                manual,
                webhook == null ? null : new TriggersSpec.WebhookSpec(webhook.events(), webhook.branches()),
                schedule == null ? null : new TriggersSpec.ScheduleSpec(schedule.cron()));
    }
}

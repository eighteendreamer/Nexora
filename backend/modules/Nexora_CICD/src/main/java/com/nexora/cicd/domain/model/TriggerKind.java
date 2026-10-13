package com.nexora.cicd.domain.model;

/**
 * 触发来源（{@code 02-domain-model.md} §4.1 —— **运行记录的四值**）。
 *
 * <p>⚠️ 与 {@code 01} §一 的包布局注释逐字一致：{@code TriggerKind} 在运行记录里是**四值**
 * （比「触发配置」多一个 {@code RETRY}——重试不是配置，是动作）。
 * 库层同源：{@code ck_ci_run_trigger}。
 */
public enum TriggerKind {

    /** 界面 / API 手动触发（权限点 + 428——操作者是**人**）。 */
    MANUAL,

    /** 外部事件触发（**无会话**——token 鉴权；{@code triggeredBy = "webhook:<repoId>"}）。 */
    WEBHOOK,

    /** 平台定时触发（{@code triggeredBy = "scheduler"}；停机错过的档期**不补跑**）。 */
    SCHEDULE,

    /** 重试产生的新 run（{@code retryOfRunId} 指向原 run；**从头跑**——D7）。 */
    RETRY
}

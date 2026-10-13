package com.nexora.cicd.adapter.output.alert;

import com.nexora.notification.api.EventSendResult;
import com.nexora.notification.api.NotificationFacade;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * 构建失败通知适配器（{@code 06} §二 —— **直接调 {@code sendByEvent}，不是事件订阅**）。
 *
 * <h2>⚠️ 与 M13 的 {@code NotificationAlertNotifier} 逐字同款</h2>
 * <p>工作流驱动收件人 / 模板 / 渠道——**开通通知 = 在通知页配一个工作流（数据而非代码）**，
 * 零 M20 代码改动。
 *
 * <h2>⚠️ 三态处置（{@code 06} §二 逐字）</h2>
 * <ul>
 *   <li>{@code NO_WORKFLOW}（租户没开这个通知）→ **正常，不 WARN**；</li>
 *   <li>{@code DISABLED}（工作流被停用）→ 正常（租户的刻意动作），不 WARN；</li>
 *   <li>{@code RECIPIENTS_MISSING}（启用着但没配收件人）→ **配置错误，WARN**；</li>
 *   <li>{@code PARTIALLY_SENT}（部分失败）→ WARN 带 failedCount。</li>
 * </ul>
 *
 * <h2>⚠️ 失败面：不抛异常、不看返回值（对调用方）</h2>
 * <p>{@code sendByEvent} 保证不抛；本类吞掉一切状态差异只记日志——通知失败
 * <strong>不能影响 run 的终态落库</strong>（顺序：先落终态 → 再通知）。
 */
@Component("ciNotificationAdapter")
public class CiNotificationAdapter {

    /** ⚠️ 与 M20 的**契约事件码**：构建失败（{@code 06} §二 的唯一 eventCode）。 */
    public static final String EVENT_RUN_FAILED = "ci.run.failed";

    private static final Logger log = LoggerFactory.getLogger(CiNotificationAdapter.class);

    private final ObjectProvider<NotificationFacade> notificationFacadeProvider;

    /**
     * 构造。
     *
     * @param notificationFacadeProvider M20 通知门面（可选依赖——缺失时跳过 + WARN）
     */
    public CiNotificationAdapter(ObjectProvider<NotificationFacade> notificationFacadeProvider) {
        this.notificationFacadeProvider = notificationFacadeProvider;
    }

    /**
     * 通知一次失败（**在 run 终态落库之后**调用）。
     *
     * @param tenantId       租户
     * @param pipelineName   流水线名（快照）
     * @param repositoryName 仓库名（可能为 {@code null}——仓库已删；给空串）
     * @param runId          运行标识
     * @param failedStepName 失败步骤名
     * @param failedAt       失败时间
     */
    public void notifyRunFailed(
            long tenantId,
            String pipelineName,
            String repositoryName,
            long runId,
            String failedStepName,
            Instant failedAt) {
        NotificationFacade facade = notificationFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("M20 通知模块不可用，跳过构建失败通知（租户 {}，run {}）", tenantId, runId);
            return;
        }
        Map<String, String> variables = new LinkedHashMap<>();
        variables.put("pipelineName", pipelineName);
        variables.put("repositoryName", repositoryName == null ? "" : repositoryName);
        variables.put("runId", String.valueOf(runId));
        variables.put("failedStepName", failedStepName);
        variables.put("failedAt", failedAt == null ? "" : failedAt.toString());
        // ⚠️ 载荷禁令（06）：不含任何命令原文与日志内容——上面五个字段就是全部。

        EventSendResult result = facade.sendByEvent(tenantId, EVENT_RUN_FAILED, variables);
        switch (result.status()) {
            case SENT -> {
                // 正常
            }
            case NO_WORKFLOW, DISABLED -> {
                // 租户没开 / 主动停用——正常，不 WARN（06 的三态区分）
            }
            case RECIPIENTS_MISSING -> log.warn(
                    "构建失败通知未发出：工作流启用着但没有收件人（租户 {}，run {}）——请到通知模块配置",
                    tenantId, runId);
            case PARTIALLY_SENT -> log.warn(
                    "构建失败通知部分失败（租户 {}，run {}，失败 {} 条）",
                    tenantId, runId, result.failedCount());
            default -> log.warn(
                    "构建失败通知返回了未知状态：{}（租户 {}，run {}）",
                    result.status(), tenantId, runId);
        }
    }
}

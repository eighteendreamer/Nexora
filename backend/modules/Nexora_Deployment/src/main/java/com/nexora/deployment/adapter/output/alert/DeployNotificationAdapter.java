package com.nexora.deployment.adapter.output.alert;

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
 * 发布失败通知适配器（{@code 06} §二 —— **直接调 {@code sendByEvent}，不是事件订阅**）。
 *
 * <h2>⚠️ 只有一个事件码，用 {@code outcome} 区分「失败」与「已回滚」</h2>
 * <p>两个码会让<strong>同一个事件发两次</strong>（回滚是「失败之后的处理」，
 * 不是另一件事）。收件人关心的是「<strong>这次发布没成</strong>」，
 * {@code outcome} 告诉他「现在生产上是不是已经恢复了」。
 *
 * <h2>⚠️ `SUCCEEDED` 不发通知</h2>
 * <p>成功的发布是<strong>预期结果</strong>，发通知只会造成噪声（与 M14 的
 * {@code ci.run.failed} 同一判据）。
 *
 * <h2>⚠️ 失败面：不抛异常、不看返回值（对调用方）</h2>
 * <p>{@code sendByEvent} 保证不抛；本类吞掉一切状态差异只记日志 ——
 * 通知失败<strong>不能影响发布的终态落库</strong>（顺序：先落终态 → 再通知）。
 */
@Component("deployNotificationAdapter")
public class DeployNotificationAdapter {

    /** ⚠️ 与 M20 的**契约事件码**：发布失败（{@code 06} §2.1 的唯一码）。 */
    public static final String EVENT_RELEASE_FAILED = "deployment.release.failed";

    private static final Logger log = LoggerFactory.getLogger(DeployNotificationAdapter.class);

    private final ObjectProvider<NotificationFacade> notificationFacadeProvider;

    /**
     * 构造。
     *
     * @param notificationFacadeProvider M20 通知门面（可选依赖 —— 缺失时跳过 + WARN）
     */
    public DeployNotificationAdapter(ObjectProvider<NotificationFacade> notificationFacadeProvider) {
        this.notificationFacadeProvider = notificationFacadeProvider;
    }

    /**
     * 通知一次失败 / 已回滚（**在终态落库之后**调用）。
     *
     * @param tenantId        租户
     * @param environmentName 环境名（快照）
     * @param targetName      目标名（快照）
     * @param versionLabel    版本号
     * @param releaseId       发布标识
     * @param failedStage     失败阶段（`FAILED` / `ROLLED_BACK` 必有）
     * @param rolledBack      是否已回滚（`outcome` 的取值来源）
     * @param finishedAt      结束时间
     */
    public void notifyReleaseFailed(
            long tenantId,
            String environmentName,
            String targetName,
            String versionLabel,
            long releaseId,
            String failedStage,
            boolean rolledBack,
            Instant finishedAt) {
        NotificationFacade facade = notificationFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("M20 通知模块不可用，跳过发布失败通知（租户 {}，发布 {}）", tenantId, releaseId);
            return;
        }
        Map<String, String> variables = new LinkedHashMap<>();
        variables.put("environmentName", environmentName == null ? "" : environmentName);
        variables.put("targetName", targetName == null ? "" : targetName);
        variables.put("versionLabel", versionLabel == null ? "" : versionLabel);
        variables.put("releaseId", String.valueOf(releaseId));
        variables.put("failedStage", failedStage == null ? "" : failedStage);
        variables.put("outcome", rolledBack ? "已回滚" : "失败");
        variables.put("finishedAt", finishedAt == null ? "" : finishedAt.toString());
        // ⚠️ 载荷禁令（06 §2.1）：不含任何命令原文与阶段输出 —— 上面七个字段就是全部。

        EventSendResult result = facade.sendByEvent(tenantId, EVENT_RELEASE_FAILED, variables);
        switch (result.status()) {
            case SENT -> {
                // 正常
            }
            case NO_WORKFLOW, DISABLED -> {
                // 租户没开 / 主动停用 —— 正常，不 WARN（06 的三态区分）
            }
            case RECIPIENTS_MISSING -> log.warn(
                    "发布失败通知未发出：工作流启用着但没有收件人（租户 {}，发布 {}）——请到通知模块配置",
                    tenantId, releaseId);
            case PARTIALLY_SENT -> log.warn(
                    "发布失败通知部分失败（租户 {}，发布 {}，失败 {} 条）",
                    tenantId, releaseId, result.failedCount());
            default -> log.warn(
                    "发布失败通知返回了未知状态：{}（租户 {}，发布 {}）",
                    result.status(), tenantId, releaseId);
        }
    }
}

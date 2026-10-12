package com.nexora.monitor.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import org.springframework.stereotype.Component;

/**
 * 写操作的审计载体（{@code AGENTS.md}：高危操作必须留审计痕迹）。
 *
 * <h2>⚠️ 它<u>只</u>记「人做了什么配置变更 / 发起了什么动作」</h2>
 * <p>与 M20 的 {@code NotificationWriteSupport} 同一条纪律：
 * <strong>定时任务不写审计</strong>（高频、无用户动作）——
 * 采集与聚合每分钟一条审计，一年就是 52 万行，而它们<strong>不回答任何「谁做了什么」</strong>。
 *
 * <h2>⚠️ 四条动作码，各自对应一个「有人按了按钮」的动作</h2>
 * <ul>
 *   <li>{@link #ACTION_PROBE_CHANGE} —— 新建 / 修改探测项（高危：让平台出站请求）；</li>
 *   <li>{@link #ACTION_PROBE_RUN} —— <strong>手动探测一次</strong>
 *       （⚠️ 定时探测<strong>不</strong>记这个码 —— 那是后台任务）；</li>
 *   <li>{@link #ACTION_RULE_CHANGE} —— 新建 / 修改告警规则（高危：静默改变告警行为）；</li>
 *   <li>{@link #ACTION_ALERT_HANDLE} —— 确认 / 静默告警。</li>
 * </ul>
 */
@Component("monitorWriteSupport")
public class MonitorWriteSupport {

    /** 审计资源类型。 */
    public static final String RESOURCE_TYPE = "monitor";

    /** 探测项的增改。 */
    public static final String ACTION_PROBE_CHANGE = "monitor.probe.change";

    /** 手动触发一次探测。 */
    public static final String ACTION_PROBE_RUN = "monitor.probe.run";

    /** 告警规则的增改。 */
    public static final String ACTION_RULE_CHANGE = "monitor.rule.change";

    /** 告警的确认 / 静默。 */
    public static final String ACTION_ALERT_HANDLE = "monitor.alert.handle";

    private final AuditEventPublisher auditPublisher;

    /**
     * 构造。
     *
     * @param auditPublisher 审计发布端口（Core）
     */
    public MonitorWriteSupport(AuditEventPublisher auditPublisher) {
        this.auditPublisher = auditPublisher;
    }

    /**
     * 记一条审计。
     *
     * @param resourceId 资源标识
     * @param action     动作码（本类的常量）
     * @param highRisk   是否高危
     * @param detail     细节（⚠️ <strong>不得含目标地址</strong> —— 它可能带内网信息）
     */
    public void audit(long resourceId, String action, boolean highRisk, String detail) {
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, action, String.valueOf(resourceId), highRisk, detail);
    }
}

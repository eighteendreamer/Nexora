package com.nexora.notification.infrastructure;

import com.nexora.notification.domain.model.NotificationChannel;
import java.util.List;

/**
 * M20 的<strong>预置清单</strong>（O-59）—— 开箱即用的告警通知配置。
 *
 * <h2>⚠️⚠️ 为什么这里必须有内容</h2>
 * <p>M12 的告警投递走 {@code sendByEvent("monitor.alert.fired", …)}，而
 * <strong>没有工作流时它返回 {@code NO_WORKFLOW}，什么也不发</strong>。
 * 因此「告警响了但开箱不通知任何人」不是缺陷，是<strong>默认配置为空</strong>的必然结果 ——
 * 而「告警没人收到」等于监控功能不存在。
 *
 * <h2>⚠️ 为什么<u>不是</u>一条 SQL 迁移</h2>
 * <p>{@code notification_workflow.recipient_user_ids} 要的是<strong>账号 id</strong>，
 * 而「租户 → 所有者」是一张关联表、且所有者会随人员变动。迁移跑在租户数据之前，
 * <strong>写不出来</strong>；写死的 id 换库后就指向不存在的人，而那种错误
 * <strong>只在发送时</strong>才暴露。因此预置走
 * {@link NotificationBootstrapInitializer} 的<strong>启动补齐</strong>。
 *
 * <h2>⚠️⚠️ 模板与事件为什么是<u>两套</u>，而不是共用一个模板</h2>
 * <p>「告警触发」与「告警恢复」对收件人的<strong>下一步动作不同</strong>：
 * 前者要去看，后者要判断「要不要复盘」—— 而后者唯一的依据是
 * <strong>故障持续了多久</strong>（{@code NotificationAlertNotifier} 的
 * {@code durationMinutes} 就是为它准备的，且<strong>只在恢复时有值</strong>）。
 *
 * <p>模板只做 {@code ${name}} 变量替换、<strong>没有条件分支</strong>
 * （{@code 01} D104），所以「只有恢复时才说持续多久」<strong>只能靠两个模板</strong>。
 * 共用模板的话，恢复通知要么说「持续 0 分钟」（那是假的 —— 未知 ≠ 0），
 * 要么暴露 {@code eventKind} 的英文枚举名 {@code RESOLVED} 给用户看。
 *
 * <h2>⚠️ 模板正文里的变量名是<u>跨模块契约</u></h2>
 * <p>它们必须与 {@code NotificationAlertNotifier#variablesOf} 提供的名字
 * <strong>逐字一致</strong> —— 多一个占位符，渲染后残留 {@code ${...}}，
 * 发送直接 <strong>400</strong>；少一个则那句话永远缺一块。
 * ⚠️ 这条契约<strong>两边各自的测试都绿</strong>，因此由
 * {@code Nexora_App} 的 {@code NotificationBootstrapContractTest} 跨模块守住。
 */
public final class NotificationBootstrapCatalog {

    /** 预置模板码：告警触发。 */
    public static final String TEMPLATE_ALERT_FIRED = "monitor.alert.fired";

    /** 预置模板码：告警恢复。 */
    public static final String TEMPLATE_ALERT_RESOLVED = "monitor.alert.resolved";

    /** 预置模板码：日志告警触发。 */
    public static final String TEMPLATE_LOG_ALERT_FIRED = "log.alert.fired";

    /** 预置模板码：日志告警恢复。 */
    public static final String TEMPLATE_LOG_ALERT_RESOLVED = "log.alert.resolved";

    /** 预置事件码：告警触发（⚠️ 必须与 M12 的 {@code EVENT_ALERT_FIRED} 一致）。 */
    public static final String EVENT_ALERT_FIRED = "monitor.alert.fired";

    /** 预置事件码：告警恢复（⚠️ 必须与 M12 的 {@code EVENT_ALERT_RESOLVED} 一致）。 */
    public static final String EVENT_ALERT_RESOLVED = "monitor.alert.resolved";

    /** 预置事件码：日志告警触发（⚠️ 必须与 M13 的 {@code EVENT_ALERT_FIRED} 一致）。 */
    public static final String EVENT_LOG_ALERT_FIRED = "log.alert.fired";

    /** 预置事件码：日志告警恢复（⚠️ 必须与 M13 的 {@code EVENT_ALERT_RESOLVED} 一致）。 */
    public static final String EVENT_LOG_ALERT_RESOLVED = "log.alert.resolved";

    /** 预置工作流的渠道：只用站内信（见下）。 */
    private static final List<NotificationChannel> DEFAULT_CHANNELS =
            List.of(NotificationChannel.IN_APP);

    /**
     * 预置模板清单。
     *
     * <p>⚠️ <strong>清单只在这里维护一处</strong>：新增预置项只改这个列表，
     * 已存在的租户在下次启动时自动补齐，<strong>已有项不动</strong>。
     */
    public static final List<TemplateSeed> TEMPLATES = List.of(
            new TemplateSeed(
                    TEMPLATE_ALERT_FIRED,
                    "【${severity}】${ruleName}",
                    "告警触发：${subject}\n"
                            + "规则：${ruleName}\n"
                            + "严重级别：${severity}\n"
                            + "开始时间：${startedAt}\n"
                            + "连续越界：${consecutiveBreaches} 次"),
            new TemplateSeed(
                    TEMPLATE_ALERT_RESOLVED,
                    "【已恢复】${ruleName}",
                    "告警已恢复：${subject}\n"
                            + "规则：${ruleName}\n"
                            + "严重级别：${severity}\n"
                            + "开始时间：${startedAt}\n"
                            + "持续时长：${durationMinutes} 分钟"),
            new TemplateSeed(
                    TEMPLATE_LOG_ALERT_FIRED,
                    "【日志告警/${severity}】${ruleName}",
                    "日志告警触发：源 #${sourceId}\n"
                            + "规则：${ruleName}（${conditionKind}）\n"
                            + "窗口：${windowSeconds} 秒，命中 ${hitCount} / 阈值 ${threshold}\n"
                            + "触发时间：${firedAt}"),
            new TemplateSeed(
                    TEMPLATE_LOG_ALERT_RESOLVED,
                    "【日志告警已恢复】${ruleName}",
                    "日志告警已恢复：源 #${sourceId}\n"
                            + "规则：${ruleName}（${conditionKind}）\n"
                            + "触发时间：${firedAt}\n"
                            + "持续时长：${durationMinutes} 分钟"));

    /**
     * 预置工作流清单（事件码 → 模板码 → 渠道）。
     *
     * <h2>⚠️ 渠道为什么只有 {@code IN_APP}</h2>
     * <p>{@code EMAIL} / {@code SMS} / {@code WEBHOOK} 都<strong>需要先配 Provider</strong>
     * （SMTP 主机、短信网关、回调地址）。预置它们会让<strong>每一条告警在投递时</strong>
     * 撞上「渠道没有可用的 Provider」而 <strong>409</strong> ——
     * 那不是「开箱可用」，是「开箱就报错」。站内信是本模块自己就能投递的渠道
     * （{@code NotificationProvider} 对它零依赖），因此它<strong>真正开箱可用</strong>。
     * 运维配好 Provider 之后，在界面上把渠道加上即可。
     */
    public static final List<WorkflowSeed> WORKFLOWS = List.of(
            new WorkflowSeed(EVENT_ALERT_FIRED, TEMPLATE_ALERT_FIRED, DEFAULT_CHANNELS),
            new WorkflowSeed(EVENT_ALERT_RESOLVED, TEMPLATE_ALERT_RESOLVED, DEFAULT_CHANNELS),
            new WorkflowSeed(EVENT_LOG_ALERT_FIRED, TEMPLATE_LOG_ALERT_FIRED, DEFAULT_CHANNELS),
            new WorkflowSeed(
                    EVENT_LOG_ALERT_RESOLVED, TEMPLATE_LOG_ALERT_RESOLVED, DEFAULT_CHANNELS));

    private NotificationBootstrapCatalog() {
    }

    /**
     * 预置模板条目。
     *
     * @param code  模板码
     * @param title 标题（可含 {@code ${name}} 占位符）
     * @param body  正文（可含 {@code ${name}} 占位符）
     */
    public record TemplateSeed(String code, String title, String body) {
    }

    /**
     * 预置工作流条目。
     *
     * @param eventCode    事件码
     * @param templateCode 模板码
     * @param channels     渠道列表
     */
    public record WorkflowSeed(
            String eventCode, String templateCode, List<NotificationChannel> channels) {
    }
}

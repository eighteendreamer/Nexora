package com.nexora.notification.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.notification.domain.NotificationErrorCode;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * 通知工作流（{@code 02-domain-model.md} §一 第 4 条：什么事件 → 用哪个模板 → 发哪些渠道）。
 *
 * <h2>⚠️ 它的身份是<u>事件码</u>，不是 id</h2>
 * <p>{@code uk_notification_workflow_event} 在 {@code (tenant_id, event_code)} 上 ——
 * 一个事件<strong>只应有一个</strong>工作流。因此 {@code 04} §2.4 的端点是
 * {@code PUT /notification-workflows/{eventCode}}（<strong>upsert</strong>），
 * 而不是 {@code POST} + id —— 用 id 会让「同一个事件建两条」在 API 上<strong>看起来合法</strong>。
 *
 * <h2>⚠️⚠️ 渠道列表不得有重复</h2>
 * <p>重复的渠道会让<strong>同一条通知被发两次</strong>（两条投递行，各自独立重试）。
 * ⚠️ 库层的 {@code ck_..._channels_valid}（{@code channels <@ ARRAY[...]}）
 * <strong>管不了重复</strong> —— 数组包含只保证「取值都在集合里」。
 * 因此这条不变式<strong>只在领域层</strong>，且必须有单测（{@code 09} §3.3）。
 *
 * <h2>⚠️ 渠道列表用数组而不是子表（{@code V2000} 的注释）</h2>
 * <p>它是<strong>一个整体</strong>（要么全用要么全改），没有「单独改一个渠道」的语义 ——
 * 而且「整体替换」让「取消勾选」有明确语义。
 */
public class NotificationWorkflow {

    /** 工作流标识，数据库生成；新建时为 {@code null}。 */
    private Long id;

    /** 租户标识。**不可变**。 */
    private final long tenantId;

    /** 事件码（<strong>本聚合的身份</strong>）。**不可变** —— 改身份 = 新建一个工作流。 */
    private final EventCode eventCode;

    /** 指向的模板码。 */
    private TemplateCode templateCode;

    /** 渠道列表（**非空、无重复**）。 */
    private List<NotificationChannel> channels;

    /**
     * 收件人账号 id（{@code V2002}，M12 的告警投递要用）。
     *
     * <p>⚠️⚠️ <strong>它<u>不</u>参与构造与 {@code update(...)}</strong>，
     * 只由 {@link #updateRecipients} 改 —— 理由见那个方法的注释。
     *
     * <p>⚠️ <strong>可以为空</strong>（「这个工作流没有配收件人」）——
     * 因为 <strong>{@code enabled = true} + 收件人为空在<u>旧路径</u>下是合法的</strong>
     * （{@code send(...)} 的收件人由调用方显式给出）。
     * ⚠️ 但<strong>新路径</strong>（{@code sendByEvent}）必须把它当成<strong>配置缺失</strong>并<strong>明确报错</strong>，
     * <strong>不能静默跳过</strong> —— 见 {@code V2002} 的注释。
     */
    private List<Long> recipientUserIds = List.of();

    /** 是否启用。 */
    private boolean enabled;

    /** 创建人 / 创建时刻 / 更新人 / 更新时刻。 */
    private final String createdBy;
    private final Instant createdAt;
    private String updatedBy;
    private Instant updatedAt;

    /** 乐观锁版本。 */
    private long version;

    /**
     * 新建一个工作流（默认启用）。
     *
     * @param tenantId     租户标识（&gt; 0）
     * @param eventCode    事件码
     * @param templateCode 模板码
     * @param channels     渠道列表（非空、无重复）
     * @param operator     操作人
     * @param now          时刻
     * @throws NexoraException 租户非正、渠道为空或有重复
     */
    public NotificationWorkflow(
            long tenantId,
            EventCode eventCode,
            TemplateCode templateCode,
            List<NotificationChannel> channels,
            String operator,
            Instant now) {
        requireTenant(tenantId);
        this.tenantId = tenantId;
        this.eventCode = Objects.requireNonNull(eventCode, "事件码不可为空");
        this.templateCode = Objects.requireNonNull(templateCode, "模板码不可为空");
        this.channels = requireChannels(channels);
        this.createdBy = Objects.requireNonNull(operator, "操作人不可为空");
        this.createdAt = Objects.requireNonNull(now, "时刻不可为空");
        this.updatedBy = operator;
        this.updatedAt = now;
        this.enabled = true;
        this.version = 0L;
    }

    /**
     * 从持久化状态还原。
     *
     * @param id           工作流标识
     * @param tenantId     租户标识
     * @param eventCode    事件码
     * @param templateCode 模板码
     * @param channels     渠道列表
     * @param enabled      是否启用
     * @param createdBy    创建人
     * @param createdAt    创建时刻
     * @param updatedBy    更新人
     * @param updatedAt    更新时刻
     * @param version      乐观锁版本
     * @return 聚合
     */
    public static NotificationWorkflow restore(
            Long id,
            long tenantId,
            EventCode eventCode,
            TemplateCode templateCode,
            List<NotificationChannel> channels,
            List<Long> recipientUserIds,
            boolean enabled,
            String createdBy,
            Instant createdAt,
            String updatedBy,
            Instant updatedAt,
            long version) {
        requireTenant(tenantId);
        NotificationWorkflow workflow =
                new NotificationWorkflow(
                        tenantId, eventCode, templateCode, channels, createdBy, createdAt);
        workflow.id = id;
        workflow.enabled = enabled;
        // ⚠️ 空/缺失一律归一成**不可变空列表** —— 让「没有收件人」只有一种表示法。
        workflow.recipientUserIds =
                recipientUserIds == null ? List.of() : List.copyOf(recipientUserIds);
        workflow.updatedBy = updatedBy;
        workflow.updatedAt = Objects.requireNonNull(updatedAt, "更新时刻不可为空");
        workflow.version = version;
        return workflow;
    }

    // ── 领域方法 ─────────────────────────────────────────────────

    /**
     * 更新模板与渠道（<strong>整体替换</strong>）。
     *
     * <p>⚠️ <strong>不提供「单独改一个渠道」</strong>：那会让「取消勾选」与
     * 「没这条」无法区分（与 {@code 04} §2.6 的偏好整体替换同一条理由）。
     *
     * @param templateCode 新模板码
     * @param channels     新渠道列表（非空、无重复）
     * @param operator     操作人
     * @param now          时刻
     * @throws NexoraException 渠道为空或有重复
     */
    public void update(
            TemplateCode templateCode, List<NotificationChannel> channels, String operator, Instant now) {
        this.templateCode = Objects.requireNonNull(templateCode, "模板码不可为空");
        this.channels = requireChannels(channels);
        this.updatedBy = Objects.requireNonNull(operator, "操作人不可为空");
        this.updatedAt = Objects.requireNonNull(now, "时刻不可为空");
    }

    /**
     * 更新<strong>收件人</strong>（{@code V2002}）。
     *
     * <h2>⚠️⚠️ 为什么它是<u>独立</u>的方法，而不是 {@link #update} 的一个参数</h2>
     * <p>若把收件人并进 {@code update(...)}，那么<strong>每一次改模板或渠道都要把它带上</strong> ——
     * 而「带上」有两种写法，两种都是坑：
     * <ul>
     *   <li>调用方传 {@code null} 表示「不改」→ 那 <strong>{@code null} 就成了第三种状态</strong>
     *       （空列表 = 「显式配成没有人」，{@code null} = 「不改」），而两者在参数上
     *       <strong>长得一样</strong>（{@code MEMORY.md} 2.14）；</li>
     *   <li>调用方每次都把当前值带上 → <strong>改模板时会顺手把收件人清空</strong>
     *       （因为「当前值」是从界面来的，而界面可能没加载收件人那一栏）。</li>
     * </ul>
     * <p>→ <strong>独立的方法让「改收件人」与「改模板」在代码上就是两件事</strong>，
     * 于是<strong>结构上不可能</strong>「改 A 顺手清掉 B」。
     *
     * <h2>⚠️ 允许传空列表</h2>
     * <p>「这个工作流不配收件人」是合法状态（旧路径由调用方给收件人）——
     * ⚠️ 但新路径（{@code sendByEvent}）会把它当成<strong>配置缺失</strong>。
     *
     * @param recipientUserIds 收件人账号 id（<strong>可为空列表</strong>）
     * @param operator         操作人
     * @param now              时刻
     * @throws NexoraException 含非正数 id（那是**写坏了的数据**，不是「合法的空」）
     */
    public void updateRecipients(List<Long> recipientUserIds, String operator, Instant now) {
        // ⚠️⚠️ **先校验、后拷贝** —— `List.copyOf` 对 **null 元素**直接抛 NPE，
        //    而 NPE 会被通用异常处理器变成 **500**（客户端错误报成「服务器内部错误」）。
        //    实测：先 copy 再校验时，传 `Arrays.asList(7L, null)` 得到的是 NPE 而不是本模块的错误码。
        if (recipientUserIds != null) {
            for (Long userId : recipientUserIds) {
                if (userId == null || userId <= 0) {
                    throw new NexoraException(
                            NotificationErrorCode.NOTIFICATION_CONTENT_INVALID,
                            "收件人账号必须为正数，实际：" + userId);
                }
            }
        }
        // ⚠️ 去重：重复的收件人会让同一个人**收到两条**（与渠道重复同一族）。
        this.recipientUserIds = recipientUserIds == null
                ? List.of()
                : recipientUserIds.stream().distinct().toList();
        this.updatedBy = Objects.requireNonNull(operator, "操作人不可为空");
        this.updatedAt = Objects.requireNonNull(now, "时刻不可为空");
    }

    /**
     * 停用（幂等）。
     *
     * @param operator 操作人
     * @param now      时刻
     * @return <strong>是否发生了变化</strong>
     */
    public boolean disable(String operator, Instant now) {
        if (!enabled) {
            return false;
        }
        this.enabled = false;
        this.updatedBy = Objects.requireNonNull(operator, "操作人不可为空");
        this.updatedAt = Objects.requireNonNull(now, "时刻不可为空");
        return true;
    }

    /**
     * 启用（幂等）。
     *
     * @param operator 操作人
     * @param now      时刻
     * @return <strong>是否发生了变化</strong>
     */
    public boolean enable(String operator, Instant now) {
        if (enabled) {
            return false;
        }
        this.enabled = true;
        this.updatedBy = Objects.requireNonNull(operator, "操作人不可为空");
        this.updatedAt = Objects.requireNonNull(now, "时刻不可为空");
        return true;
    }

    /**
     * 要求本工作流可用于发送。
     *
     * @throws NexoraException 已停用
     */
    public void requireEnabled() {
        if (!enabled) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_TEMPLATE_DISABLED,
                    "工作流已停用，不能用于发送：" + eventCode.value());
        }
    }

    // ── 访问器 ───────────────────────────────────────────────────

    /**
     * 工作流标识。
     *
     * @return 标识，新建时为 {@code null}
     */
    public Long id() {
        return id;
    }

    /**
     * 租户标识。
     *
     * @return 租户
     */
    public long tenantId() {
        return tenantId;
    }

    /**
     * 事件码。
     *
     * @return 事件码
     */
    public EventCode eventCode() {
        return eventCode;
    }

    /**
     * 模板码。
     *
     * @return 模板码
     */
    public TemplateCode templateCode() {
        return templateCode;
    }

    /**
     * 渠道列表（<strong>不可变副本</strong>）。
     *
     * @return 渠道列表
     */
    public List<NotificationChannel> channels() {
        return channels;
    }

    /**
     * 收件人账号 id（{@code V2002}）。
     *
     * <p>⚠️ <strong>可以为空</strong> —— 空表示「这个工作流没有配收件人」。
     * 新路径（{@code sendByEvent}）把它当成<strong>配置缺失</strong>并明确报错，
     * <strong>不静默跳过</strong>。
     *
     * @return 收件人账号 id（<strong>不可变、已去重</strong>）
     */
    public List<Long> recipientUserIds() {
        return recipientUserIds;
    }

    /**
     * 是否启用。
     *
     * @return 启用返回 {@code true}
     */
    public boolean enabled() {
        return enabled;
    }

    /**
     * 创建人。
     *
     * @return 创建人
     */
    public String createdBy() {
        return createdBy;
    }

    /**
     * 创建时刻。
     *
     * @return 时刻
     */
    public Instant createdAt() {
        return createdAt;
    }

    /**
     * 更新人。
     *
     * @return 更新人
     */
    public String updatedBy() {
        return updatedBy;
    }

    /**
     * 更新时刻。
     *
     * @return 时刻
     */
    public Instant updatedAt() {
        return updatedAt;
    }

    /**
     * 乐观锁版本。
     *
     * @return 版本
     */
    public long version() {
        return version;
    }

    // ── 私有校验 ─────────────────────────────────────────────────

    /**
     * 校验租户。
     *
     * @param tenantId 租户标识
     */
    private static void requireTenant(long tenantId) {
        if (tenantId <= 0) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_CONTENT_INVALID,
                    "租户标识必须为正数，实际：" + tenantId);
        }
    }

    /**
     * 校验渠道列表：非空、无 {@code null}、<strong>无重复</strong>。
     *
     * <p>⚠️ 库层的 {@code channels <@ ARRAY[...]} <strong>管不了重复</strong> ——
     * 这条不变式只有领域层守着，因此必须有单测。
     *
     * @param channels 渠道列表
     * @return 不可变副本
     * @throws NexoraException 为空、含 {@code null} 或含重复
     */
    private static List<NotificationChannel> requireChannels(List<NotificationChannel> channels) {
        Objects.requireNonNull(channels, "渠道列表不可为 null（至少一个渠道）");
        if (channels.isEmpty()) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_CHANNEL_UNSUPPORTED, "工作流至少要有一个渠道");
        }
        if (channels.stream().anyMatch(Objects::isNull)) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_CHANNEL_UNSUPPORTED, "渠道列表不可含空值");
        }
        if (channels.stream().distinct().count() != channels.size()) {
            // ⚠️ 重复的渠道会让**同一条通知被发两次**（两条投递行，各自独立重试）
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_CHANNEL_UNSUPPORTED,
                    "渠道列表不可有重复（会导致重复发送）：" + channels);
        }
        return List.copyOf(channels);
    }
}

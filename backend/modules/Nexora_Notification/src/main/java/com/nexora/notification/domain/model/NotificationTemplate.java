package com.nexora.notification.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.notification.domain.NotificationErrorCode;
import java.time.Instant;
import java.util.Objects;

/**
 * 通知模板（{@code 02-domain-model.md} §一 第 3 条：回答「长什么样」）。
 *
 * <h2>⚠️ 正文只做 {@code ${name}} 变量替换，<u>不做模板语言</u>（{@code 01} D104）</h2>
 * <p>模板<strong>由租户管理员编辑</strong> —— 允许表达式求值等于
 * <strong>把模板变成代码</strong>。
 *
 * <p>⚠️ 本聚合<strong>不校验「变量是否声明过」</strong>：模板可以先用
 * {@code ${taskName}} 占位，而调用方传不传是<strong>调用时</strong>的事
 * （由 {@code TemplateRenderer} + {@link Notification} 的构造器联合保证）。
 *
 * <h2>⚠️ 停用而不是删除（{@code 04} §六）</h2>
 * <p>历史通知的 {@code template_code} 指向本表 —— 删掉会让引用悬空，
 * 而「<strong>当时用的是哪个模板</strong>」正是投递日志要回答的问题。
 * 因此只有 {@link #disable} / {@link #enable}，<strong>没有 delete</strong>。
 */
public class NotificationTemplate {

    /** 标题上限，与库层 {@code title varchar(256)} 一致。 */
    public static final int TITLE_MAX_LENGTH = 256;

    /**
     * 模板正文上限，与库层 {@code ck_notification_template_body_length} 一致。
     *
     * <p>⚠️ <strong>比渲染后的正文上限（4000）大</strong> —— 模板里有占位符，
     * 渲染后可能变长（变量值替换进去）。两个上限<strong>不是同一条规则</strong>。
     */
    public static final int BODY_MAX_LENGTH = 8000;

    /** 模板标识，数据库生成；新建时为 {@code null}。 */
    private Long id;

    /** 租户标识。**不可变**。 */
    private final long tenantId;

    /** 模板码。**不可变** —— 它是被引用的一端（工作流按码指向它）。 */
    private final TemplateCode code;

    /** 标题（可含占位符）。 */
    private String title;

    /** 正文（可含占位符）。 */
    private String body;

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
     * 新建一个模板（默认启用）。
     *
     * @param tenantId 租户标识（&gt; 0）
     * @param code     模板码
     * @param title    标题
     * @param body     正文
     * @param operator 操作人
     * @param now      时刻
     * @throws NexoraException 租户非正、标题或正文为空、或超长
     */
    public NotificationTemplate(
            long tenantId, TemplateCode code, String title, String body, String operator, Instant now) {
        requireTenant(tenantId);
        this.tenantId = tenantId;
        this.code = Objects.requireNonNull(code, "模板码不可为空");
        this.title = requireTitle(title);
        this.body = requireBody(body);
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
     * @param id        模板标识
     * @param tenantId  租户标识
     * @param code      模板码
     * @param title     标题
     * @param body      正文
     * @param enabled   是否启用
     * @param createdBy 创建人
     * @param createdAt 创建时刻
     * @param updatedBy 更新人
     * @param updatedAt 更新时刻
     * @param version   乐观锁版本
     * @return 聚合
     */
    public static NotificationTemplate restore(
            Long id,
            long tenantId,
            TemplateCode code,
            String title,
            String body,
            boolean enabled,
            String createdBy,
            Instant createdAt,
            String updatedBy,
            Instant updatedAt,
            long version) {
        requireTenant(tenantId);
        NotificationTemplate template =
                new NotificationTemplate(tenantId, code, title, body, createdBy, createdAt);
        template.id = id;
        template.enabled = enabled;
        template.updatedBy = updatedBy;
        template.updatedAt = Objects.requireNonNull(updatedAt, "更新时刻不可为空");
        template.version = version;
        return template;
    }

    // ── 领域方法 ─────────────────────────────────────────────────

    /**
     * 更新标题与正文。
     *
     * <p>⚠️ <strong>不改模板码</strong> —— 它是被引用的一端，改了会让已配置的工作流
     * 指向一个不存在的模板（而那个错误<strong>只在发送时</strong>才暴露）。
     * <strong>要换码 = 新建模板 + 改工作流。</strong>
     *
     * @param title    新标题
     * @param body     新正文
     * @param operator 操作人
     * @param now      时刻
     * @throws NexoraException 标题或正文为空 / 超长
     */
    public void update(String title, String body, String operator, Instant now) {
        this.title = requireTitle(title);
        this.body = requireBody(body);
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
     * 要求本模板可用于发送。
     *
     * <p>⚠️ 它有<strong>两个</strong>调用方（手动发送 + 定时任务投递），
     * 因此值得存在（{@code MEMORY.md} 1.12：只有一个调用方的方法多半不该有）。
     *
     * @throws NexoraException 已停用
     */
    public void requireEnabled() {
        if (!enabled) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_TEMPLATE_DISABLED,
                    "模板已停用，不能用于发送：" + code.value());
        }
    }

    // ── 访问器 ───────────────────────────────────────────────────

    /**
     * 模板标识。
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
     * 模板码。
     *
     * @return 模板码
     */
    public TemplateCode code() {
        return code;
    }

    /**
     * 标题。
     *
     * @return 标题
     */
    public String title() {
        return title;
    }

    /**
     * 正文。
     *
     * @return 正文
     */
    public String body() {
        return body;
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
     * 校验标题。
     *
     * @param title 标题
     * @return 去空白后的标题
     */
    private static String requireTitle(String title) {
        if (title == null || title.isBlank()) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_CONTENT_INVALID, "模板标题不可为空");
        }
        String trimmed = title.trim();
        if (trimmed.length() > TITLE_MAX_LENGTH) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_CONTENT_INVALID,
                    "模板标题不能超过 " + TITLE_MAX_LENGTH + " 个字符，实际：" + trimmed.length());
        }
        return trimmed;
    }

    /**
     * 校验正文。
     *
     * <p>⚠️ <strong>不检查 {@code ${}}</strong> —— 模板<strong>就是</strong>用来放占位符的，
     * 检查的是<strong>渲染之后</strong>的正文（{@link Notification} 的构造器）。
     *
     * @param body 正文
     * @return 去空白后的正文
     */
    private static String requireBody(String body) {
        if (body == null || body.isBlank()) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_CONTENT_INVALID, "模板正文不可为空");
        }
        String trimmed = body.trim();
        if (trimmed.length() > BODY_MAX_LENGTH) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_BODY_TOO_LONG,
                    "模板正文不能超过 " + BODY_MAX_LENGTH + " 个字符，实际：" + trimmed.length());
        }
        return trimmed;
    }
}

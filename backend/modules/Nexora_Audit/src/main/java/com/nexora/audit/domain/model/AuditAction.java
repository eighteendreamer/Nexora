package com.nexora.audit.domain.model;

import com.nexora.audit.domain.AuditErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.regex.Pattern;

/**
 * 动作标识（值对象）。
 *
 * <p>{@code action} 是审计检索的主维度之一（{@code (tenant_id, action, occurred_at DESC)} 索引）。
 * 裸字符串会放进两类脏数据：
 * <ul>
 *   <li>大小写不一（{@code IAM.User.Disable}）——按 {@code action} 过滤时漏掉一半记录，且<strong>不报错</strong>；</li>
 *   <li>只有一段（{@code login}）——无法按模块聚合统计。</li>
 * </ul>
 *
 * <p><strong>值对象构造即校验</strong>（与 M04 的 {@code ThemeVariables} 同一思路）：
 * 只要拿得到 {@code AuditAction} 实例，就一定是合法形态。
 *
 * <p><strong>但校验失败不抛异常</strong>：{@code AuditEventPublisher#publish} 的契约是
 * 「不得抛异常影响主流程」。因此非法值走 {@link #of(String)} 归一为
 * {@link #INVALID}（{@code unknown.invalid}）并由归一服务计数告警；
 * 构造器本身仍拒绝非法值——那是给「绕过 {@code of} 的新写入路径」留的一道拦阻。
 */
public record AuditAction(String value) {

    /** 非法动作的归一名。库层 {@code ck_audit_log_action_format} 也显式放行它。 */
    public static final String INVALID_VALUE = "unknown.invalid";

    /** 形态：至少两段，形如 {@code 模块.实体.动作}，小写。 */
    private static final Pattern FORMAT =
            Pattern.compile("^[a-z][a-z0-9-]*(\\.[a-z][a-z0-9-]*){1,4}$");

    /** 非法动作的归一实例。 */
    public static final AuditAction INVALID = new AuditAction(INVALID_VALUE);

    /**
     * 构造动作标识。
     *
     * @param value 动作标识
     * @throws NexoraException 为空或形态非法
     */
    public AuditAction {
        if (value == null || !FORMAT.matcher(value).matches()) {
            throw new NexoraException(
                    AuditErrorCode.AUDIT_ACTION_INVALID,
                    "动作标识必须形如 模块.实体.动作（小写、至少两段），实际：" + value);
        }
    }

    /**
     * 解析动作标识，<strong>不抛异常</strong>。
     *
     * <p>非法或为空时返回 {@link #INVALID}——调用方通过
     * {@link #valid()} 判断是否发生过归一，并据此计数告警。
     *
     * @param raw 原始动作标识
     * @return 合法动作，或 {@link #INVALID}
     */
    public static AuditAction of(String raw) {
        if (raw == null) {
            return INVALID;
        }
        String trimmed = raw.trim();
        return FORMAT.matcher(trimmed).matches() ? new AuditAction(trimmed) : INVALID;
    }

    /**
     * 是否为合法动作（未被归一）。
     *
     * @return 合法返回 {@code true}
     */
    public boolean valid() {
        return !INVALID_VALUE.equals(value);
    }
}

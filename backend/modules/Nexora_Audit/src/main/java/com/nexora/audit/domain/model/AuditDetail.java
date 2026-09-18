package com.nexora.audit.domain.model;

import com.nexora.audit.domain.AuditErrorCode;
import com.nexora.core.common.exception.NexoraException;

/**
 * 审计说明文本（值对象）。
 *
 * <p>承载三件事：文本本身、是否被截断、是否发生过敏感值替换。
 *
 * <p><strong>为什么「截断」不拒绝写入</strong>（{@code 02-domain-model.md} §7.3）：
 * {@code publish} 不得抛异常影响主流程，拒绝即丢记录。
 * 截断保留「谁在什么时候做了什么」这条主信息，丢掉的是附加描述——
 * 而 {@code truncated} 标记让界面能告诉用户「这条记录的说明被截断过」，
 * 避免用户以为审计漏记了内容。
 *
 * <p><strong>{@code redacted} 是一个安全指标</strong>：它的比例突然上升说明
 * 有上游模块在往审计里塞敏感值，应去修那个模块，而不是放宽脱敏规则。
 *
 * @param text      说明文本，已脱敏 + 已截断
 * @param truncated 是否因超长被截断
 * @param redacted  是否发生过敏感值替换
 */
public record AuditDetail(String text, boolean truncated, boolean redacted) {

    /** 与 {@code audit_log.detail varchar(2000)} 一致。 */
    public static final int MAX_LENGTH = 2000;

    /** 空说明。 */
    public static final AuditDetail EMPTY = new AuditDetail("", false, false);

    /**
     * 构造说明。
     *
     * @param text      说明文本，{@code null} 归一为空串
     * @param truncated 是否被截断
     * @param redacted  是否发生过替换
     * @throws NexoraException 文本超过 {@link #MAX_LENGTH}
     */
    public AuditDetail {
        text = text == null ? "" : text;
        if (text.length() > MAX_LENGTH) {
            // 归一服务应已截断；走到这里说明有一条写入路径绕过了归一。
            // 让它失败并降级（丢一条 + 告警）比让库层 varchar(2000) 报错更可控，
            // 也比静默截断更容易被发现
            throw new NexoraException(
                    AuditErrorCode.AUDIT_DETAIL_TOO_LONG,
                    "审计说明长度 " + text.length() + " 超过上限 " + MAX_LENGTH);
        }
    }

    /**
     * 构造未截断、未脱敏的说明。
     *
     * @param text 说明文本
     * @return 说明值对象
     */
    public static AuditDetail of(String text) {
        return new AuditDetail(text, false, false);
    }

    /**
     * 是否为空白说明。
     *
     * @return 空白返回 {@code true}
     */
    public boolean blank() {
        return text.isBlank();
    }
}

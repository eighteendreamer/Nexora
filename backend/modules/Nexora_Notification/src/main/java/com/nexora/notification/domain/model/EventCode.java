package com.nexora.notification.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.notification.domain.NotificationErrorCode;
import java.util.Objects;

/**
 * 业务事件码（{@code 02-domain-model.md} §一 第 4 条：工作流的身份）。
 *
 * <p>形状：<strong>点分、至少两段</strong>，与 {@link TemplateCode} <strong>同一条规则</strong>
 * （形状定义在 {@link CodePatterns#DOTTED}）—— 例如 {@code task.assigned}、
 * {@code requirement.status-changed}。
 *
 * <p>库层同源：{@code ck_notification_workflow_event_format}。
 *
 * <h2>⚠️ 为什么单独一个值对象，而不是复用 {@code TemplateCode}</h2>
 * <p>两者的<strong>形状</strong>相同，但<strong>语义</strong>不同 ——
 * 「模板码」是「长什么样」，「事件码」是「什么时候发」。
 * 复用一个名字会让读代码的人以为「事件必须有一个同名模板」，
 * 而实际关系是 {@link NotificationWorkflow} 里的
 * <strong>事件码 → 模板码</strong>映射（{@code 04} §2.4 用 {@code PUT + 事件码} 就是因为
 * <strong>工作流的身份是事件码</strong>，不是 id）。
 *
 * <blockquote>
 * ⚠️ <strong>判据：形状相同不等于概念相同 —— 共享形状（{@link CodePatterns}），
 * 不共享名字。</strong>
 * </blockquote>
 *
 * @param value 事件码
 */
public record EventCode(String value) {

    /** 最大长度，与库层 {@code varchar(96)} 一致。 */
    public static final int MAX_LENGTH = 96;

    /**
     * 构造并校验。
     *
     * @param value 事件码
     * @throws NexoraException 为空、超长或形状非法
     */
    public EventCode {
        Objects.requireNonNull(value, "事件码不可为空");
        if (value.isBlank()) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_TEMPLATE_CODE_INVALID, "事件码不可为空白");
        }
        if (value.length() > MAX_LENGTH) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_TEMPLATE_CODE_INVALID,
                    "事件码不能超过 " + MAX_LENGTH + " 个字符，实际：" + value.length());
        }
        if (!CodePatterns.DOTTED_PATTERN.matcher(value).matches()) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_TEMPLATE_CODE_INVALID,
                    "事件码必须是「模块.事件」形式（每段小写字母开头、只含小写字母/数字/连字符），实际：" + value);
        }
    }

    /**
     * 从可空值构造。
     *
     * @param value 事件码，可为 {@code null}
     * @return 值对象，或 {@code null}
     */
    public static EventCode orNull(String value) {
        return value == null ? null : new EventCode(value);
    }
}

package com.nexora.notification.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.notification.domain.NotificationErrorCode;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 模板码（{@code 02-domain-model.md} §四 第 2 条）。
 *
 * <p>形状：<strong>至少两段</strong>，用 {@code .} 分隔，每段是
 * {@code [a-z][a-z0-9-]*} —— 例如 {@code task.assigned}、{@code system.maintenance}。
 *
 * <p>库层同源：{@code ck_notification_template_code_format}
 * 与 {@code ck_notification_workflow_event_format}（{@code V2000}）。
 *
 * <h2>⚠️ 「分类」= 模板码的第一段</h2>
 * <p>{@code notification_preference.category} 的取值就是它（{@code V2000} 的注释：
 * 「用模板码的第一段」）。因此 {@link #category()} 直接返回首段 ——
 * <strong>分类格式的规则只有一份实现</strong>（在 {@link #SEGMENT} 里），
 * {@link PreferenceCategory} 复用它。
 *
 * <h2>⚠️ 为什么用「点分」而不是斜杠</h2>
 * <p>它要能做 <strong>URL 路径变量</strong>（{@code 04-api-contract} §2.4 的
 * {@code PUT /notification-workflows/{eventCode}}）——
 * ⚠️ 含 {@code /} 的取值做不了路径变量（M19 的 {@code ObjectKey} 就因此只能走 query，
 * 见 {@code Nexora_Storage/04-api-contract} §1.2.1）。
 *
 * @param value 模板码
 */
public record TemplateCode(String value) {

    /** 单段形状（{@link #category()} 与 {@link PreferenceCategory} 共用）。 */
    public static final String SEGMENT = "[a-z][a-z0-9-]*";

    /** 完整形状：**至少两段**。 */
    private static final Pattern PATTERN = Pattern.compile("^" + SEGMENT + "(\\." + SEGMENT + ")+$");

    /** 最大长度，与库层 {@code varchar(96)} 一致。 */
    public static final int MAX_LENGTH = 96;

    /**
     * 构造并校验。
     *
     * @param value 模板码
     * @throws NexoraException 为空、超长或形状非法
     */
    public TemplateCode {
        Objects.requireNonNull(value, "模板码不可为空");
        if (value.isBlank()) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_TEMPLATE_CODE_INVALID, "模板码不可为空白");
        }
        if (value.length() > MAX_LENGTH) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_TEMPLATE_CODE_INVALID,
                    "模板码不能超过 " + MAX_LENGTH + " 个字符，实际：" + value.length());
        }
        if (!PATTERN.matcher(value).matches()) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_TEMPLATE_CODE_INVALID,
                    "模板码必须是「模块.事件」形式（每段小写字母开头、只含小写字母/数字/连字符），实际：" + value);
        }
    }

    /**
     * 从可空值构造。
     *
     * @param value 模板码，可为 {@code null}
     * @return 值对象，或 {@code null}
     */
    public static TemplateCode orNull(String value) {
        return value == null ? null : new TemplateCode(value);
    }

    /**
     * 分类（模板码的第一段）。
     *
     * <p>⚠️ 它<strong>必然合法</strong> —— 构造器的正则已经要求每段匹配 {@link #SEGMENT}，
     * 因此这里不需要再校验一次。
     *
     * @return 分类，如 {@code task.assigned} → {@code task}
     */
    public String category() {
        return value.substring(0, value.indexOf('.'));
    }

    /**
     * 所属分类的值对象。
     *
     * @return 分类
     */
    public PreferenceCategory preferenceCategory() {
        return new PreferenceCategory(category());
    }
}

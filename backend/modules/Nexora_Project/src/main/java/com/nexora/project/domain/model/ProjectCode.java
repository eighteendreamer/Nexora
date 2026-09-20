package com.nexora.project.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.project.domain.ProjectErrorCode;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 项目编码。
 *
 * <p>格式 {@code ^[A-Z][A-Z0-9]{1,9}$}：大写字母开头、2–10 位、只含大写字母与数字。
 * 这是给人用的稳定短标识（"NEX-128" 里的 NEX），会出现在工单号、分支名、提交信息里。
 *
 * <p><strong>为什么强制大写且不含分隔符</strong>：编码会被拼进外部系统
 * （Git 分支名、CI 变量名、Jira 风格的工单号）。允许小写或 {@code -} 会让
 * 「同一个项目在不同系统里写法不同」，而这类不一致不会报错，只会让人对不上号。
 *
 * <p><strong>构造即归一 + 校验</strong>：入参先 {@code trim} 再转大写，然后匹配格式。
 * 因此 {@code new ProjectCode(" nex ")} 与 {@code new ProjectCode("NEX")} 是同一个值，
 * 「查重时忘了归一」这类错误在类型层面就消失了。
 *
 * <p><strong>不可变更</strong>：编码一旦被外部系统引用，改名会断链。需要改时新建项目
 * （见 {@code 02-domain-model.md} §2.2）。
 *
 * @param value 归一后的编码
 */
public record ProjectCode(String value) {

    /** 编码格式：大写字母开头，后跟 1–9 位大写字母或数字（总长 2–10）。 */
    private static final Pattern FORMAT = Pattern.compile("^[A-Z][A-Z0-9]{1,9}$");

    /**
     * 构造编码并校验格式。
     *
     * @param value 原始编码（允许首尾空白与小写，会被归一）
     * @throws NexoraException 归一后不匹配 {@code ^[A-Z][A-Z0-9]{1,9}$}
     */
    public ProjectCode {
        String normalized = normalize(value);
        if (normalized == null || !FORMAT.matcher(normalized).matches()) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_CODE_INVALID,
                    "项目编码须匹配 " + FORMAT.pattern() + "，实际：" + value);
        }
        value = normalized;
    }

    /**
     * 归一编码：去首尾空白 + 转大写。
     *
     * <p>{@code ProjectCodePolicy.normalize} 直接委托本方法，保证「归一规则只有一处实现」。
     *
     * @param raw 原始字符串，可为 {@code null}
     * @return 归一后的字符串；入参为 {@code null} 时返回 {@code null}
     */
    public static String normalize(String raw) {
        return raw == null ? null : raw.trim().toUpperCase(Locale.ROOT);
    }
}

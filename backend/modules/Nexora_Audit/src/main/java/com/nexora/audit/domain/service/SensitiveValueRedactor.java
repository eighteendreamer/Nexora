package com.nexora.audit.domain.service;

import java.util.regex.Pattern;

/**
 * 敏感值脱敏（<strong>本模块最重要的领域服务</strong>）。
 *
 * <p>§57 与 AGENTS.md 都要求 Secrets 不写审计明文，已有模块的
 * {@code CommandSupport.audit} 注释也写明「禁止写入密码、散列、密钥或配置值」——
 * <strong>但那是靠人遵守的约定，没有机器强制</strong>。
 * 本模块是落库方，必须做二次防护（不能只靠上游自觉）。
 *
 * <h2>为什么锚定「键值形态」而不是裸关键词（这一节比规则表更重要）</h2>
 *
 * <table border="1">
 *   <caption>判定示例</caption>
 *   <tr><th>写法</th><th>判定</th><th>理由</th></tr>
 *   <tr><td>{@code 重置了用户密码}</td><td>放行</td><td>不含 {@code key=value} 形态，是正常描述</td></tr>
 *   <tr><td>{@code token 刷新失败}</td><td>放行</td><td>同上</td></tr>
 *   <tr><td>{@code password=Abc123!}</td><td>脱敏</td><td>键值形态</td></tr>
 *   <tr><td>{@code vault://smtp-password}</td><td><strong>放行</strong></td><td>§57 明确 {@code vault://} 是<strong>引用</strong>而非明文；
 *       脱掉它反而丢失「改的是哪个密钥」这一信息</td></tr>
 * </table>
 *
 * <p><strong>脱敏的目标是「值」，不是「引用的名字」，也不是「出现过的词」。</strong>
 * 过度脱敏的代价常被低估：detail 被脱成一句 {@code ***} 之后，
 * 审计记录仍在、但<strong>信息量为零</strong>，事后取证只能靠 {@code action} 猜。
 * 这等于用「看起来安全」换掉了「真的有用」。
 *
 * <p>本类无状态且不可实例化：脱敏规则是纯函数，做成实例只会引入
 * 「不同实例的规则会不会不一致」这个不存在的问题。
 */
public final class SensitiveValueRedactor {

    /** 替换标记。刻意保持固定形态，便于幂等与事后统计。 */
    public static final String MASK = "***REDACTED***";

    /** 键值形态：密码 / 令牌 / 密钥类。保留键名，只替换值。 */
    private static final Pattern KEY_VALUE = Pattern.compile(
            "(?i)\\b(password|passwd|pwd|token|access[_-]?token|refresh[_-]?token"
                    + "|api[_-]?key|secret|credential)\\s*([:=])\\s*(\\S+)");

    /**
     * {@code Authorization} 头：<strong>连同认证方案与令牌整段</strong>替换。
     *
     * <p>刻意不与 {@link #KEY_VALUE} 合用：后者的值只吃<strong>一个非空白 token</strong>，
     * 而 {@code Authorization: Bearer <token>} 里那个 token 是<strong>第二个</strong> token。
     * 若交给 {@code KEY_VALUE} 处理，被替换掉的是方案名 {@code Bearer}，
     * 真正的令牌反而原样留在明文里——<strong>而且看起来是「已脱敏」</strong>，
     * 这是本类最危险的一类失效。
     */
    private static final Pattern AUTHORIZATION = Pattern.compile(
            "(?i)\\b(authorization)\\s*([:=])\\s*(?:\\S+\\s+)?\\S+");

    /** 裸 Bearer 令牌（不带 {@code Authorization} 头时）。 */
    private static final Pattern BEARER = Pattern.compile(
            "(?i)\\bbearer\\s+([A-Za-z0-9._~+/=-]{8,})");

    /** JWT：三段式。 */
    private static final Pattern JWT = Pattern.compile(
            "\\beyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\b");

    /** 私钥块。 */
    private static final Pattern PRIVATE_KEY = Pattern.compile(
            "-----BEGIN [A-Z ]*PRIVATE KEY-----[\\s\\S]*?-----END [A-Z ]*PRIVATE KEY-----");

    /** 连接串内嵌凭据：{@code scheme://user:pass@host}。 */
    private static final Pattern CONNECTION_CREDENTIAL = Pattern.compile(
            "(?i)\\b([a-z][a-z0-9+.-]*)://([^:/\\s@]+):([^@/\\s]+)@");

    /** 云厂商访问密钥。 */
    private static final Pattern CLOUD_KEY = Pattern.compile("\\b(AKIA|ASIA)[0-9A-Z]{16}\\b");

    private SensitiveValueRedactor() {
    }

    /**
     * 脱敏结果。
     *
     * @param value    脱敏后的文本
     * @param redacted 是否发生过替换（供安全侧统计「上游在往审计里塞敏感值」）
     */
    public record Result(String value, boolean redacted) {

        /**
         * 未发生替换的结果。
         *
         * @param value 原文
         * @return 结果
         */
        public static Result clean(String value) {
            return new Result(value, false);
        }
    }

    /**
     * 对文本执行脱敏。
     *
     * <p>幂等：对已脱敏文本再次调用不产生 {@code ******REDACTED***} 这类叠加。
     *
     * @param raw 原始文本，可空
     * @return 脱敏结果；{@code raw} 为空时返回空串且 {@code redacted = false}
     */
    public static Result redact(String raw) {
        if (raw == null || raw.isEmpty()) {
            return Result.clean(raw == null ? "" : raw);
        }
        String current = raw;
        // 连接串优先：它会把 user:pass@ 整体吃掉，避免后续规则只替换掉一半
        current = CONNECTION_CREDENTIAL.matcher(current).replaceAll("$1://***:***@");
        current = PRIVATE_KEY.matcher(current).replaceAll(MASK);
        current = AUTHORIZATION.matcher(current).replaceAll("$1$2" + MASK);
        current = KEY_VALUE.matcher(current).replaceAll("$1$2" + MASK);
        current = BEARER.matcher(current).replaceAll("Bearer " + MASK);
        current = JWT.matcher(current).replaceAll(MASK);
        current = CLOUD_KEY.matcher(current).replaceAll(MASK);
        return new Result(current, !current.equals(raw));
    }
}

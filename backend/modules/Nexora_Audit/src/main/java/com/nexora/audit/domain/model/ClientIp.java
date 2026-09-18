package com.nexora.audit.domain.model;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * 客户端 IP（值对象）。
 *
 * <p><strong>为什么不用 {@code java.net.InetAddress} 承载</strong>：
 * {@code InetAddress.getByName(...)} 对非字面量输入会触发 <strong>DNS 解析</strong>。
 * 而 {@code clientIp} 的来源（{@code X-Forwarded-For} / {@code RemoteAddr}）在
 * 反向代理配置错误时可能是任意字符串——把不可信输入交给一个会做网络解析的 API，
 * 等于给攻击者一个「用审计写入触发 DNS 查询」的入口。
 * 这里用严格的正则只接受 <strong>IPv4 / IPv6 字面量</strong>，
 * 非法值一律归为 {@code null}（不写入、不失败，只计数）。
 *
 * <p><strong>非法 IP 为什么不拒绝写入</strong>：审计的第一标准是「不丢」。
 * 一个采集不到 / 采集错的 IP 不该让整条审计消失——它是补充信息，不是主键。
 *
 * @param value IP 字面量
 */
public record ClientIp(String value) {

    /** IPv4：四段 0–255 十进制。 */
    private static final String IPV4_OCTET = "(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)";

    private static final Pattern IPV4 =
            Pattern.compile("^(" + IPV4_OCTET + "\\.){3}" + IPV4_OCTET + "$");

    /**
     * IPv6：完整形式、{@code ::} 压缩形式、以及 IPv4 内嵌形式。
     *
     * <p>刻意写得严格而不是「含冒号即通过」：宽松的校验会把
     * {@code ::1:evil} 这类垃圾写进 {@code inet} 列，而 PostgreSQL 会拒绝它
     * ——那时失败的是整条审计插入，代价远大于在这里多写几行正则。
     */
    private static final Pattern IPV6 = Pattern.compile(
            "^(("
                    + "([0-9a-fA-F]{1,4}:){7}[0-9a-fA-F]{1,4}"
                    + "|([0-9a-fA-F]{1,4}:){1,7}:"
                    + "|([0-9a-fA-F]{1,4}:){1,6}:[0-9a-fA-F]{1,4}"
                    + "|([0-9a-fA-F]{1,4}:){1,5}(:[0-9a-fA-F]{1,4}){1,2}"
                    + "|([0-9a-fA-F]{1,4}:){1,4}(:[0-9a-fA-F]{1,4}){1,3}"
                    + "|([0-9a-fA-F]{1,4}:){1,3}(:[0-9a-fA-F]{1,4}){1,4}"
                    + "|([0-9a-fA-F]{1,4}:){1,2}(:[0-9a-fA-F]{1,4}){1,5}"
                    + "|[0-9a-fA-F]{1,4}:((:[0-9a-fA-F]{1,4}){1,6})"
                    + "|:((:[0-9a-fA-F]{1,4}){1,7}|:)"
                    + "|::(ffff(:0{1,4})?:)?(" + IPV4_OCTET + "\\.){3}" + IPV4_OCTET
                    + "|([0-9a-fA-F]{1,4}:){1,4}:(" + IPV4_OCTET + "\\.){3}" + IPV4_OCTET
                    + "))$");

    /**
     * 构造 IP。
     *
     * @param value IP 字面量
     * @throws IllegalArgumentException 形态非法（只应通过 {@link #parse(String)} 使用）
     */
    public ClientIp {
        if (!isLiteral(value)) {
            throw new IllegalArgumentException("不是合法的 IP 字面量：" + value);
        }
    }

    /**
     * 解析 IP，<strong>不抛异常</strong>。
     *
     * @param raw 原始文本，可空
     * @return 合法 IP；为空或非法时返回空（调用方计数，不失败）
     */
    public static Optional<ClientIp> parse(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String trimmed = raw.trim();
        return isLiteral(trimmed) ? Optional.of(new ClientIp(trimmed)) : Optional.empty();
    }

    private static boolean isLiteral(String raw) {
        return raw != null && (IPV4.matcher(raw).matches() || IPV6.matcher(raw).matches());
    }
}

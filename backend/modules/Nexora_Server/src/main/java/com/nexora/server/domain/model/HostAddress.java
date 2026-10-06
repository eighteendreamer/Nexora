package com.nexora.server.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.server.domain.ServerErrorCode;
import java.util.regex.Pattern;

/**
 * 服务器地址（IPv4 / IPv6 / 域名）。
 *
 * <p>依据 {@code 02-domain-model.md} §2.3 与 D2。
 *
 * <h2>⚠️ D2：本值对象<u>不做 DNS 解析</u></h2>
 * <p>三条理由，逐条都是「为什么不能在构造器里做」：
 * <ol>
 *   <li><strong>构造器里做网络调用会让领域对象的构造可能超时</strong> ——
 *       而「new 一个值对象」在调用方看来是一个纯操作；</li>
 *   <li>会引入 <strong>SSRF</strong> 面：用户填 {@code 169.254.169.254}
 *       （云元数据服务）就能让平台去访问它；</li>
 *   <li><strong>解析结果会变</strong>（今天解析到 A、明天到 B），
 *       而 {@code host} 存的是<strong>用户填的那个串</strong> ——
 *       这反而是<strong>更可预测</strong>的行为。</li>
 * </ol>
 * <p><strong>解析放在连接时由 SSH 库做</strong>（它有超时与错误处理）。
 *
 * <h2>IPv6 的方括号</h2>
 * <p>URL / 命令里 IPv6 字面量必须用方括号（{@code [::1]}）以免与端口分隔符
 * {@code :} 冲突。<strong>本值对象接受带方括号的形式，并原样保存</strong> ——
 * 去掉方括号会让「{@code ::1:22}」的语义变得有歧义（是 IPv6 还是 IPv6 + 端口？）。
 *
 * @param value 地址字符串
 */
public record HostAddress(String value) {

    /** 最长 253 字符（DNS 名称的长度上限）。 */
    private static final int MAX_LENGTH = 253;

    /** 域名：标签用点分隔，每段 1–63 字符，不以 - 开头或结尾。 */
    private static final Pattern HOSTNAME =
            Pattern.compile("^(?=.{1,253}$)([a-zA-Z0-9]([a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?)"
                    + "(\\.([a-zA-Z0-9]([a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?))*$");

    /** IPv4 点分十进制。 */
    private static final Pattern IPV4 =
            Pattern.compile("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$");

    /**
     * 构造并校验。
     *
     * @param value 地址字符串
     * @throws NexoraException 为空 / 过长 / 不是合法的 IPv4 / IPv6 / 域名
     */
    public HostAddress {
        if (value == null || value.isBlank()) {
            throw new NexoraException(ServerErrorCode.SERVER_HOST_INVALID, "服务器地址不能为空");
        }
        String trimmed = value.trim();
        if (trimmed.length() > MAX_LENGTH) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_HOST_INVALID,
                    "服务器地址不能超过 " + MAX_LENGTH + " 个字符");
        }
        if (!isIpv6Literal(trimmed) && !isIpv4Literal(trimmed) && !isHostname(trimmed)) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_HOST_INVALID,
                    "服务器地址不是合法的 IPv4 / IPv6 / 域名：" + trimmed);
        }
        value = trimmed;
    }

    /**
     * 是否是合法域名。
     *
     * <p>⚠️ <strong>最后一段不能是全数字</strong> —— 这条检查是必需的：
     * {@link #HOSTNAME} 的标签模式允许纯数字（{@code web01} 是合法标签），
     * 于是 {@code 999.999.999.999} / {@code 1.2.3} / {@code 01.2.3.4}
     * 这些<strong>写坏的 IP</strong>会被当成「域名」接受。
     *
     * <p>而它们被接受之后，失败发生在<strong>连接时</strong>，
     * 报错是「不可达」—— 看起来像「服务器挂了」而不是「地址填错了」。
     * <strong>本方法把那个失败提前到了构造期。</strong>
     *
     * <p>（这也是标准规则：DNS 的顶级标签不可能是纯数字，
     * 因此「最后一段全数字」一定是写错的 IP。）
     *
     * @param candidate 候选串
     * @return {@code true} 表示是合法域名
     */
    private static boolean isHostname(String candidate) {
        if (!HOSTNAME.matcher(candidate).matches()) {
            return false;
        }
        int lastDot = candidate.lastIndexOf('.');
        String lastLabel = lastDot < 0 ? candidate : candidate.substring(lastDot + 1);
        return !lastLabel.chars().allMatch(Character::isDigit);
    }

    /**
     * 是否是 IP 字面量（而不是域名）。
     *
     * <p>用途：界面上区分「用户填了 IP」与「用户填了域名」，
     * 以及将来的「是否需要 DNS 预检」这类判断。
     *
     * <p>⚠️ <strong>它不触发任何网络调用</strong>（D2）。
     *
     * @return {@code true} 表示是 IPv4 或 IPv6 字面量
     */
    public boolean isLiteral() {
        return isIpv4Literal(value) || isIpv6Literal(value);
    }

    /**
     * 是否是 IPv6 字面量（含方括号）。
     *
     * <p>校验方式：用 {@code InetAddress} 解析并确认结果是 IPv6。
     * <strong>它不查 DNS</strong> —— {@code getByName} 对含冒号的输入
     * 不会做名称解析。
     *
     * @param candidate 候选串
     * @return {@code true} 表示是 IPv6 字面量
     */
    private static boolean isIpv6Literal(String candidate) {
        if (candidate.isEmpty() || candidate.charAt(0) != '[') {
            return false;
        }
        if (candidate.charAt(candidate.length() - 1) != ']') {
            return false;
        }
        String inner = candidate.substring(1, candidate.length() - 1);
        if (!inner.contains(":")) {
            return false;
        }
        try {
            return java.net.InetAddress.getByName(inner) instanceof java.net.Inet6Address;
        } catch (java.net.UnknownHostException ex) {
            return false;
        }
    }

    /**
     * 是否是 IPv4 字面量（**逐段范围校验**，不是只匹配数字）。
     *
     * <p>⚠️ 只匹配 {@code \d{1,3}} 会让 {@code 999.999.999.999} 通过 ——
     * 而它在连接时才会失败，报错是「不可达」，
     * 看起来像「服务器挂了」而不是「地址填错了」。
     *
     * @param candidate 候选串
     * @return {@code true} 表示是合法 IPv4
     */
    private static boolean isIpv4Literal(String candidate) {
        java.util.regex.Matcher matcher = IPV4.matcher(candidate);
        if (!matcher.matches()) {
            return false;
        }
        for (int i = 1; i <= 4; i++) {
            String segment = matcher.group(i);
            // 拒绝前导零（"01" 这类：有的解析器当八进制，有的当十进制）
            if (segment.length() > 1 && segment.charAt(0) == '0') {
                return false;
            }
            if (Integer.parseInt(segment) > 255) {
                return false;
            }
        }
        return true;
    }

    @Override
    public String toString() {
        return value;
    }
}

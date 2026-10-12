package com.nexora.monitor.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.monitor.domain.MonitorErrorCode;
import java.util.Locale;

/**
 * 主机 + 端口形态的探测目标（{@code TCP} / {@code PORT}，{@code 02-domain-model.md} §六）。
 *
 * <p>⚠️ 与 {@link HttpProbeTarget} <strong>刻意分开</strong> ——
 * 见 {@link ProbeTarget} 的说明。
 *
 * @param host 主机名或 IP 字面量
 * @param port 端口（1–65535）
 */
public record SocketProbeTarget(String host, int port) implements ProbeTarget {

    /** 主机名长度上限（DNS 的 253 + 余量；同时与库层 {@code target varchar(512)} 相容）。 */
    public static final int HOST_MAX_LENGTH = 253;

    /** 最小合法端口。 */
    public static final int MIN_PORT = 1;

    /** 最大合法端口。 */
    public static final int MAX_PORT = 65535;

    /**
     * 构造并校验。
     *
     * @throws NexoraException 主机为空 / 超长 / 含空白，或端口越界
     */
    public SocketProbeTarget {
        if (host == null || host.isBlank()) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_PROBE_TARGET_INVALID, "探测主机不可为空");
        }
        host = host.trim();
        if (host.length() > HOST_MAX_LENGTH) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_PROBE_TARGET_INVALID,
                    "探测主机不能超过 " + HOST_MAX_LENGTH + " 个字符");
        }
        // ⚠️ 空白字符会让 DNS 查询出人意料（且 URI/HTTP 客户端的行为各不相同）→ 直接拒。
        for (int i = 0; i < host.length(); i++) {
            if (Character.isWhitespace(host.charAt(i))) {
                throw new NexoraException(
                        MonitorErrorCode.MONITOR_PROBE_TARGET_INVALID,
                        "探测主机不能含空白字符：" + host);
            }
        }
        // ⚠️ 端口范围是「本模块的值对象」的规则，与库层 CHECK 同源 ——
        //    0 与 65536 都是实测被拒的边界（09-test-plan 用例 337）。
        if (port < MIN_PORT || port > MAX_PORT) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_PROBE_TARGET_INVALID,
                    "端口必须在 " + MIN_PORT + " 到 " + MAX_PORT + " 之间，实际：" + port);
        }
    }

    /**
     * 解析 {@code host:port} 形态的目标。
     *
     * <p>⚠️ <strong>按<u>最后一个</u>冒号切</strong>：IPv6 字面量形如
     * {@code ::1} / {@code [::1]}，按第一个冒号切会把主机名切成空串
     * （而那个错误<strong>只在连接时</strong>才暴露）。
     *
     * @param raw 形如 {@code db.internal:5432} 或 {@code [::1]:6379}
     * @return 值对象
     * @throws NexoraException 缺少冒号、主机为空或端口非法
     */
    public static SocketProbeTarget parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_PROBE_TARGET_INVALID, "探测目标不可为空");
        }
        String trimmed = raw.trim();
        int colon = trimmed.lastIndexOf(':');
        if (colon <= 0 || colon == trimmed.length() - 1) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_PROBE_TARGET_INVALID,
                    "该类型的探测目标必须写成 host:port，实际：" + raw);
        }
        String hostPart = stripBrackets(trimmed.substring(0, colon));
        String portPart = trimmed.substring(colon + 1);
        int port;
        try {
            port = Integer.parseInt(portPart);
        } catch (NumberFormatException e) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_PROBE_TARGET_INVALID, "端口不是数字：" + portPart);
        }
        return new SocketProbeTarget(hostPart, port);
    }

    /**
     * 去掉 IPv6 字面量的方括号（{@code [::1]} → {@code ::1}）。
     *
     * <p>⚠️ 方括号是 <strong>URL 的写法</strong>，不是主机名的一部分 ——
     * 带着它去 DNS 解析会失败。
     *
     * @param hostPart 可能带括号的主机部分
     * @return 去括号后的主机
     */
    private static String stripBrackets(String hostPart) {
        if (hostPart.length() >= 2 && hostPart.startsWith("[") && hostPart.endsWith("]")) {
            return hostPart.substring(1, hostPart.length() - 1);
        }
        return hostPart;
    }

    @Override
    public String value() {
        // ⚠️ IPv6 重新加回方括号 —— 否则 "::1:6379" 是歧义的（无法确定哪部分是端口）。
        return host.contains(":")
                ? "[" + host + "]:" + port
                : host + ":" + port;
    }

    /**
     * 归一化后的主机（小写）。
     *
     * <p>⚠️ DNS 主机名<strong>大小写不敏感</strong> —— 归一化是为了让
     * 「同一个目标」在唯一索引上<strong>真的</strong>算同一个
     * （{@code 03-database-design} §4.1 的 {@code uk_probe_target}）。
     *
     * @return 小写主机名
     */
    public String normalizedHost() {
        return host.toLowerCase(Locale.ROOT);
    }
}

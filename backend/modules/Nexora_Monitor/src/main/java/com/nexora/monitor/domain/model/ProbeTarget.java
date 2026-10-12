package com.nexora.monitor.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.monitor.domain.MonitorErrorCode;

/**
 * 探测目标（{@code 02-domain-model.md} §六）。
 *
 * <h2>⚠️⚠️ 「形状相同 ≠ 概念相同」—— 它是<u>两个</u>值对象，不是一个</h2>
 * <p>{@link HttpProbeTarget} 与 {@link SocketProbeTarget} <strong>不合并</strong>
 * （{@code MEMORY.md} 1.8 的判据：<strong>共享形状、不共享名字</strong>）：
 * <ul>
 *   <li>前者校验的是 <strong>URL 语法</strong>（scheme / host / 长度）；</li>
 *   <li>后者校验的是 <strong>主机 + 端口范围</strong>。</li>
 * </ul>
 * 合成一个「字符串 + 一个 kind 字段」会让<strong>两个校验都变成 if</strong>，
 * 而「该走哪条校验」就成了一条<strong>隐式规则</strong>。
 *
 * <p>⚠️ 它是 {@code sealed} —— 加第三种探测类型时<strong>编译期就会报</strong>
 * （所有 {@code switch} 都要求穷举）。
 *
 * <h2>⚠️⚠️ 本接口<u>不</u>负责出站安全</h2>
 * <p>「这个目标解析到的 IP 能不能连」由
 * {@code com.nexora.core.common.net.OutboundAddressPolicy} 判
 * （{@code ROADMAP} §5.5 的 TD-12 上提后的<strong>唯一实现</strong>，{@code 01} D105）。
 * <strong>值对象只判「形状」，不判「安全」</strong> —— 后者需要 DNS，
 * 而 DNS 是有副作用的（且必须<strong>只解析一次</strong>，见 {@code 01} D105）。
 */
public sealed interface ProbeTarget permits HttpProbeTarget, SocketProbeTarget {

    /**
     * 落库的字符串形态（{@code observability.probe.target varchar(512)}）。
     *
     * @return 目标字符串
     */
    String value();

    /**
     * 供 DNS 解析用的主机名或 IP。
     *
     * <p>⚠️ 它是「<strong>解析一次</strong>」那条安全要求的入口 ——
     * 适配器拿到它之后<strong>只解析一次</strong>，并把<strong>全部</strong>解析结果
     * 逐条送 {@code OutboundAddressPolicy.isBlocked}，再<strong>用已校验的那个 IP 连接</strong>。
     *
     * @return 主机名或 IP 字面量
     */
    String host();

    /**
     * 按探测类型解析目标字符串。
     *
     * <p>⚠️ 类型与目标形态<strong>必须一致</strong>：
     * {@link ProbeKind#HTTP} → URL；{@link ProbeKind#TCP} / {@link ProbeKind#PORT} → {@code host:port}。
     * 让「HTTP 探测打 {@code host:port}」或「TCP 探测打 {@code https://…}」通过，
     * 会在<strong>连接时</strong>才炸，而那时的错误<strong>离原因很远</strong>。
     *
     * @param kind 探测类型
     * @param raw  原始目标字符串
     * @return 值对象
     * @throws NexoraException 类型为空，或目标形状非法
     */
    static ProbeTarget parse(ProbeKind kind, String raw) {
        if (kind == null) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_PROBE_TARGET_INVALID, "探测类型不可为空");
        }
        return kind == ProbeKind.HTTP
                ? HttpProbeTarget.of(raw)
                : SocketProbeTarget.parse(raw);
    }
}

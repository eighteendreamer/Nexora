package com.nexora.monitor.domain.port;

import com.nexora.monitor.domain.model.Probe;
import com.nexora.monitor.domain.model.ProbeResult;
import java.time.Instant;

/**
 * 探测传输端口（{@code 01-module-design.md} D105 / D106）。
 *
 * <h2>⚠️⚠️ 失败用<u>返回值</u>表达，<u>不让异常穿出</u></h2>
 * <p>「连不上」<strong>正是探测要测的东西</strong>，它不是异常
 * （{@code MEMORY.md} 4.17）。若用异常表达，编排层要为「值 + 异常」写两条路径，
 * 而它们的<strong>处置完全一样</strong> → 两条路径会漂移，且其中一条迟早漏掉「记账」。
 *
 * <h2>⚠️ 端口只回答「一次探测的<u>结果</u>」</h2>
 * <p>它<strong>不</strong>决定「要不要告警」（那是 {@code AlertRuleEvaluator} 的事），
 * 也<strong>不</strong>决定「要不要落库」（那是编排层的事）——
 * ⚠️ 因此它<strong>不</strong>提供「超时」这类参数：超时是
 * <strong>探测项自己的属性</strong>（{@link Probe#timeoutMillis()}），
 * 端口<strong>不提供「每个调用点都能不同」的参数</strong>（{@code MEMORY.md} 4.17）。
 *
 * <h2>⚠️⚠️ 实现<u>必须</u>过 Core 的出站地址策略</h2>
 * <p>四步缺一不可（{@code 01} D105，{@code ROADMAP} §5.5 的 TD-12 上提后
 * {@code com.nexora.core.common.net} 是<strong>唯一实现</strong>）：
 * <pre>
 * 形状校验（值对象）→ HostResolver.resolve()（**只解析一次**）
 *   → 逐条 OutboundAddressPolicy.isBlocked()（**全部结果**）
 *   → 连接用**已校验的那个 IP**
 * </pre>
 * ⚠️ 目标解析到内网 / 回环时，结果<strong>不是</strong>「探测失败」而是
 * <strong>不出站</strong>（{@code MONITOR_PROBE_TARGET_BLOCKED}）——
 * 「被拒绝」与「探不通」是两件事。
 */
public interface ProbeTransport {

    /**
     * 执行一次探测。
     *
     * <p>⚠️ 它<strong>必须</strong>在 {@code probe.timeoutMillis()} 内返回
     * （用例 355：超时也要在超时内返回，不能挂住调度线程）。
     *
     * @param probe 探测项（提供目标、类型与超时）
     * @param now   本次探测的时刻（由调用方给，便于测试固定时间）
     * @return 探测结果（<strong>成功与失败都走这里</strong>）
     */
    ProbeResult execute(Probe probe, Instant now);
}

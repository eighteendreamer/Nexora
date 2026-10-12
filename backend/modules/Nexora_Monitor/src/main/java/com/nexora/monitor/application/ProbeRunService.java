package com.nexora.monitor.application;

import com.nexora.monitor.domain.model.Probe;
import com.nexora.monitor.domain.model.ProbeResult;
import com.nexora.monitor.domain.port.ProbeTransport;
import com.nexora.monitor.domain.repository.ProbeRepository;
import com.nexora.monitor.domain.repository.ProbeResultRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 探测执行服务（{@code 01-module-design.md} D106）。
 *
 * <h2>⚠️⚠️ 「手动跑一次」与「定时跑」走<u>同一条</u>路径</h2>
 * <p>{@code 04} §3.3 逐字要求：手动探测<strong>也记一条 {@code probe_result}</strong> ——
 * 否则「手动测通了、定时还是失败」会<strong>查不出原因</strong>。
 * 因此 {@link #runOne} 是<strong>唯一</strong>的执行入口，两个调用方共用它。
 *
 * <h2>⚠️ 探测失败<u>不</u>抛异常</h2>
 * <p>「连不上」正是探测要测的东西（{@code MEMORY.md} 4.17）。
 * 本服务<strong>永远正常返回</strong>，把成功 / 失败都记成一条记录。
 *
 * <h2>⚠️ 本服务<u>不</u>判告警</h2>
 * <p>「这次失败要不要告警」是 {@code AlertEvaluationService} 的事 ——
 * 探测只负责<strong>产生事实</strong>。
 */
@Service
public class ProbeRunService {

    private static final Logger LOG = LoggerFactory.getLogger(ProbeRunService.class);

    /** 一轮最多处理多少条探测项（游标分页）。 */
    private static final int SCHEDULE_BATCH = 100;

    /** 一轮最多处理多少批（防一轮跑太久与下一轮重叠）。 */
    private static final int MAX_SCHEDULE_BATCHES = 50;

    /** 一次最多批量查多少个「上次探测时刻」（避免 `IN` 列表过长）。 */
    private static final int LAST_PROBED_CHUNK = 500;

    private final ProbeRepository probeRepository;
    private final ProbeResultRepository resultRepository;
    private final ProbeTransport transport;

    /**
     * 构造。
     *
     * @param probeRepository  探测项仓储
     * @param resultRepository 探测记录仓储
     * @param transport        探测传输端口
     */
    public ProbeRunService(
            ProbeRepository probeRepository,
            ProbeResultRepository resultRepository,
            ProbeTransport transport) {
        this.probeRepository = probeRepository;
        this.resultRepository = resultRepository;
        this.transport = transport;
    }

    /**
     * 执行一次探测并<strong>记录</strong>（手动与定时共用）。
     *
     * @param probe 探测项（<strong>必须已持久化</strong> —— 记录需要它的 id）
     * @param now   本次探测的时刻
     * @return 记录下来的结果（成功或失败）
     */
    public ProbeResult runOne(Probe probe, Instant now) {
        ProbeResult outcome = transport.execute(probe, now);
        // ⚠️ **失败也记一条**（用例 358）：否则「手动测通了、定时还是失败」查不出原因。
        ProbeResult persisted = resultRepository.insert(outcome);
        if (!persisted.success()) {
            // ⚠️ 只记「谁失败了 + 原因码」，不记目标地址（它可能带内网信息）。
            LOG.debug("M12 探测失败：probeId={}, reason={}", probe.id(), persisted.failureReason());
        }
        return persisted;
    }

    /**
     * 跑一轮「到期的」探测。
     *
     * <p>⚠️ 「到期」= <strong>上次探测时刻 + 间隔 ≤ now</strong>，
     * 而<strong>不是</strong>「距上次轮询过了一个间隔」——
     * 后者会让「应用重启后所有探测一起触发」。
     *
     * <p>⚠️ 从未探过的探测项<strong>立即到期</strong>（{@code lastProbedAt} 里没有它）。
     *
     * @param now 本轮时刻
     * @return 实际执行了多少次探测
     */
    public int runDue(Instant now) {
        int executed = 0;
        long cursor = 0L;
        for (int batch = 0; batch < MAX_SCHEDULE_BATCHES; batch++) {
            List<Probe> probes = probeRepository.findScheduleBatch(cursor, SCHEDULE_BATCH);
            if (probes.isEmpty()) {
                break;
            }
            for (Probe probe : probes) {
                if (probe.id() != null) {
                    cursor = Math.max(cursor, probe.id());
                }
            }
            executed += runDueInBatch(probes, now);
        }
        return executed;
    }

    /**
     * 处理一批探测项（批量查「上次探测时刻」，避免 N+1）。
     *
     * @param probes 探测项
     * @param now    本轮时刻
     * @return 执行次数
     */
    private int runDueInBatch(List<Probe> probes, Instant now) {
        List<Long> tenantIds = probes.stream().map(Probe::tenantId).distinct().toList();
        int executed = 0;
        // ⚠️ lastProbedAt 带 tenantId（仓储签名），因此按租户分组查 ——
        //    但**同一租户内一次查完**，不是逐条查。
        for (long tenantId : tenantIds) {
            List<Probe> sameTenant =
                    probes.stream().filter(probe -> probe.tenantId() == tenantId).toList();
            Map<Long, Instant> lastProbed = lastProbedAt(tenantId, sameTenant);
            for (Probe probe : sameTenant) {
                if (isDue(probe, lastProbed.get(probe.id()), now)) {
                    runOne(probe, now);
                    executed++;
                }
            }
        }
        return executed;
    }

    /**
     * 批量取「上次探测时刻」（分块，避免 {@code IN} 列表过长）。
     *
     * @param tenantId 租户
     * @param probes   同租户的探测项
     * @return 探测项 id → 上次探测时刻
     */
    private Map<Long, Instant> lastProbedAt(long tenantId, List<Probe> probes) {
        List<Long> ids = probes.stream()
                .map(Probe::id)
                .filter(java.util.Objects::nonNull)
                .toList();
        Map<Long, Instant> merged = new java.util.HashMap<>();
        for (int from = 0; from < ids.size(); from += LAST_PROBED_CHUNK) {
            int to = Math.min(from + LAST_PROBED_CHUNK, ids.size());
            merged.putAll(resultRepository.lastProbedAt(tenantId, new ArrayList<>(ids.subList(from, to))));
        }
        return merged;
    }

    /**
     * 这条探测项到期了吗。
     *
     * @param probe       探测项
     * @param lastProbed  上次探测时刻（<strong>可为 {@code null}</strong> —— 从未探过）
     * @param now         本轮时刻
     * @return 到期返回 {@code true}
     */
    private static boolean isDue(Probe probe, Instant lastProbed, Instant now) {
        if (lastProbed == null) {
            // ⚠️ 从未探过 → **立即到期**（不是「等一个间隔」）。
            return true;
        }
        return !lastProbed.plusSeconds(probe.intervalSeconds()).isAfter(now);
    }
}

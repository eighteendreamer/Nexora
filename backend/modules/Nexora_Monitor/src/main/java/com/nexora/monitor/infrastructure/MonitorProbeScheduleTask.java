package com.nexora.monitor.infrastructure;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.monitor.application.ProbeRunService;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 探测调度任务（{@code 01-module-design.md} D106）。
 *
 * <h2>⚠️⚠️ 它<u>自己</u>的调度器与线程池，不共用聚合任务</h2>
 * <p>探测是<strong>出站 I/O</strong>（HTTP / TCP），会慢、会挂。
 * 若与聚合任务共用线程，<strong>一个卡住的探测会拖住聚合</strong> ——
 * 症状是「曲线停更」，而根因在探测（{@code 01} D106）。
 *
 * <p>⚠️ 处置：本任务用 <strong>{@code scheduler}</strong> 这个具名调度器
 * （见 {@link MonitorSchedulingConfiguration}）——
 * Spring 默认只有一个单线程调度器，<strong>两个 {@code @Scheduled} 方法会互相阻塞</strong>。
 *
 * <h2>⚠️ 首次延迟 60 秒</h2>
 * <p>比聚合任务更晚 —— 让应用先完成启动（Flyway、权限注册、连接池预热），
 * 且<strong>不要与应用启动竞争出站连接</strong>。
 *
 * <h2>⚠️ 本任务<u>不</u>写审计</h2>
 * <p>与采集 / 聚合同一判据：<strong>高频、无用户动作</strong>。
 * ⚠️ 但 <strong>「手动探测一次」那个端点要写审计</strong> ——
 * 它有用户动作，且「谁让平台去访问了哪个地址」是要留痕的
 * （{@code 04} §2.2 把 {@code probe:manage} 定为高危）。
 */
@Component("monitorProbeScheduleTask")
public class MonitorProbeScheduleTask {

    private static final Logger LOG = LoggerFactory.getLogger(MonitorProbeScheduleTask.class);

    private final ProbeRunService probeRunService;

    /**
     * 构造。
     *
     * @param probeRunService 探测执行服务
     */
    public MonitorProbeScheduleTask(ProbeRunService probeRunService) {
        this.probeRunService = probeRunService;
    }

    /**
     * 跑一轮到期的探测。
     *
     * <p>⚠️ 只捕<strong>可预期的两类</strong>（领域拒绝 / 连接抖动）：失败后
     * <strong>下一轮会照常处理</strong>（「到期」是按<strong>上次探测时刻</strong>算的，
     * 不依赖「这一轮跑过没有」）。
     * ⚠️ 未预期的异常<strong>不吞</strong> —— 让它冒到调度器（Spring 记 ERROR 并
     * <strong>继续调度</strong>），否则真正的问题再也不出现
     * （与 M20 `NotificationDispatchJob.guarded()` 同款；`AGENTS.md`：禁止吞错）。
     */
    @Scheduled(
            scheduler = MonitorSchedulingConfiguration.PROBE_SCHEDULER,
            fixedDelayString = "${nexora.monitor.probe.sweep-interval-seconds:10}000",
            initialDelayString = "60000")
    public void sweep() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        try {
            int executed = probeRunService.runDue(now);
            if (executed > 0) {
                LOG.debug("M12 探测完成一轮：执行 {} 次（{}）", executed, now);
            }
        } catch (NexoraException | DataAccessException e) {
            LOG.warn("M12 探测一轮失败（下一轮会照常处理到期的探测项）：{}", e.getMessage(), e);
        }
    }
}

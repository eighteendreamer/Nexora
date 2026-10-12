package com.nexora.monitor.infrastructure;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.monitor.application.AlertEvaluationService;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 告警求值任务（{@code 01-module-design} D107）。
 *
 * <h2>⚠️ 它用<u>默认</u>调度器（不是探测那个）</h2>
 * <p>求值只读库 + 推进状态机，<strong>不出站</strong> —— 它不会像探测那样挂住，
 * 因此不需要专用线程池（{@code 01} D106 只要求<strong>探测</strong>有）。
 * ⚠️ 但它<strong>会调用投递</strong>（{@code sendByEvent}）——
 * 那是一次<strong>库内</strong>调用（写投递行），不是出站网络调用
 * （真正的出站由 M20 的派发任务做，那个有自己的节奏）。
 *
 * <h2>⚠️ 首次延迟 90 秒</h2>
 * <p>比聚合（45s）与探测（60s）都晚 —— 让<strong>数据先到位</strong>：
 * 求值读的是「最新一份样本」，而它由聚合/采集产生。
 * ⚠️ 顺序反了不会出错（只是第一次求值读到旧数据），但会让启动后的一两分钟
 * 产生<strong>无意义的求值</strong>。
 *
 * <h2>⚠️ 本任务<u>不</u>写审计</h2>
 * <p>与采集 / 聚合 / 定时探测同一判据：<strong>高频、无用户动作</strong>。
 * ⚠️ 但<strong>告警的确认 / 静默要写审计</strong>（那是用户动作）。
 */
@Component("monitorAlertEvaluationTask")
public class MonitorAlertEvaluationTask {

    private static final Logger LOG = LoggerFactory.getLogger(MonitorAlertEvaluationTask.class);

    private final AlertEvaluationService alertEvaluationService;

    /**
     * 构造。
     *
     * @param alertEvaluationService 求值服务
     */
    public MonitorAlertEvaluationTask(AlertEvaluationService alertEvaluationService) {
        this.alertEvaluationService = alertEvaluationService;
    }

    /**
     * 跑一轮求值。
     *
     * <p>⚠️ 只捕<strong>可预期的两类</strong>（领域拒绝 / 连接抖动）：它们失败了
     * <strong>下一轮会重新求值</strong>（求值是无状态的 —— 它读「当前值」与「当前状态」，
     * 不依赖「上一轮跑过没有」）。
     * ⚠️ 未预期的异常<strong>不吞</strong> —— 让它冒到调度器（Spring 记 ERROR 并
     * <strong>继续调度</strong>），否则真正的问题再也不出现
     * （与 M20 `NotificationDispatchJob.guarded()` 同款；`AGENTS.md`：禁止吞错）。
     */
    @Scheduled(
            fixedDelayString = "${nexora.monitor.evaluation.interval-seconds:60}000",
            initialDelayString = "90000")
    public void evaluate() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        try {
            int transitioned = alertEvaluationService.evaluateAll(now);
            if (transitioned > 0) {
                LOG.debug("M12 告警求值完成一轮：{} 条发生了状态迁移（{}）", transitioned, now);
            }
        } catch (NexoraException | DataAccessException e) {
            LOG.warn("M12 告警求值一轮失败（下一轮会重新求值）：{}", e.getMessage(), e);
        }
    }
}

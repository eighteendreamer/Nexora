package com.nexora.log.infrastructure;

import com.nexora.log.application.LogIngestService;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 采集任务（{@code 01} D108）—— <strong>专用调度器</strong>（见
 * {@link LogSchedulingConfiguration}：采集是 SSH 长任务，不能占平台默认调度器）。
 *
 * <h2>⚠️ {@code fixedDelay} 而不是 {@code fixedRate}</h2>
 * <p>与 M10 心跳 / M12 聚合同款：上一轮没结束时<b>不要</b>并发起下一轮。
 *
 * <h2>⚠️ 本任务<u>不</u>写审计</h2>
 * <p>高频、无用户动作（判据与 M10/M12 逐字相同）；而且经 M10 通道的命令本身
 * 是 <strong>{@code SCHEDULER} origin</strong>（M10 侧分级留痕，D101）。
 * 失败写<strong>应用日志</strong>（WARN/ERROR），不进审计。
 */
@Component("logIngestTask")
public class LogIngestTask {

    private static final Logger log = LoggerFactory.getLogger(LogIngestTask.class);

    private final LogIngestService ingestService;

    /**
     * 构造。
     *
     * @param ingestService 采集编排服务
     */
    public LogIngestTask(LogIngestService ingestService) {
        this.ingestService = ingestService;
    }

    /**
     * 跑一轮采集。
     *
     * <p>⚠️ <strong>异常必须在这里兜住</strong>（{@code fixedDelay} 会继续调度，但日志会脏）；
     * 只捕<strong>可预期的两类</strong>，未预期的异常<strong>不吞</strong>（与 M12 同款）。
     */
    @Scheduled(
            scheduler = LogSchedulingConfiguration.INGEST_SCHEDULER,
            fixedDelayString = "${nexora.log.ingest.interval-seconds:60}000",
            initialDelayString = "60000")
    public void ingest() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        try {
            ingestService.ingestOnce(now);
        } catch (com.nexora.core.common.exception.NexoraException
                | org.springframework.dao.DataAccessException ex) {
            log.warn("M13 采集轮失败（下一轮继续）：{}", ex.getMessage(), ex);
        }
    }
}

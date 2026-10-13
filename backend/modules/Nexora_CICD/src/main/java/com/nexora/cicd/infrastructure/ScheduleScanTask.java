package com.nexora.cicd.infrastructure;

import com.nexora.cicd.application.TriggerService;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 定时触发扫描（{@code 01} D108 —— 每分钟一次，专用调度器）。
 *
 * <h2>⚠️ 「停机错过的档期不补跑」（{@code 01} D108 逐字）</h2>
 * <p>只判「**上一分钟**内到期」——平台停机两小时后回来，不会把这两小时的档期一次性补跑
 * （CI 的时间语义是「现在」——补跑一个两小时前的构建通常没有意义）。
 *
 * <h2>⚠️ 容错：只捕可预期的两类</h2>
 * <p>{@code NexoraException | DataAccessException}（领域拒绝 / 连接抖动）——
 * 未预期的异常**不吞**（让它冒到调度器，Spring 记 ERROR 并继续调度——
 * 否则真正的问题再也不出现，照 M10/M13/M17 逐字同款）。
 * 单条 pipeline 的失败在 {@code TriggerService.scanSchedules} 内已逐条隔离。
 */
@Component("ciScheduleScanTask")
public class ScheduleScanTask {

    private static final Logger log = LoggerFactory.getLogger(ScheduleScanTask.class);

    private final TriggerService triggerService;

    /**
     * 构造。
     *
     * @param triggerService 触发服务（扫描分支）
     */
    public ScheduleScanTask(TriggerService triggerService) {
        this.triggerService = triggerService;
    }

    /**
     * 扫描一轮（每分钟；首次延迟 60 秒——排在迁移与权限注册之后）。
     *
     * <p>⚠️ {@code fixedDelay}（上一轮结束后再计时）——扫描会触发写操作，重叠没有意义。
     */
    @Scheduled(
            scheduler = CiSchedulerConfiguration.SCAN_SCHEDULER,
            fixedDelayString = "${nexora.cicd.scan.interval-seconds:60}000",
            initialDelayString = "60000")
    public void scan() {
        try {
            int triggered = triggerService.scanSchedules(Instant.now());
            if (triggered > 0) {
                log.info("定时触发扫描：本轮触发 {} 条流水线", triggered);
            }
        } catch (NexoraException | DataAccessException expected) {
            // 不吞错：WARN 留痕，下一轮自然重试
            log.warn("定时触发扫描失败——下一轮重试：{}", expected.getMessage(), expected);
        }
    }
}

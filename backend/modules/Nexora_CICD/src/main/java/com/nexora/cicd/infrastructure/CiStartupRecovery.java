package com.nexora.cicd.infrastructure;

import com.nexora.cicd.domain.repository.PipelineRunRepository;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * CI 运行启动恢复：应用重启后，上一进程内存中排队的 {@code PENDING} 或执行中的 {@code RUNNING}
 * 任务已失去执行线程；启动时统一收敛为 {@code FAILED}，防止 {@code uk_ci_run_active} 永久锁死流水线。
 */
@Component
public class CiStartupRecovery {

    private static final Logger log = LoggerFactory.getLogger(CiStartupRecovery.class);

    private final PipelineRunRepository runRepository;

    /**
     * 构造。
     *
     * @param runRepository 运行仓储
     */
    public CiStartupRecovery(PipelineRunRepository runRepository) {
        this.runRepository = runRepository;
    }

    /** 应用就绪后清理进程重启遗留的活跃运行记录。 */
    @EventListener(ApplicationReadyEvent.class)
    public void recoverOrphanedRuns() {
        int recovered = runRepository.failOrphanedActive(Instant.now());
        if (recovered > 0) {
            log.warn("CI 启动恢复：已将 {} 条重启中断的活跃运行标记为 FAILED", recovered);
        }
    }
}

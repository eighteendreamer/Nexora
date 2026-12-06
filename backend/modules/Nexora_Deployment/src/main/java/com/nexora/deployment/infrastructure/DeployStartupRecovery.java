package com.nexora.deployment.infrastructure;

import com.nexora.deployment.domain.repository.DeploymentReleaseRepository;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 部署执行启动恢复：应用重启后，上一进程内存中正在跑的部署线程已终止，
 * 若不把残留的 {@code RUNNING} 发布单收敛为 {@code FAILED}，部分唯一索引
 * {@code uk_deployment_release_active} 会永久阻塞该目标后续的所有发布。
 */
@Component
public class DeployStartupRecovery {

    private static final Logger log = LoggerFactory.getLogger(DeployStartupRecovery.class);

    private final DeploymentReleaseRepository releaseRepository;

    /**
     * 构造。
     *
     * @param releaseRepository 发布单仓储
     */
    public DeployStartupRecovery(DeploymentReleaseRepository releaseRepository) {
        this.releaseRepository = releaseRepository;
    }

    /** 应用就绪后清理进程崩溃/重启遗留的僵尸 {@code RUNNING} 发布单。 */
    @EventListener(ApplicationReadyEvent.class)
    public void recoverOrphanedReleases() {
        int recovered = releaseRepository.failOrphanedRunning(Instant.now());
        if (recovered > 0) {
            log.warn("部署启动恢复：已将 {} 条重启中断的 RUNNING 发布单标记为 FAILED", recovered);
        }
    }
}

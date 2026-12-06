package com.nexora.log.infrastructure;

import com.nexora.log.application.LogEvaluationService;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 评估任务（{@code 01} D108）—— <strong>专用调度器</strong>（见
 * {@link LogSchedulingConfiguration}：评估是 Loki 聚合查询，会慢，不能拖住采集）。
 *
 * <p>⚠️ 不写审计（与采集同款：高频、无用户动作）。
 * <p>⚠️ 评估周期 = 规则窗口的下限（60s）—— 更密的评估没有意义
 * （{@code windowSeconds ≥ 60}，{@code 02} §5.2 不变式 4）。
 */
@Component("logEvaluationTask")
public class LogEvaluationTask {

    private static final Logger log = LoggerFactory.getLogger(LogEvaluationTask.class);

    private final LogEvaluationService evaluationService;

    /**
     * 构造。
     *
     * @param evaluationService 评估服务
     */
    public LogEvaluationTask(LogEvaluationService evaluationService) {
        this.evaluationService = evaluationService;
    }

    /**
     * 跑一轮评估。
     */
    @Scheduled(
            scheduler = LogSchedulingConfiguration.EVALUATION_SCHEDULER,
            fixedDelayString = "${nexora.log.evaluation.interval-seconds:60}000",
            initialDelayString = "90000")
    public void evaluate() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        try {
            evaluationService.evaluateOnce(now);
        } catch (com.nexora.core.common.exception.NexoraException
                | org.springframework.dao.DataAccessException ex) {
            log.warn("M13 评估轮失败（下一轮继续）：{}", ex.getMessage(), ex);
        }
    }
}

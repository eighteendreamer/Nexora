package com.nexora.log.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.log.domain.LogErrorCode;
import com.nexora.log.domain.model.LogAlert;
import com.nexora.log.domain.model.LogRule;
import com.nexora.log.domain.model.LogSource;
import com.nexora.log.domain.repository.LogAlertRepository;
import com.nexora.log.domain.repository.LogRuleRepository;
import com.nexora.log.domain.repository.LogSourceRepository;
import org.springframework.stereotype.Component;

/**
 * 日志模块写操作的公共动作载体 —— 照 M10 的 {@code ServerWriteSupport} /
 * M12 的 {@code MonitorWriteSupport}。
 *
 * <h2>⚠️ 乐观锁冲突只有一处翻译</h2>
 * <p>仓储的 {@code updateWithVersion} 空返回 → {@link #concurrent()}（409
 * {@code LOG_VERSION_CONFLICT}）——避免「有的服务翻成 409、有的当成 404」。
 *
 * <h2>⚠️ 本模块<b>没有</b>领域事件（发 0 个 —— {@code 06} 事件契约）</h2>
 * <p>因此这里只有「持久化 + 审计」，<strong>没有 {@code publish}</strong> ——
 * 与 M10/M12 的 {@code WriteSupport} 刻意不同（它们各要发事件）。
 * 订阅方逐条核过，一个都不成立（发一个没人听的事件会固定一个没有需求的方向）。
 */
@Component("logWriteSupport")
public class LogWriteSupport {

    /** 审计资源类型（审计检索与合规核对的主维度）。 */
    public static final String RESOURCE_TYPE = "log";

    private final LogSourceRepository sourceRepository;
    private final LogRuleRepository ruleRepository;
    private final LogAlertRepository alertRepository;
    private final AuditEventPublisher auditPublisher;

    /**
     * 构造。
     *
     * @param sourceRepository 源仓储
     * @param ruleRepository   规则仓储
     * @param alertRepository  告警仓储
     * @param auditPublisher   审计发布器
     */
    public LogWriteSupport(
            LogSourceRepository sourceRepository,
            LogRuleRepository ruleRepository,
            LogAlertRepository alertRepository,
            AuditEventPublisher auditPublisher) {
        this.sourceRepository = sourceRepository;
        this.ruleRepository = ruleRepository;
        this.alertRepository = alertRepository;
        this.auditPublisher = auditPublisher;
    }

    /**
     * 乐观锁更新源。
     *
     * @param source 源（{@code version} = 期望旧版本）
     * @return 落库后的源
     * @throws NexoraException 版本冲突（409）
     */
    public LogSource updateSource(LogSource source) {
        return sourceRepository.updateWithVersion(source).orElseThrow(LogWriteSupport::concurrent);
    }

    /**
     * 乐观锁更新规则。
     *
     * @param rule 规则（{@code version} = 期望旧版本）
     * @return 落库后的规则
     * @throws NexoraException 版本冲突（409）
     */
    public LogRule updateRule(LogRule rule) {
        return ruleRepository.updateWithVersion(rule).orElseThrow(LogWriteSupport::concurrent);
    }

    /**
     * 乐观锁更新告警（评估轮）。
     *
     * <p>⚠️ 冲突**不抛**（返回空）：单实例下冲突只来自「用户恰好同时在动同一行」——
     * 而用户**改不了**告警行（无行级动作）；评估轮跳过本轮、下一轮重来即可。
     *
     * @param alert 告警（{@code version} = 期望旧版本）
     * @return 落库后的告警；冲突时为空
     */
    public java.util.Optional<LogAlert> tryUpdateAlert(LogAlert alert) {
        return alertRepository.updateWithVersion(alert);
    }

    /**
     * 写一条审计。
     *
     * @param resourceId 资源标识（源 / 规则的 id）
     * @param action     审计动作名
     * @param highRisk   是否高危
     * @param detail     明细（**不得含日志正文等敏感内容**）
     */
    public void audit(long resourceId, String action, boolean highRisk, String detail) {
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, action, String.valueOf(resourceId), highRisk, detail);
    }

    /**
     * 乐观锁冲突异常（409）。
     *
     * @return 异常
     */
    public static NexoraException concurrent() {
        return new NexoraException(
                LogErrorCode.LOG_VERSION_CONFLICT, "记录已被他人修改，请刷新后重试");
    }
}

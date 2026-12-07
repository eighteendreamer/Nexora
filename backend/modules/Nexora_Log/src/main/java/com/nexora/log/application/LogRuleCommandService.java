package com.nexora.log.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import com.nexora.log.application.command.SaveLogRuleCommand;
import com.nexora.log.domain.LogErrorCode;
import com.nexora.log.domain.model.LogRule;
import com.nexora.log.domain.repository.LogAlertRepository;
import com.nexora.log.domain.repository.LogRuleRepository;
import com.nexora.log.domain.repository.LogSourceRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 日志规则写操作与读列表（{@code 04} §2.3 的端点 6/7/8）。
 *
 * <h2>⚠️ 规则必须指向<u>存在</u>的源</h2>
 * <p>库层是软引用（不建外键 —— 与 V1200 同约定），因此这条由<strong>服务层</strong>把关：
 * 指向不存在的源会让评估永远查到 0 命中 —— 那不是「安静」，是<strong>假装在盯着</strong>。
 */
@Component("logRuleCommandService")
public class LogRuleCommandService {

    /** 每页上限。 */
    public static final int MAX_PAGE_SIZE = 100;

    private final LogRuleRepository ruleRepository;
    private final LogAlertRepository alertRepository;
    private final LogSourceRepository sourceRepository;
    private final LogWriteSupport writeSupport;

    /**
     * 构造。
     *
     * @param ruleRepository   规则仓储
     * @param alertRepository  告警仓储
     * @param sourceRepository 源仓储（存在性校验）
     * @param writeSupport     写支持
     */
    public LogRuleCommandService(
            LogRuleRepository ruleRepository,
            LogAlertRepository alertRepository,
            LogSourceRepository sourceRepository,
            LogWriteSupport writeSupport) {
        this.ruleRepository = ruleRepository;
        this.alertRepository = alertRepository;
        this.sourceRepository = sourceRepository;
        this.writeSupport = writeSupport;
    }

    /**
     * 新建规则（高危 —— 静默改变告警行为）。
     *
     * @param tenantId 租户标识
     * @param command  命令
     * @param operator 操作人
     * @param now      当前时刻
     * @return 落库后的规则
     */
    public LogRule create(long tenantId, SaveLogRuleCommand command, String operator, Instant now) {
        TenantContext.requireBusinessId(tenantId);
        // ⚠️ 高危动作：缺 confirmed → 428（静默改变告警行为）。
        CommandSupport.requireConfirmed(command.confirmed(), "新建日志规则（会静默改变告警行为）");
        if (command.sourceId() == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "必须指定日志源");
        }
        if (command.conditionKind() == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "必须指定条件类型");
        }
        requireSourceExists(tenantId, command.sourceId());
        LogRule rule = new LogRule(
                tenantId, command.name(), command.sourceId(), command.conditionKind(),
                command.pattern(),
                command.windowSeconds() == null ? 300 : command.windowSeconds(),
                command.threshold() == null ? 1 : command.threshold(),
                command.severity() == null ? com.nexora.log.domain.model.AlertSeverity.WARNING
                        : command.severity(),
                command.silenceMinutes() == null ? 0 : command.silenceMinutes(),
                command.channels(), operator, now);
        if (Boolean.FALSE.equals(command.enabled())) {
            rule.update(
                    rule.name(), rule.conditionKind(), rule.pattern(), rule.windowSeconds(),
                    rule.threshold(), rule.severity(), rule.silenceMinutes(),
                    rule.channels(), false, operator, now);
        }
        LogRule saved = ruleRepository.insert(rule);
        writeSupport.audit(saved.id(), "log.rule.create", true,
                "创建日志规则「" + saved.name() + "」（源 " + saved.sourceId() + "，"
                        + saved.conditionKind() + "）");
        return saved;
    }

    /**
     * 修改规则。
     *
     * @param tenantId 租户标识
     * @param ruleId   规则标识
     * @param command  命令
     * @param operator 操作人
     * @param now      当前时刻
     * @return 落库后的规则
     */
    public LogRule update(long tenantId, long ruleId, SaveLogRuleCommand command, String operator,
            Instant now) {
        CommandSupport.requireConfirmed(command.confirmed(), "修改日志规则（会静默改变告警行为）");
        LogRule rule = ruleRepository.findById(tenantId, ruleId)
                .orElseThrow(() -> new NexoraException(
                        LogErrorCode.LOG_RULE_NOT_FOUND, "日志规则不存在：" + ruleId));
        if (command.version() == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "缺少版本号（乐观锁需要它）");
        }
        if (command.version() != rule.version()) {
            throw LogWriteSupport.concurrent();
        }
        rule.update(
                command.name(), command.conditionKind(), command.pattern(), command.windowSeconds(),
                command.threshold(), command.severity(), command.silenceMinutes(),
                command.channels(), command.enabled(), operator, now);
        LogRule saved = writeSupport.updateRule(rule);
        writeSupport.audit(ruleId, "log.rule.update", true,
                "修改日志规则「" + saved.name() + "」（启用：" + saved.enabled() + "）");
        return saved;
    }

    /**
     * 规则列表（每行**联告警状态** —— 「这条规则现在响没响」是页面的核心信息）。
     *
     * @param tenantId 租户标识
     * @param page     页码（从 1 开始）
     * @param pageSize 每页条数
     * @return 页（记录 = 规则 + 可空告警 + 源名）
     */
    public RulePage page(long tenantId, int page, int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = Math.max(1, Math.min(MAX_PAGE_SIZE, pageSize));
        List<LogRule> rules = ruleRepository.findPage(
                tenantId, (safePage - 1) * safeSize, safeSize);
        long total = ruleRepository.count(tenantId);

        List<Long> ruleIds = rules.stream().map(LogRule::id).toList();
        Map<Long, com.nexora.log.domain.model.LogAlert> alerts =
                alertRepository.findByRuleIds(tenantId, ruleIds);
        java.util.Set<Long> sourceIds = new java.util.LinkedHashSet<>();
        rules.forEach(rule -> sourceIds.add(rule.sourceId()));
        Map<Long, com.nexora.log.domain.model.LogSource> sources =
                sourceRepository.findByIds(tenantId, sourceIds);

        List<RuleView> records = rules.stream()
                .map(rule -> new RuleView(
                        rule, alerts.get(rule.id()),
                        sources.get(rule.sourceId()) == null
                                ? null : sources.get(rule.sourceId()).name()))
                .toList();
        return new RulePage(records, safePage, safeSize, total);
    }

    /**
     * 一行（规则 + 告警状态 + 源名）。
     *
     * @param rule       规则
     * @param alert      告警状态（**可空 = 从未触发**；已恢复是 RESOLVED —— 三者必须分得开）
     * @param sourceName 源名（可空 = 源已被删？—— v1 源只停用不删，正常不会缺）
     */
    public record RuleView(
            LogRule rule, com.nexora.log.domain.model.LogAlert alert, String sourceName) {
    }

    /**
     * 一页。
     *
     * @param records  记录
     * @param page     页码
     * @param pageSize 每页条数
     * @param total    总数
     */
    public record RulePage(List<RuleView> records, int page, int pageSize, long total) {
    }

    /**
     * 校验源存在（不存在 → 404 {@code LOG_SOURCE_NOT_FOUND}）。
     *
     * @param tenantId 租户标识
     * @param sourceId 源标识
     */
    private void requireSourceExists(long tenantId, long sourceId) {
        if (sourceRepository.findById(tenantId, sourceId).isEmpty()) {
            throw new NexoraException(
                    LogErrorCode.LOG_SOURCE_NOT_FOUND, "规则指向的日志源不存在：" + sourceId);
        }
    }
}

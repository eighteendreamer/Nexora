package com.nexora.log.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.log.domain.model.LogAlert;
import com.nexora.log.domain.model.LogRule;
import com.nexora.log.domain.port.LogAlertNotifierPort;
import com.nexora.log.domain.port.RuleHitCountPort;
import com.nexora.log.domain.repository.LogAlertRepository;
import com.nexora.log.domain.repository.LogRuleRepository;
import com.nexora.log.domain.service.LogRuleEvaluator;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 规则评估（一轮）：<strong>逐规则查命中数 → 决定动作 → 推进状态 → 投递</strong>。
 *
 * <h2>⚠️ 单规则失败<u>不连坐</u>整轮</h2>
 * <p>Loki 查询按规则独立 try/catch（{@code EvaluationQueryException | NexoraException}）——
 * 典型失败源是 <strong>RE2 与 Java 正则的语法差</strong>（lookaround 等），
 * 一条坏规则不该让其余规则停止评估（{@code LogRule} 已登记该边界）。
 *
 * <h2>⚠️ 先推进状态、后投递；投递失败<u>不回滚</u></h2>
 * <p>状态是<strong>事实</strong>，通知是<strong>投递</strong>；{@code lastNotifiedAt}
 * 在<strong>投递成功后</strong>才落 —— 失败时保持旧值，下一轮据它重试
 * （{@code LogRuleEvaluator.shouldRenotify} 的 {@code last == null} 分支）。
 * {@code NO_WORKFLOW}（M20 工作流没配）记 <strong>WARN</strong> —— 可观察的失败信号。
 */
@Component("logEvaluationService")
public class LogEvaluationService {

    private static final Logger log = LoggerFactory.getLogger(LogEvaluationService.class);

    private final LogRuleRepository ruleRepository;
    private final LogAlertRepository alertRepository;
    private final RuleHitCountPort hitCountPort;
    private final LogAlertNotifierPort notifierPort;
    private final LogWriteSupport writeSupport;

    /**
     * 构造。
     *
     * @param ruleRepository  规则仓储
     * @param alertRepository 告警仓储
     * @param hitCountPort    命中数端口（Loki）
     * @param notifierPort    投递端口（M20）
     * @param writeSupport    写支持
     */
    public LogEvaluationService(
            LogRuleRepository ruleRepository,
            LogAlertRepository alertRepository,
            RuleHitCountPort hitCountPort,
            LogAlertNotifierPort notifierPort,
            LogWriteSupport writeSupport) {
        this.ruleRepository = ruleRepository;
        this.alertRepository = alertRepository;
        this.hitCountPort = hitCountPort;
        this.notifierPort = notifierPort;
        this.writeSupport = writeSupport;
    }

    /**
     * 跑一轮评估。
     *
     * @param now 本轮时刻
     */
    public void evaluateOnce(Instant now) {
        List<LogRule> rules = ruleRepository.findAllEnabled();
        if (rules.isEmpty()) {
            return;
        }
        Map<Long, List<LogRule>> byTenant = new LinkedHashMap<>();
        for (LogRule rule : rules) {
            byTenant.computeIfAbsent(rule.tenantId(), key -> new ArrayList<>()).add(rule);
        }
        for (Map.Entry<Long, List<LogRule>> entry : byTenant.entrySet()) {
            long tenantId = entry.getKey();
            List<Long> ruleIds = entry.getValue().stream().map(LogRule::id).toList();
            Map<Long, LogAlert> alerts = alertRepository.findByRuleIds(tenantId, ruleIds);
            for (LogRule rule : entry.getValue()) {
                evaluateOne(rule, alerts.get(rule.id()), now);
            }
        }
    }

    /**
     * 评估一条规则（独立容错）。
     *
     * @param rule    规则
     * @param current 当前告警行（可空）
     * @param now     当前时刻
     */
    private void evaluateOne(LogRule rule, LogAlert current, Instant now) {
        long hitCount;
        try {
            hitCount = hitCountPort.countHits(rule.tenantId(), rule, now);
        } catch (RuleHitCountPort.EvaluationQueryException | NexoraException ex) {
            // ⚠️ 单条规则的查询失败：记 WARN + 跳过本轮 —— 不连坐（典型：RE2 语法差）。
            log.warn("M13 评估：规则 {} 的命中数查询失败（本轮跳过）：{}", rule.id(), ex.getMessage());
            return;
        }
        int hits = (int) Math.min(Integer.MAX_VALUE, Math.max(0L, hitCount));
        LogRuleEvaluator.Action action = LogRuleEvaluator.decide(rule, current, hits, now);
        switch (action) {
            case FIRE -> {
                LogAlert created = new LogAlert(rule.tenantId(), rule.id(), hits, now);
                LogAlert saved = alertRepository.insert(created);
                notifyQuietly(rule, saved, LogAlertNotifierPort.EventKind.FIRED, now);
            }
            case REFIRE -> {
                current.enterFiring(hits, now);
                writeSupport.tryUpdateAlert(current)
                        .ifPresent(saved -> notifyQuietly(
                                rule, saved, LogAlertNotifierPort.EventKind.FIRED, now));
            }
            case NOTIFY_AGAIN -> {
                current.refreshHitCount(hits, now);
                writeSupport.tryUpdateAlert(current)
                        .ifPresent(saved -> notifyQuietly(
                                rule, saved, LogAlertNotifierPort.EventKind.FIRED, now));
            }
            case RESOLVE -> {
                current.resolve(hits, now);
                writeSupport.tryUpdateAlert(current)
                        .ifPresent(saved -> notifyQuietly(
                                rule, saved, LogAlertNotifierPort.EventKind.RESOLVED, now));
            }
            case NONE -> {
                if (current != null && current.hitCount() != hits) {
                    current.refreshHitCount(hits, now);
                    writeSupport.tryUpdateAlert(current);
                }
            }
            default -> { }
        }
    }

    /**
     * 投递（**先状态后投递**；成功才落 {@code lastNotifiedAt}）。
     *
     * @param rule  规则
     * @param alert 告警（**已是新状态**）
     * @param kind  事件类型
     * @param now   当前时刻
     */
    private void notifyQuietly(
            LogRule rule, LogAlert alert, LogAlertNotifierPort.EventKind kind, Instant now) {
        LogAlertNotifierPort.NotifyOutcome outcome = notifierPort.notify(rule, alert, kind, now);
        if (!outcome.delivered()) {
            // ⚠️ 投递失败**不回滚状态**；lastNotifiedAt 不落 → 下一轮重试。
            log.warn("M13 评估：规则 {} 的 {} 通知投递失败（{}）——状态保持，下轮重试",
                    rule.id(), kind, outcome.failureKind());
            return;
        }
        alert.markNotified(now);
        writeSupport.tryUpdateAlert(alert);
    }
}

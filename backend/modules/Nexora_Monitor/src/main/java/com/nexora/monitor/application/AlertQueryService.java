package com.nexora.monitor.application;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.tenant.TenantContext;
import com.nexora.monitor.domain.model.Alert;
import com.nexora.monitor.domain.model.AlertRule;
import com.nexora.monitor.domain.model.AlertSeverity;
import com.nexora.monitor.domain.model.AlertState;
import com.nexora.monitor.domain.repository.AlertRepository;
import com.nexora.monitor.domain.repository.AlertRuleRepository;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * 告警查询服务（{@code 04-api-contract} §2.4 端点 10）。
 *
 * <h2>⚠️ 级别在<u>规则</u>表上 —— 因此要批量取规则，不能逐条查</h2>
 * <p>告警列表要显示规则的<strong>名字与级别</strong>，而 {@code severity} 是
 * {@link AlertRule} 的属性。逐条查会让「一页 20 条」变成 21 次查询 →
 * 用 {@code findByIds} <strong>一次取完</strong>。
 */
@Service
public class AlertQueryService {

    private final AlertRepository alertRepository;
    private final AlertRuleRepository ruleRepository;

    /**
     * 构造。
     *
     * @param alertRepository 告警仓储
     * @param ruleRepository  规则仓储
     */
    public AlertQueryService(
            AlertRepository alertRepository, AlertRuleRepository ruleRepository) {
        this.alertRepository = alertRepository;
        this.ruleRepository = ruleRepository;
    }

    /**
     * 分页列出本租户的告警。
     *
     * @param state    状态过滤，可为 {@code null}
     * @param severity 级别过滤，可为 {@code null}
     * @param page     页码（从 1 开始）
     * @param pageSize 每页条数
     * @return 分页结果（<strong>带规则名与级别</strong>）
     */
    public PageSlice<AlertWithRule> list(
            AlertState state, AlertSeverity severity, int page, int pageSize) {
        long tenantId = TenantContext.requireId();
        int offset = Math.max(0, page - 1) * pageSize;
        List<Alert> alerts =
                alertRepository.findPage(tenantId, state, severity, offset, pageSize);
        // ⚠️ 一次批量取规则（避免 N+1）—— 空列表时不发 `IN ()`。
        Map<Long, AlertRule> rules = ruleRepository.findByIds(
                tenantId, alerts.stream().map(Alert::ruleId).distinct().toList());
        List<AlertWithRule> views = alerts.stream()
                .map(alert -> new AlertWithRule(alert, rules.get(alert.ruleId())))
                .toList();
        return new PageSlice<>(
                views, alertRepository.countByTenant(tenantId, state, severity), page, pageSize);
    }

    /**
     * 告警 + 它的规则。
     *
     * <p>⚠️ {@code rule} <strong>可能为 {@code null}</strong> —— 规则被停用或删除后，
     * 历史告警仍会指向它。调用方必须处理这种情况（显示「规则已不存在」而不是 NPE）。
     *
     * @param alert 告警
     * @param rule  规则，可为 {@code null}
     */
    public record AlertWithRule(Alert alert, AlertRule rule) {
    }
}

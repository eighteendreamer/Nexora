package com.nexora.monitor.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.tenant.TenantContext;
import com.nexora.monitor.application.command.SaveAlertRuleCommand;
import com.nexora.monitor.domain.MonitorErrorCode;
import com.nexora.monitor.domain.model.AlertRule;
import com.nexora.monitor.domain.repository.AlertRuleRepository;
import java.time.Instant;
import org.springframework.stereotype.Service;

/**
 * 告警规则命令服务（{@code 04-api-contract} §2.5 端点 14 + {@code PATCH}）。
 *
 * <h2>⚠️⚠️ 它是<u>高危</u>：改一条规则会<strong>静默改变告警行为</strong></h2>
 * <p>「以为它在盯着」而实际没有，是<strong>最坏的一类错误</strong> ——
 * 它<strong>不报错</strong>，只在真正出事时才发现没人被通知
 * （{@code 05-permission-matrix} §1.3）。
 *
 * <h2>⚠️ 规则名唯一靠<u>库层</u>唯一索引，预检只为给 409</h2>
 * <p>预检与插入之间有竞态 —— 真正的防线是 {@code uk_rule_name}。
 */
@Service
public class AlertRuleCommandService {

    private final AlertRuleRepository ruleRepository;
    private final MonitorWriteSupport writeSupport;
    private final CurrentOperatorResolver operatorResolver;

    /**
     * 构造。
     *
     * @param ruleRepository   规则仓储
     * @param writeSupport     审计载体
     * @param operatorResolver 当前操作人解析器（Core）
     */
    public AlertRuleCommandService(
            AlertRuleRepository ruleRepository,
            MonitorWriteSupport writeSupport,
            CurrentOperatorResolver operatorResolver) {
        this.ruleRepository = ruleRepository;
        this.writeSupport = writeSupport;
        this.operatorResolver = operatorResolver;
    }

    /**
     * 新建规则（端点 14，<strong>高危</strong>）。
     *
     * @param command 命令
     * @return 新建的规则
     * @throws NexoraException 缺二次确认（428）／名字重复（409）／不变式不成立（400）
     */
    public AlertRule create(SaveAlertRuleCommand command) {
        CommandSupport.requireConfirmed(command.confirmed(), "新建告警规则（会改变告警行为）");
        long tenantId = TenantContext.requireBusinessId(TenantContext.requireId());
        if (ruleRepository.existsName(tenantId, command.name(), null)) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_RULE_NAME_DUPLICATE, "规则名已存在：" + command.name());
        }
        // ⚠️ 按来源调**各自**的公开构造器，而不是那个「全字段」的构造器 ——
        //    后者是 `private`（刻意的：它让「METRIC 却带 probeId」这种调用
        //    **在编译期就写不出来**，而不是等到运行期被不变式拒掉）。
        String operator = operatorResolver.resolve();
        Instant now = Instant.now();
        AlertRule rule = command.source() == com.nexora.monitor.domain.model.AlertSource.METRIC
                ? new AlertRule(
                        tenantId,
                        command.name(),
                        command.metricKind(),
                        command.comparator(),
                        command.threshold(),
                        command.serverId(),
                        command.runbookUrl(),
                        command.consecutiveBreaches(),
                        command.severity(),
                        command.silenceMinutes(),
                        command.channels(),
                        operator,
                        now)
                : new AlertRule(
                        tenantId,
                        command.name(),
                        command.probeId(),
                        command.runbookUrl(),
                        command.consecutiveBreaches(),
                        command.severity(),
                        command.silenceMinutes(),
                        command.channels(),
                        operator,
                        now);
        if (Boolean.FALSE.equals(command.enabled())) {
            rule.disable(operator, now);
        }
        AlertRule saved = ruleRepository.insert(rule);
        writeSupport.audit(
                saved.id(),
                MonitorWriteSupport.ACTION_RULE_CHANGE,
                true,
                "create name=" + saved.name() + "; source=" + saved.source()
                        + "; severity=" + saved.severity());
        return saved;
    }

    /**
     * 修改规则（{@code PATCH}，<strong>高危</strong>）。
     *
     * <p>⚠️ <strong>{@code source} 不可变</strong> —— 换来源等于换一条规则
     * （{@code METRIC} 与 {@code PROBE} 的条件字段<strong>完全不同</strong>）。
     *
     * <p>⚠️ {@code enabled} 为 {@code null} 表示「不改」——
     * 把它当成 {@code false} 会让<strong>编辑一次规则就把它停用</strong>，
     * 而<strong>告警静默地不再触发</strong>（{@code MEMORY.md} 2.14）。
     *
     * @param id      规则标识
     * @param command 命令
     * @return 更新后的规则
     * @throws NexoraException 缺二次确认（428）／不存在（404）／名字重复（409）／版本冲突（409）
     */
    public AlertRule update(long id, SaveAlertRuleCommand command) {
        CommandSupport.requireConfirmed(command.confirmed(), "修改告警规则（会改变告警行为）");
        long tenantId = TenantContext.requireId();
        AlertRule rule = ruleRepository
                .findById(tenantId, id)
                .orElseThrow(() -> new NexoraException(
                        MonitorErrorCode.MONITOR_RULE_NOT_FOUND, "告警规则不存在：" + id));
        // ⚠️ `AlertRule.version()` 返回**基本类型 long** —— 比较前先判 null。
        if (command.version() == null || command.version() != rule.version()) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_VERSION_CONFLICT, "规则已被他人修改，请刷新后重试");
        }
        if (ruleRepository.existsName(tenantId, command.name(), id)) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_RULE_NAME_DUPLICATE, "规则名已存在：" + command.name());
        }
        String operator = operatorResolver.resolve();
        Instant now = Instant.now();
        rule.update(
                command.name(),
                command.metricKind(),
                command.comparator(),
                command.threshold(),
                command.probeId(),
                command.serverId(),
                command.runbookUrl(),
                command.consecutiveBreaches(),
                command.severity(),
                command.silenceMinutes(),
                command.channels(),
                operator,
                now);
        if (command.enabled() != null) {
            if (command.enabled()) {
                rule.enable(operator, now);
            } else {
                rule.disable(operator, now);
            }
        }
        AlertRule saved = ruleRepository
                .updateWithVersion(rule)
                .orElseThrow(() -> new NexoraException(
                        MonitorErrorCode.MONITOR_VERSION_CONFLICT, "规则已被他人修改，请刷新后重试"));
        writeSupport.audit(
                saved.id(),
                MonitorWriteSupport.ACTION_RULE_CHANGE,
                true,
                "update name=" + saved.name() + "; enabled=" + saved.enabled());
        return saved;
    }

    /**
     * 分页列出本租户的规则（{@code 04} §2.5 端点 13）。
     *
     * <p>⚠️ 查询与命令<strong>放在同一个服务</strong>里是刻意的：规则只有
     * 「列一张表 + 增改」三件事，拆成两个类会让「读它的人要跳两个文件」
     * （而 M20 拆开是因为它的读侧有 4 个不同的查询）。
     *
     * @param page     页码（从 1 开始）
     * @param pageSize 每页条数
     * @return 分页结果
     */
    public PageSlice<AlertRule> list(int page, int pageSize) {
        long tenantId = TenantContext.requireId();
        return new PageSlice<>(
                ruleRepository.findPage(tenantId, Math.max(0, page - 1) * pageSize, pageSize),
                ruleRepository.countByTenant(tenantId),
                page,
                pageSize);
    }
}

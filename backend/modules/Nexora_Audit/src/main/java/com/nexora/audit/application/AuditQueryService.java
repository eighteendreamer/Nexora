package com.nexora.audit.application;

import com.nexora.audit.domain.AuditErrorCode;
import com.nexora.audit.domain.AuditSettings;
import com.nexora.audit.domain.model.ActorType;
import com.nexora.audit.domain.model.AuditGroupCount;
import com.nexora.audit.domain.model.AuditLog;
import com.nexora.audit.domain.model.AuditLogQuery;
import com.nexora.audit.domain.model.AuditResult;
import com.nexora.audit.domain.repository.AuditLogRepository;
import com.nexora.audit.domain.service.AuditQueryWindowPolicy;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 审计查询。
 *
 * <p>三个约束贯穿本类（见 {@code 01-module-design.md} §5、{@code 03-database-design.md} §6）：
 *
 * <p><strong>1. 强制时间窗口</strong>
 * 审计表按时间分区且是高频写入的大表。不带时间范围的查询会扫全部分区，
 * 在数据量上来后足以拖垮数据库。因此所有查询都必须给窗口，
 * 且窗口宽度受 {@link AuditSettings} 限制——统计比列表更严，因为聚合更贵。
 *
 * <p><strong>2. 严格按租户隔离</strong>
 * 租户只能查自己的审计。平台级查询走独立方法（{@link #platformList}），
 * 由权限点 {@code audit:platform:view} 单独把守——不靠调用方自觉传对租户。
 *
 * <p><strong>3. 只读</strong>
 * 审计数据只增不改，本类不带任何 {@code @Transactional} 写语义。
 */
@Service
@Transactional(readOnly = true)
public class AuditQueryService {

    /**
     * 登录相关动作的前缀。
     *
     * <p>取值来自 M03 实际发出的动作名（{@code iam.auth.login} / {@code iam.auth.login.failed}
     * / {@code iam.auth.logout}），与 {@code 04-api-contract.md} §4 一致。
     * 抽成常量而不是散在方法里：前缀写错不会报错，只会让登录日志页恒为空。
     */
    static final String LOGIN_ACTION_PREFIX = "iam.auth.";

    private final AuditLogRepository auditLogRepository;
    private final AuditSettings settings;

    public AuditQueryService(AuditLogRepository auditLogRepository, AuditSettings settings) {
        this.auditLogRepository = auditLogRepository;
        this.settings = settings;
    }

    /**
     * 按条件分页查询审计。
     *
     * @param tenantId 租户标识
     * @param from     起始时间（含）
     * @param to       结束时间（含）
     * @param filter   过滤条件，可为 {@code null}
     * @param page     页码，从 1 开始
     * @param pageSize 每页条数
     * @return 分页结果
     */
    public PageSlice<AuditLog> list(
            long tenantId, Instant from, Instant to, AuditLogQuery.Filter filter, int page, int pageSize) {
        AuditQueryWindowPolicy.validateWindow(tenantId, from, to, settings.queryMaxDays());
        int effectiveSize = clampPageSize(pageSize);
        AuditQueryWindowPolicy.validatePage(page, effectiveSize, settings.maxPageSize());
        return auditLogRepository.query(
                AuditLogQuery.tenantScoped(tenantId, from, to, filter, page, effectiveSize));
    }

    /**
     * 平台级查询（跨租户）。
     *
     * <p>与 {@link #list} 分开成独立方法而不是「传 tenantId = 0」：
     * 平台级查询是特权操作，独立入口才能挂独立权限点，避免调用方误传 0 越权。
     *
     * <p>{@code tenantIdFilter} 是**缩小范围**的过滤器而不是越权开关
     * （契约 §5）：平台方本来就有权看所有租户，这个参数只是让它少看一些。
     * 受 {@code audit:platform:view} 保护，仅平台管理员持有。
     *
     * @param tenantIdFilter 租户过滤：{@code null} = 全部（含平台级 {@code 0}）；
     *                       {@code 0} = 只看平台级；其它 = 只看该租户
     * @param from           起始时间
     * @param to             结束时间
     * @param filter         过滤条件，可为 {@code null}
     * @param page           页码
     * @param pageSize       每页条数
     * @return 分页结果
     */
    public PageSlice<AuditLog> platformList(
            Long tenantIdFilter,
            Instant from,
            Instant to,
            AuditLogQuery.Filter filter,
            int page,
            int pageSize) {
        AuditQueryWindowPolicy.validateWindow(tenantIdFilter, from, to, settings.queryMaxDays());
        int effectiveSize = clampPageSize(pageSize);
        AuditQueryWindowPolicy.validatePage(page, effectiveSize, settings.maxPageSize());
        return auditLogRepository.query(
                AuditLogQuery.platformScoped(tenantIdFilter, from, to, filter, page, effectiveSize));
    }

    /**
     * 查单条审计详情。
     *
     * <p>必须同时给 {@code occurredAt}：审计表按时间分区，主键不含时间就无法定位分区。
     * 调用方从列表结果里带出来即可。
     *
     * @param tenantId   租户标识
     * @param id         审计标识
     * @param occurredAt 发生时间（用于定位分区）
     * @return 审计记录
     * @throws NexoraException 记录不存在时
     */
    public AuditLog detail(long tenantId, long id, Instant occurredAt) {
        if (occurredAt == null) {
            throw new NexoraException(
                    AuditErrorCode.AUDIT_QUERY_TIME_RANGE_REQUIRED,
                    "查询审计详情必须提供 occurredAt：审计表按时间分区，缺它无法定位分区。审计标识：" + id);
        }
        return auditLogRepository
                .findById(tenantId, id, occurredAt)
                .orElseThrow(
                        () ->
                                new NexoraException(
                                        AuditErrorCode.AUDIT_RECORD_NOT_FOUND,
                                        "审计记录不存在或不属于当前租户。租户：" + tenantId + " 标识：" + id));
    }

    /**
     * 查登录相关审计（成功 / 失败 / 锁定）。
     *
     * @param tenantId 租户标识
     * @param from     起始时间
     * @param to       结束时间
     * @param page     页码
     * @param pageSize 每页条数
     * @return 分页结果
     */
    public PageSlice<AuditLog> loginLogs(
            long tenantId, Instant from, Instant to, int page, int pageSize) {
        // 前缀必须是 "iam.auth."（契约 §4 明确规定）而不是 "auth."：
        // 后者会生成 LIKE 'auth.%'，而 M03 实际发出的动作是 iam.auth.login /
        // iam.auth.login.failed / iam.auth.logout —— 一个都匹配不上。
        // 这类错误的后果是「登录日志页恒为空」且不报任何错。
        return list(tenantId, from, to, new AuditLogQuery.Filter(
                null, null, LOGIN_ACTION_PREFIX, null, null, null, null, null, null),
                page, pageSize);
    }

    /**
     * 查高危操作审计。
     *
     * @param tenantId 租户标识
     * @param from     起始时间
     * @param to       结束时间
     * @param page     页码
     * @param pageSize 每页条数
     * @return 分页结果
     */
    public PageSlice<AuditLog> highRiskLogs(
            long tenantId, Instant from, Instant to, int page, int pageSize) {
        return list(tenantId, from, to, new AuditLogQuery.Filter(
                null, null, null, null, null, null, Boolean.TRUE, null, null), page, pageSize);
    }

    /**
     * 查权限拒绝与二次确认缺失的审计。
     *
     * <p>结果固定为 {@code DENIED}：这两类在落库时都归一化为该结果值，
     * 用结果过滤比用动作名前缀可靠——动作名是各模块自定的，前缀未必统一。
     *
     * @param tenantId 租户标识
     * @param from     起始时间
     * @param to       结束时间
     * @param page     页码
     * @param pageSize 每页条数
     * @return 分页结果
     */
    public PageSlice<AuditLog> deniedLogs(
            long tenantId, Instant from, Instant to, int page, int pageSize) {
        return list(tenantId, from, to, new AuditLogQuery.Filter(
                null, null, null, null, null, AuditResult.DENIED, null, null, null), page, pageSize);
    }

    /**
     * 审计统计（总量、高危数、按结果分布、动作与操作人 Top N）。
     *
     * <p>窗口比列表更严（{@link AuditSettings#statisticsMaxDays()}）：
     * 聚合查询比列表扫描贵得多。
     *
     * @param tenantId 租户标识
     * @param from     起始时间
     * @param to       结束时间
     * @param topLimit Top N 的 N
     * @return 统计结果
     */
    public AuditStatistics statistics(long tenantId, Instant from, Instant to, int topLimit) {
        AuditQueryWindowPolicy.validateWindow(tenantId, from, to, settings.statisticsMaxDays());
        int effectiveTop = topLimit <= 0 ? 10 : Math.min(topLimit, 50);
        return new AuditStatistics(
                auditLogRepository.count(AuditLogQuery.tenantScoped(tenantId, from, to, null, 1, 1)),
                auditLogRepository.countHighRisk(tenantId, from, to),
                auditLogRepository.countByResult(tenantId, from, to),
                auditLogRepository.topActions(tenantId, from, to, effectiveTop),
                auditLogRepository.topOperators(tenantId, from, to, effectiveTop));
    }

    /**
     * 按调用方类型过滤（用户 / 系统 / Agent / 匿名）。
     *
     * @param tenantId  租户标识
     * @param from      起始时间
     * @param to        结束时间
     * @param actorType 调用方类型
     * @param page      页码
     * @param pageSize  每页条数
     * @return 分页结果
     */
    public PageSlice<AuditLog> byActorType(
            long tenantId, Instant from, Instant to, ActorType actorType, int page, int pageSize) {
        return list(tenantId, from, to, new AuditLogQuery.Filter(
                null, null, null, null, null, null, null, actorType, null), page, pageSize);
    }

    /**
     * 把每页条数夹到配置允许的范围内。
     *
     * <p>不报错而是夹取：列表页给个过大的 pageSize 是常见的手误，
     * 直接报错会让用户对着一个「参数不对」的提示猜哪里错了。
     *
     * @param pageSize 请求的每页条数
     * @return 生效的每页条数
     */
    private int clampPageSize(int pageSize) {
        if (pageSize <= 0) {
            return settings.defaultPageSize();
        }
        return Math.min(pageSize, settings.maxPageSize());
    }

    /**
     * 审计统计结果。
     *
     * @param total        总条数
     * @param highRisk     高危操作条数
     * @param byResult     按结果分布
     * @param topActions   动作 Top N
     * @param topOperators 操作人 Top N
     */
    public record AuditStatistics(
            long total,
            long highRisk,
            List<AuditGroupCount> byResult,
            List<AuditGroupCount> topActions,
            List<AuditGroupCount> topOperators) {
    }
}

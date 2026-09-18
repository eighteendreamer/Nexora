package com.nexora.audit.domain.model;

import com.nexora.audit.domain.AuditErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.util.Objects;

/**
 * 审计查询条件（值对象）。
 *
 * <p><strong>构造器强制时间范围与租户</strong>（{@code 02-domain-model.md} §8）：
 * 让「忘了带租户」或「忘了带时间」在<strong>构造期</strong>就失败，
 * 而不是在数据库里全分区扫描。
 *
 * <p><strong>这不是「为了快」的优化建议，而是分区表的正确性要求</strong>：
 * 不带分区键的查询会扫描<strong>所有分区</strong>（36 个分区 × 各自的索引），
 * 单次请求可能打满 IO，且<strong>随着分区数增长而线性恶化</strong>——
 * 今天能跑，明年就跑不动了（{@code 01-module-design.md} §6.2）。
 *
 * <p><strong>{@code tenantId} 为 {@code null} 表示跨租户查询</strong>，
 * 只允许由 {@link #platformScoped} 构造，即只允许平台级接口产生。
 * 刻意不提供「不带租户」的默认重载：调用方很容易写出「忘了带租户」的查询，
 * 表现为跨租户读到别人的审计记录，而这类越权<strong>不会报错</strong>，只会静默串数据。
 *
 * @param tenantId   租户标识；{@code null} 表示跨租户（仅平台级接口）
 * @param from       起始时间（含）
 * @param to         结束时间（不含）
 * @param filter     其余过滤条件
 * @param pageNumber 页码，从 1 开始
 * @param pageSize   每页条数
 */
public record AuditLogQuery(
        Long tenantId,
        Instant from,
        Instant to,
        Filter filter,
        int pageNumber,
        int pageSize) {

    /**
     * 构造查询条件并校验不变式。
     *
     * @throws NexoraException 缺少时间范围、时间顺序错误、租户为负或分页非法
     */
    public AuditLogQuery {
        Objects.requireNonNull(from, "查询必须带起始时间");
        Objects.requireNonNull(to, "查询必须带结束时间");
        if (from.isAfter(to)) {
            throw new NexoraException(
                    AuditErrorCode.AUDIT_QUERY_TIME_RANGE_INVALID,
                    "起始时间不能晚于结束时间：" + from + " > " + to);
        }
        if (tenantId != null && tenantId < 0) {
            throw new NexoraException(
                    AuditErrorCode.AUDIT_TENANT_INVALID, "租户标识不能为负：" + tenantId);
        }
        if (pageNumber < 1 || pageSize < 1) {
            throw new NexoraException(
                    AuditErrorCode.AUDIT_QUERY_PAGE_INVALID,
                    "分页参数非法：pageNumber=" + pageNumber + "，pageSize=" + pageSize);
        }
        filter = filter == null ? Filter.NONE : filter;
    }

    /**
     * 构造租户级查询（本模块的默认形态）。
     *
     * @param tenantId   租户标识，{@code 0} 表示平台级
     * @param from       起始时间
     * @param to         结束时间
     * @param filter     过滤条件
     * @param pageNumber 页码
     * @param pageSize   每页条数
     * @return 查询条件
     */
    public static AuditLogQuery tenantScoped(
            long tenantId, Instant from, Instant to, Filter filter, int pageNumber, int pageSize) {
        return new AuditLogQuery(tenantId, from, to, filter, pageNumber, pageSize);
    }

    /**
     * 构造跨租户查询（<strong>仅平台级接口</strong>）。
     *
     * <p>调用方必须已经通过 {@code audit:platform:view} 权限校验，
     * 且自身处于平台级上下文（{@code tenant_id = 0}）——
     * 否则「平台级查询」就成了租户管理员的越权通道。
     *
     * @param tenantIdFilter 只看指定租户；{@code null} 表示全部（含平台级 {@code 0}）
     * @param from           起始时间
     * @param to             结束时间
     * @param filter         过滤条件
     * @param pageNumber     页码
     * @param pageSize       每页条数
     * @return 查询条件
     */
    public static AuditLogQuery platformScoped(
            Long tenantIdFilter,
            Instant from,
            Instant to,
            Filter filter,
            int pageNumber,
            int pageSize) {
        return new AuditLogQuery(tenantIdFilter, from, to, filter, pageNumber, pageSize);
    }

    /**
     * 是否为跨租户查询。
     *
     * @return 跨租户返回 {@code true}
     */
    public boolean crossTenant() {
        return tenantId == null;
    }

    /**
     * 查询过滤条件。
     *
     * <p>所有字段可空，{@code null} 表示该维度不过滤。刻意用一个记录承载：
     * 九个过滤维度散在查询条件的构造参数里，会让「哪个参数是哪个」只能靠位置记忆。
     *
     * @param operatorId   操作人
     * @param action       动作（精确匹配）
     * @param actionPrefix 动作前缀（如 {@code iam.auth.}，用于登录日志视角）
     * @param resourceType 资源类型
     * @param resourceId   资源标识
     * @param result       结果三态
     * @param highRisk     是否高危；{@code null} 表示不过滤
     * @param actorType    操作主体类型
     * @param traceId      链路标识
     */
    public record Filter(
            String operatorId,
            String action,
            String actionPrefix,
            String resourceType,
            String resourceId,
            AuditResult result,
            Boolean highRisk,
            ActorType actorType,
            String traceId) {

        /** 不过滤。 */
        public static final Filter NONE =
                new Filter(null, null, null, null, null, null, null, null, null);
    }
}

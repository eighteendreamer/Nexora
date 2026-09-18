package com.nexora.audit.domain.service;

import com.nexora.audit.domain.AuditErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Duration;
import java.time.Instant;

/**
 * 查询窗口校验（领域服务）。
 *
 * <p><strong>这个服务的存在本身就是设计</strong>：它把「分区表必须带分区键查询」
 * 这条<strong>性能纪律</strong>变成了<strong>契约</strong>
 * （{@code 01-module-design.md} §6.2）。写在文档里的纪律会被忘记，
 * 写在错误码里的不会——因为调用方会立刻收到 400。
 *
 * <p>不带时间范围的查询在数据量小时看不出问题，在分区数增长后
 * 突然变成生产事故（36 个分区 × 各自的索引，单次请求可能打满 IO）。
 */
public final class AuditQueryWindowPolicy {

    private AuditQueryWindowPolicy() {
    }

    /**
     * 校验时间窗口。
     *
     * <p>边界是<strong>闭区间</strong>：跨度恰好等于上限时通过。
     * 区间判断最容易写成 {@code <} 而不是 {@code <=}，
     * 而这类错误只会让「刚好选满上限」的用户收到莫名其妙的错误。
     *
     * @param tenantId 租户标识，{@code null} 表示跨租户（仅平台级接口）
     * @param from     起始时间
     * @param to       结束时间
     * @param maxDays  窗口上限（天）
     * @throws NexoraException 缺少时间范围、顺序错误、租户非法或窗口超限
     */
    public static void validateWindow(Long tenantId, Instant from, Instant to, int maxDays) {
        if (from == null || to == null) {
            throw new NexoraException(
                    AuditErrorCode.AUDIT_QUERY_TIME_RANGE_REQUIRED,
                    "查询必须带时间范围（from / to）");
        }
        if (from.isAfter(to)) {
            throw new NexoraException(
                    AuditErrorCode.AUDIT_QUERY_TIME_RANGE_INVALID,
                    "起始时间不能晚于结束时间：" + from + " > " + to);
        }
        if (tenantId != null && tenantId < 0) {
            // 正常不可达（租户取自服务端上下文），防御性
            throw new NexoraException(
                    AuditErrorCode.AUDIT_TENANT_INVALID, "租户标识不能为负：" + tenantId);
        }
        if (Duration.between(from, to).compareTo(Duration.ofDays(maxDays)) > 0) {
            throw new NexoraException(
                    AuditErrorCode.AUDIT_QUERY_TIME_RANGE_TOO_WIDE,
                    "时间窗口 " + Duration.between(from, to).toDays() + " 天超过上限 " + maxDays + " 天");
        }
    }

    /**
     * 校验分页参数。
     *
     * @param pageNumber   页码，从 1 开始
     * @param pageSize     每页条数
     * @param maxPageSize  每页条数上限
     * @throws NexoraException 参数非法
     */
    public static void validatePage(int pageNumber, int pageSize, int maxPageSize) {
        if (pageNumber < 1) {
            throw new NexoraException(
                    AuditErrorCode.AUDIT_QUERY_PAGE_INVALID, "页码必须从 1 开始：" + pageNumber);
        }
        if (pageSize < 1 || pageSize > maxPageSize) {
            throw new NexoraException(
                    AuditErrorCode.AUDIT_QUERY_PAGE_INVALID,
                    "每页条数必须在 1 与 " + maxPageSize + " 之间：" + pageSize);
        }
    }
}

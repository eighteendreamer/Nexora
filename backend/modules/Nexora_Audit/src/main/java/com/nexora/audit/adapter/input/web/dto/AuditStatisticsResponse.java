package com.nexora.audit.adapter.input.web.dto;

import com.nexora.audit.application.AuditQueryService;
import com.nexora.audit.domain.model.AuditGroupCount;
import java.util.List;

/**
 * 审计统计响应。
 *
 * <p>对应 {@code 04-api-contract.md} §6。
 *
 * @param total        总条数
 * @param highRisk     高危操作条数
 * @param byResult     按结果分布
 * @param topActions   动作 Top N
 * @param topOperators 操作人 Top N
 */
public record AuditStatisticsResponse(
        long total,
        long highRisk,
        List<GroupCount> byResult,
        List<GroupCount> topActions,
        List<GroupCount> topOperators) {

    /**
     * 分组计数项。
     *
     * @param key   分组键
     * @param count 条数
     */
    public record GroupCount(String key, long count) {

        /**
         * 由领域对象转换。
         *
         * @param source 领域分组计数
         * @return 响应项
         */
        public static GroupCount from(AuditGroupCount source) {
            return new GroupCount(source.key(), source.count());
        }
    }

    /**
     * 由应用层结果转换。
     *
     * @param statistics 统计结果
     * @return 响应
     */
    public static AuditStatisticsResponse from(AuditQueryService.AuditStatistics statistics) {
        return new AuditStatisticsResponse(
                statistics.total(),
                statistics.highRisk(),
                statistics.byResult().stream().map(GroupCount::from).toList(),
                statistics.topActions().stream().map(GroupCount::from).toList(),
                statistics.topOperators().stream().map(GroupCount::from).toList());
    }
}

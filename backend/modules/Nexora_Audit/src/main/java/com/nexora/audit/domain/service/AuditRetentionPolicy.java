package com.nexora.audit.domain.service;

import java.time.Duration;
import java.time.Instant;

/**
 * 保留期判定（领域服务）。
 *
 * <p><strong>「在线保留期」与「归档保留期」是两个不同层的量</strong>
 * （已按 10-open-questions §3.3 修正，见 {@code 01-module-design.md} §4.6.1）：
 * <ul>
 *   <li>在线保留期：记录留在在线表里、审计接口可直接查到的时间；</li>
 *   <li>归档保留期：记录已 detach 成文件后仍必须留存的时间。</li>
 * </ul>
 * 前者到期只影响「在线可查」（可逆），后者到期才是真正销毁数据（不可逆）。
 *
 * <p><strong>可归档的判定必须是「分区整体超出」</strong>：
 * 分区是按月的，PostgreSQL 的 {@code DETACH PARTITION} 是<strong>整分区</strong>操作，
 * 无法只归档一半。若按「部分超出」判定，会把当月分区切开——而这是做不到的。
 *
 * <p>本类刻意是纯函数：保留期数字来自配置（见 {@code AuditSettings}），
 * 判定逻辑本身不含「从哪读配置」这件事。
 */
public final class AuditRetentionPolicy {

    private AuditRetentionPolicy() {
    }

    /**
     * 分区是否已可归档。
     *
     * @param rangeEnd   分区范围终点（不含）
     * @param now        当前时间
     * @param onlineDays 在线保留期（天）
     * @return 可归档返回 {@code true}
     */
    public static boolean isArchivable(Instant rangeEnd, Instant now, int onlineDays) {
        return rangeEnd.isBefore(now.minus(Duration.ofDays(onlineDays)));
    }

    /**
     * 在线可见窗口的起点。
     *
     * <p>用于把「租户级保留期」落到<strong>查询可见窗口</strong>上：
     * 分区是物理的、租户是逻辑的，两者在「物理归档」这一层无法同时满足
     * （10-open-questions Q14）。租户级配置生效在可见性层，
     * 这是本模块一处刻意的、需要在界面上说清楚的折中。
     *
     * @param now        当前时间
     * @param onlineDays 在线保留期（天）
     * @return 可见窗口起点
     */
    public static Instant visibleFrom(Instant now, int onlineDays) {
        return now.minus(Duration.ofDays(onlineDays));
    }
}

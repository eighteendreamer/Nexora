package com.nexora.log.adapter.input.web.dto;

import com.nexora.log.application.LogSourceQueryService;
import com.nexora.log.domain.model.LogSource;
import com.nexora.log.domain.model.SourceCursor;
import java.time.Instant;

/**
 * 日志源响应（{@code 04} §3.3 —— 列表行带<strong>游标摘要</strong>与<strong>服务器名</strong>）。
 *
 * <h2>⚠️ 不回显游标原文（{@code __CURSOR} 是内部位置信息，UI 用不到 —— 少一个外泄面）</h2>
 *
 * @param id              标识
 * @param serverId        服务器标识
 * @param serverName      服务器名（服务端批量补齐；**可空** = 服务器已被删）
 * @param name            源名
 * @param kind            类型
 * @param unitName        单元名（仅 SYSTEMD）
 * @param logPath         文件路径（仅 FILE）
 * @param containerName   容器名（仅 DOCKER）
 * @param intervalSeconds 采集间隔（秒）
 * @param enabled         启用态
 * @param version         乐观锁版本
 * @param cursor          游标摘要（**可空**；正常不会 —— 创建源时会建初始行）
 */
public record LogSourceResponse(
        long id,
        long serverId,
        String serverName,
        String name,
        String kind,
        String unitName,
        String logPath,
        String containerName,
        int intervalSeconds,
        String multilinePattern,
        boolean enabled,
        long version,
        CursorSummary cursor) {

    /**
     * 游标摘要（⚠️ 「从未成功」由 {@code lastSuccessAt == null} 表达，不是「很久以前」）。
     *
     * @param lastSuccessAt       上次成功时刻（**可空 = 从未成功采集**）
     * @param consecutiveFailures 连续失败次数
     * @param lastFailureKind     失败分类（可空；与次数成对出现 —— 库层双向约束）
     */
    public record CursorSummary(
            Instant lastSuccessAt, int consecutiveFailures, String lastFailureKind) {

        /**
         * 由游标转换。
         *
         * @param cursor 游标（可空）
         * @return 摘要（可空）
         */
        static CursorSummary from(SourceCursor cursor) {
            if (cursor == null) {
                return null;
            }
            return new CursorSummary(
                    cursor.lastSuccessAt(), cursor.consecutiveFailures(),
                    cursor.lastFailureKind());
        }
    }

    /**
     * 由视图转换。
     *
     * @param view 服务层视图
     * @return 响应
     */
    public static LogSourceResponse from(LogSourceQueryService.SourceView view) {
        LogSource source = view.source();
        return new LogSourceResponse(
                source.id(), source.serverId(), view.serverName(), source.name(),
                source.kind().name(),
                source.unitName() == null ? null : source.unitName().value(),
                source.logPath() == null ? null : source.logPath().value(),
                source.containerName() == null ? null : source.containerName().value(),
                source.intervalSeconds(), source.multilinePattern(),
                source.enabled(), source.version(),
                CursorSummary.from(view.cursor()));
    }
}

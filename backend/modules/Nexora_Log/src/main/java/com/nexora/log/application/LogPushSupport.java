package com.nexora.log.application;

import com.nexora.log.domain.model.LogSource;
import com.nexora.log.domain.model.LogStream;
import com.nexora.log.domain.model.SourceCursor;
import com.nexora.log.domain.port.LogIngestPort;
import com.nexora.log.domain.repository.LogCursorRepository;
import com.nexora.log.domain.service.LabelPolicy;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 「推送 + 按成功推进游标」的唯一实现（采集编排与「立即采集」共用）。
 *
 * <h2>⚠️⚠️ 顺序不可调换：<strong>先推 Loki，成功后</strong>才推进游标</h2>
 * <p>失败 → 游标<strong>不动</strong> → 下轮重读 → 可能重复（at-least-once，
 * {@code 02} §4.4）。<strong>宁可重复，不丢。</strong>
 *
 * <p>⚠️ 空批也「推进」（{@code markSuccess}）：{@code FILE} 的游标回显里带着
 * 「已消费到哪个字节」（它是实际位置，跳过没有数据），而 {@code SYSTEMD}/{@code DOCKER}
 * 的空批由 {@code CursorAdvance} <strong>保持原值</strong>（不能把「没有新行」写成「读到此刻」）——
 * 两条规则都在上一层的装配器里落定，这里只负责「推、然后记」。
 */
@Component("logPushSupport")
public class LogPushSupport {

    private final LogIngestPort ingestPort;
    private final LogCursorRepository cursorRepository;

    /**
     * 构造。
     *
     * @param ingestPort       推送端口
     * @param cursorRepository 游标仓储
     */
    public LogPushSupport(LogIngestPort ingestPort, LogCursorRepository cursorRepository) {
        this.ingestPort = ingestPort;
        this.cursorRepository = cursorRepository;
    }

    /**
     * 推送一行集合并推进游标。
     *
     * @param source   源
     * @param cursor   游标（会被就地推进）
     * @param assembly 装配结果
     * @param now      当前时刻
     * @return 推送的行数
     * @throws com.nexora.core.common.exception.NexoraException 推送失败（**游标未动**）
     */
    public int pushAndAdvance(
            LogSource source, SourceCursor cursor, LogReadAssembler.Assembly assembly,
            Instant now) {
        int lineCount = assembly.lines().size();
        if (lineCount > 0) {
            ingestPort.push(source.tenantId(), List.of(new LogStream(
                    LabelPolicy.streamLabels(source.serverId(), source.id(), source.kind()),
                    assembly.lines())));
        }
        cursor.markSuccess(assembly.nextCursor(), now);
        cursorRepository.upsert(cursor);
        return lineCount;
    }
}

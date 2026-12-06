package com.nexora.log.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.log.domain.model.LogFailureKind;
import com.nexora.log.domain.model.LogSource;
import com.nexora.log.domain.model.LogStream;
import com.nexora.log.domain.model.SourceCursor;
import com.nexora.log.domain.port.LogIngestPort;
import com.nexora.log.domain.port.LogReadPort;
import com.nexora.log.domain.repository.LogCursorRepository;
import com.nexora.log.domain.repository.LogSourceRepository;
import com.nexora.log.domain.service.LabelPolicy;
import com.nexora.log.domain.service.LogCommandBuilder;
import com.nexora.log.domain.service.LogCompositeParser;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 采集编排（一轮）：<strong>按服务器分组 → 一条复合命令 → 解析 → 推送 → 按成功推进游标</strong>。
 *
 * <h2>⚠️⚠️ 五个设计点在代码里的位置</h2>
 * <ol>
 *   <li><strong>每服务器一条复合命令</strong>（{@code 01} D102）——{@code LogCommandBuilder}；</li>
 *   <li><strong>公平轮转</strong>：每台服务器的源按 {@code lastSuccessAt} <u>升序</u>
 *       （从未成功的排最前）排序后贪心装入 —— 被挤出的源<strong>下一轮自然排到前面</strong>
 *       （无需额外的轮转状态，用例 684）；</li>
 *   <li><strong>退避</strong>：连续失败的源按 {@code min(interval × failures, 3600s)} 跳过
 *       （整台机器全部在退避 = 整机跳过 —— `01` D110）；成功即清零（用例 689）；</li>
 *   <li><strong>先推后推进</strong>（at-least-once）——{@code LogPushSupport}；</li>
 *   <li><strong>origin = SCHEDULER</strong>（不写审计）——{@code ReadRequest.scheduled=true}，
 *       由 M10 的 {@code runAndRecord} 分级（D101）。</li>
 * </ol>
 */
@Component("logIngestService")
public class LogIngestService {

    private static final Logger log = LoggerFactory.getLogger(LogIngestService.class);

    /** 定时采集的操作人标识（进命令日志 —— 与 M12 的 {@code system:scheduler} 同族）。 */
    public static final String OPERATOR = "system:log-ingest";

    /** 每轮最多处理多少台服务器（防一轮跑太久与下一轮重叠 —— `01` D108 的预算）。 */
    static final int MAX_SERVERS_PER_ROUND = 50;

    /** 一轮的时间预算（超了就留给下一轮）。 */
    static final Duration ROUND_BUDGET = Duration.ofSeconds(120);

    /** 退避上限（秒）—— 不管连续失败多少次，最多一小时试一次。 */
    static final long MAX_BACKOFF_SECONDS = 3600L;

    private static final Duration READ_TIMEOUT = Duration.ofSeconds(90);
    private static final int MAX_OUTPUT_BYTES = 4 * 1024 * 1024;

    private final LogSourceRepository sourceRepository;
    private final LogCursorRepository cursorRepository;
    private final LogReadPort readPort;
    private final LogIngestPort ingestPort;
    private final LogReadAssembler assembler;

    /**
     * 构造。
     *
     * @param sourceRepository 源仓储
     * @param cursorRepository 游标仓储
     * @param readPort         读端口
     * @param ingestPort       推送端口
     * @param assembler        装配器
     */
    public LogIngestService(
            LogSourceRepository sourceRepository,
            LogCursorRepository cursorRepository,
            LogReadPort readPort,
            LogIngestPort ingestPort,
            LogReadAssembler assembler) {
        this.sourceRepository = sourceRepository;
        this.cursorRepository = cursorRepository;
        this.readPort = readPort;
        this.ingestPort = ingestPort;
        this.assembler = assembler;
    }

    /**
     * 跑一轮采集。
     *
     * @param now 本轮的时刻
     */
    public void ingestOnce(Instant now) {
        List<LogSource> enabled = sourceRepository.findAllEnabled();
        if (enabled.isEmpty()) {
            return;
        }
        List<Long> allIds = enabled.stream().map(LogSource::id).toList();
        Map<Long, SourceCursor> cursors = cursorRepository.findBySourceIds(allIds);
        Map<Long, List<LogSource>> byServer = new LinkedHashMap<>();
        for (LogSource source : enabled) {
            byServer.computeIfAbsent(source.serverId(), key -> new ArrayList<>()).add(source);
        }

        int processedServers = 0;
        long deadline = System.nanoTime() + ROUND_BUDGET.toNanos();
        for (Map.Entry<Long, List<LogSource>> entry : byServer.entrySet()) {
            if (processedServers >= MAX_SERVERS_PER_ROUND || System.nanoTime() > deadline) {
                log.info("M13 采集：本轮预算到点（已处理 {} 台服务器，剩余 {} 台下一轮）",
                        processedServers, byServer.size() - processedServers);
                break;
            }
            processedServers++;
            processServer(entry.getKey(), entry.getValue(), cursors, now);
        }
    }

    /**
     * 处理一台服务器（**独立容错** —— 一台炸不连坐其它台）。
     *
     * @param serverId 服务器标识
     * @param sources  该台的启用源
     * @param cursors  游标缓存（快照；变更后同步回）
     * @param now      本轮时刻
     */
    private void processServer(
            long serverId, List<LogSource> sources, Map<Long, SourceCursor> cursors, Instant now) {
        // ⚠️ 公平轮转：lastSuccessAt 升序（null 最前）—— 被挤出的源下一轮自然排前。
        List<LogSource> ordered = new ArrayList<>(sources);
        ordered.sort(Comparator
                .comparing((LogSource source) -> lastSuccess(cursors.get(source.id())))
                .thenComparing(LogSource::id));

        List<LogCommandBuilder.SourceRequest> requests = new ArrayList<>();
        for (LogSource source : ordered) {
            SourceCursor cursor = cursors.get(source.id());
            if (inBackoff(source, cursor, now) || isNotDue(source, cursor, now)) {
                continue;
            }
            requests.add(new LogCommandBuilder.SourceRequest(
                    source, cursor == null ? "" : cursor.cursor(), now));
        }
        if (requests.isEmpty()) {
            return;
        }
        LogCommandBuilder.BuiltCommand built = LogCommandBuilder.build(requests);
        if (built.command().isEmpty()) {
            return;
        }

        java.util.Optional<LogReadPort.ReadResult> read;
        try {
            read = readPort.execute(new LogReadPort.ReadRequest(
                    requests.get(0).source().tenantId(), serverId, built.command(),
                    READ_TIMEOUT, MAX_OUTPUT_BYTES, OPERATOR, true));
        } catch (NexoraException ex) {
            LogFailureKind kind = LogFailureMapping.of(ex);
            markFailures(built.included(), cursors, kind, now);
            log.warn("M13 采集：服务器 {} 读取失败（{} {}）", serverId, kind,
                    ex.getErrorCode().code());
            return;
        }
        if (read.isEmpty()) {
            markFailures(built.included(), cursors, LogFailureKind.SERVER_GONE, now);
            return;
        }
        Map<Long, LogCompositeParser.SectionResult> sections =
                LogCompositeParser.parse(read.get().stdout(), built.included());

        // 第一遍：逐源装配；收集「有行」的流（整台一次推送）。
        Map<Long, LogSource> included = new LinkedHashMap<>();
        built.included().forEach(id -> included.put(id, findSource(requests, id)));
        Map<Long, LogReadAssembler.Assembly> assemblies = new LinkedHashMap<>();
        List<LogStream> streams = new ArrayList<>();
        for (Map.Entry<Long, LogSource> pair : included.entrySet()) {
            LogSource source = pair.getValue();
            SourceCursor cursor = cursors.get(source.id());
            String current = cursor == null ? "" : cursor.cursor();
            LogCompositeParser.SectionResult section = sections.get(source.id());
            if (section == null || section.exitCode() == null || section.exitCode() != 0) {
                if (cursor != null) {
                    cursor.markFailure(LogFailureKind.READ_FAILED.name(), now);
                    cursorRepository.upsert(cursor);
                }
                continue;
            }
            LogReadAssembler.Assembly assembly = assembler.assemble(source, current, section, now);
            if (assembly.malformedLines() > 0) {
                log.warn("M13 采集：源 {} 有 {} 行解析失败（已跳过）",
                        source.id(), assembly.malformedLines());
            }
            assemblies.put(source.id(), assembly);
            if (!assembly.lines().isEmpty()) {
                streams.add(new LogStream(
                        LabelPolicy.streamLabels(serverId, source.id(), source.kind()),
                        assembly.lines()));
            }
        }

        // 第二遍：先推 Loki（整台一次），全部成功后逐个推进游标（at-least-once）。
        try {
            if (!streams.isEmpty()) {
                ingestPort.push(requests.get(0).source().tenantId(), streams);
            }
            for (Map.Entry<Long, LogReadAssembler.Assembly> pair : assemblies.entrySet()) {
                SourceCursor cursor = cursors.get(pair.getKey());
                if (cursor == null) {
                    continue;
                }
                cursor.markSuccess(pair.getValue().nextCursor(), now);
                cursorRepository.upsert(cursor);
            }
        } catch (NexoraException ex) {
            markFailures(new ArrayList<>(assemblies.keySet()), cursors,
                    LogFailureKind.STORAGE_DOWN, now);
            log.warn("M13 采集：服务器 {} 推送失败（游标未推进，下轮重读）：{}",
                    serverId, ex.getMessage());
        }
    }

    /**
     * 退避判定（连续失败的源本轮跳过）。
     *
     * @param source 源
     * @param cursor 游标（可空 = 从未采集）
     * @param now    本轮时刻
     * @return {@code true} = 跳过
     */
    private static boolean inBackoff(LogSource source, SourceCursor cursor, Instant now) {
        if (cursor == null || cursor.lastFailureKind() == null
                || cursor.consecutiveFailures() <= 0 || cursor.updatedAt() == null) {
            return false;
        }
        long backoffSeconds = Math.min(
                (long) source.intervalSeconds() * cursor.consecutiveFailures(),
                MAX_BACKOFF_SECONDS);
        return now.isBefore(cursor.updatedAt().plusSeconds(backoffSeconds));
    }

    /**
     * 健康源的采样周期判定：距上次成功采集尚未满 {@code source.intervalSeconds()} 时本轮跳过。
     */
    private static boolean isNotDue(LogSource source, SourceCursor cursor, Instant now) {
        if (cursor == null || cursor.lastSuccessAt() == null || cursor.consecutiveFailures() > 0) {
            return false;
        }
        return now.isBefore(cursor.lastSuccessAt().plusSeconds(source.intervalSeconds()));
    }

    /**
     * 批量记失败。
     *
     * @param sourceIds 源 id
     * @param cursors   游标缓存
     * @param kind      失败分类
     * @param now       当前时刻
     */
    private void markFailures(
            List<Long> sourceIds, Map<Long, SourceCursor> cursors, LogFailureKind kind,
            Instant now) {
        for (Long id : sourceIds) {
            SourceCursor cursor = cursors.get(id);
            if (cursor != null) {
                cursor.markFailure(kind.name(), now);
                cursorRepository.upsert(cursor);
            }
        }
    }

    /**
     * 取某请求对应的源。
     *
     * @param requests 请求
     * @param sourceId 源 id
     * @return 源（不存在则抛 —— 请求与源同源构建，不可能缺）
     */
    private static LogSource findSource(
            List<LogCommandBuilder.SourceRequest> requests, long sourceId) {
        return requests.stream()
                .map(LogCommandBuilder.SourceRequest::source)
                .filter(source -> source.id() == sourceId)
                .findFirst()
                .orElseThrow();
    }

    /**
     * 上次成功时刻（null 排最前）。
     *
     * @param cursor 游标（可空）
     * @return 时刻（可空）
     */
    private static Instant lastSuccess(SourceCursor cursor) {
        return cursor == null ? null : cursor.lastSuccessAt();
    }
}

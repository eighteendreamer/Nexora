package com.nexora.log.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import com.nexora.log.application.command.SaveLogSourceCommand;
import com.nexora.log.domain.LogErrorCode;
import com.nexora.log.domain.model.ContainerName;
import com.nexora.log.domain.model.LogFailureKind;
import com.nexora.log.domain.model.LogPath;
import com.nexora.log.domain.model.LogSource;
import com.nexora.log.domain.model.SourceCursor;
import com.nexora.log.domain.model.UnitName;
import com.nexora.log.domain.port.LogReadPort;
import com.nexora.log.domain.repository.LogCursorRepository;
import com.nexora.log.domain.repository.LogSourceRepository;
import com.nexora.log.domain.service.LogCommandBuilder;
import com.nexora.log.domain.service.LogCompositeParser;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * 日志源写操作与「立即采集」（{@code 04} §2.2 的端点 3/4/5）。
 *
 * <h2>⚠️ 「立即采集」的结果是<u>结果</u>不是错误（{@code 04} §3.5）</h2>
 * <p>端点恒 200；「连不上」正是采集要测的东西 —— 本服务把一切服务器侧失败
 * <strong>收敛成</strong> {@link CollectResult}（`failureKind` + `detail`），
 * 同时把失败记进游标（`consecutiveFailures` / `lastFailureKind`）。
 */
@Component("logSourceCommandService")
public class LogSourceCommandService {

    /** 采集命令的超时（复合命令是只读操作，90 秒足够宽裕）。 */
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(90);

    /** 输出上限（M10 的硬上限 4 MiB —— 与 {@code LogCommandBuilder} 的单源 1 MiB 上限配合）。 */
    private static final int MAX_OUTPUT_BYTES = 4 * 1024 * 1024;

    private final LogSourceRepository sourceRepository;
    private final LogCursorRepository cursorRepository;
    private final LogWriteSupport writeSupport;
    private final LogReadPort readPort;
    private final LogReadAssembler assembler;
    private final LogPushSupport pushSupport;

    /**
     * 构造。
     *
     * @param sourceRepository 源仓储
     * @param cursorRepository 游标仓储
     * @param writeSupport     写支持
     * @param readPort         读端口（M10 通道）
     * @param assembler        装配器
     * @param pushSupport      推送 + 游标推进
     */
    public LogSourceCommandService(
            LogSourceRepository sourceRepository,
            LogCursorRepository cursorRepository,
            LogWriteSupport writeSupport,
            LogReadPort readPort,
            LogReadAssembler assembler,
            LogPushSupport pushSupport) {
        this.sourceRepository = sourceRepository;
        this.cursorRepository = cursorRepository;
        this.writeSupport = writeSupport;
        this.readPort = readPort;
        this.assembler = assembler;
        this.pushSupport = pushSupport;
    }

    /**
     * 新建源（高危 —— 它决定平台去目标机读什么；{@code confirmed} 由 Web 层校验）。
     *
     * @param tenantId 租户标识
     * @param command  命令
     * @param operator 操作人
     * @param now      当前时刻
     * @return 落库后的源
     */
    public LogSource create(long tenantId, SaveLogSourceCommand command, String operator,
            Instant now) {
        TenantContext.requireBusinessId(tenantId);
        // ⚠️ 高危动作：缺 confirmed → 平台码 428（不是 400 —— 两者对前端的含义不同）。
        CommandSupport.requireConfirmed(command.confirmed(), "新建日志源（决定平台去目标机读什么）");
        if (command.serverId() == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "必须指定服务器");
        }
        if (command.kind() == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "必须指定日志类型");
        }
        if (command.intervalSeconds() == null) {
            throw new NexoraException(LogErrorCode.LOG_SOURCE_INTERVAL_INVALID, "必须指定采集间隔");
        }
        LogSource source = new LogSource(
                tenantId, command.serverId(), command.name(), command.kind(),
                unitNameOrNull(command.unitName()), logPathOrNull(command.logPath()),
                containerNameOrNull(command.containerName()), command.intervalSeconds(),
                command.multilinePattern(), operator, now);
        LogSource saved = sourceRepository.insert(source);
        // ⚠️ 初始游标行随源创建 —— 源列表因此能显示「从未成功采集」（而不是缺行）。
        cursorRepository.upsert(new SourceCursor(saved, now));
        writeSupport.audit(saved.id(), "log.source.create", true,
                "创建日志源「" + saved.name() + "」（" + saved.kind() + "，服务器 " + saved.serverId() + "）");
        return saved;
    }

    /**
     * 修改源。
     *
     * @param tenantId 租户标识
     * @param sourceId 源标识
     * @param command  命令
     * @param operator 操作人
     * @param now      当前时刻
     * @return 落库后的源
     */
    public LogSource update(long tenantId, long sourceId, SaveLogSourceCommand command,
            String operator, Instant now) {
        CommandSupport.requireConfirmed(command.confirmed(), "修改日志源（含停用）");
        LogSource source = requireSource(tenantId, sourceId);
        if (command.kind() != null && command.kind() != source.kind()) {
            // ⚠️ 从第一天就显式拒绝（M12 的联调教训：静默忽略会让「为什么改不了」变成谜）。
            throw new NexoraException(
                    LogErrorCode.LOG_SOURCE_KIND_IMMUTABLE, "日志类型不可修改（请新建一条并停用旧的）");
        }
        if (command.serverId() != null && command.serverId() != source.serverId()) {
            // ⚠️ 换服务器 = 游标（指向旧机器文件的位置）与历史标签语义同时失效 —— 同样「新建 + 停用旧的」。
            throw new NexoraException(
                    LogErrorCode.LOG_SOURCE_TARGET_INVALID,
                    "日志源不可更换服务器（游标与历史日志都绑定在原服务器上）——请新建一条并停用旧的");
        }
        requireVersion(command.version(), source.version());
        boolean clearMultiline = Boolean.TRUE.equals(command.clearMultilinePattern())
                || (command.multilinePattern() != null && command.multilinePattern().isBlank());
        source.update(
                command.name(), unitNameOrNull(command.unitName()), logPathOrNull(command.logPath()),
                containerNameOrNull(command.containerName()), command.intervalSeconds(),
                clearMultiline ? null : command.multilinePattern(), clearMultiline,
                command.enabled(), operator, now);
        LogSource saved = writeSupport.updateSource(source);
        writeSupport.audit(sourceId, "log.source.update", true,
                "修改日志源「" + saved.name() + "」（启用：" + saved.enabled() + "）");
        return saved;
    }

    /**
     * 立即采集一次（{@code 04} §3.5）。
     *
     * @param tenantId 租户标识
     * @param sourceId 源标识
     * @param operator 操作人
     * @param now      当前时刻
     * @return 结果（**失败也是结果**）
     */
    public CollectResult collect(long tenantId, long sourceId, String operator, Instant now) {
        LogSource source = requireSource(tenantId, sourceId);
        SourceCursor cursor = cursorRepository.findBySourceId(sourceId)
                .orElseGet(() -> new SourceCursor(source, now));
        LogCommandBuilder.BuiltCommand built = LogCommandBuilder.build(
                List.of(new LogCommandBuilder.SourceRequest(source, cursor.cursor(), now)));

        Optional<LogReadPort.ReadResult> read;
        try {
            read = readPort.execute(new LogReadPort.ReadRequest(
                    tenantId, source.serverId(), built.command(), READ_TIMEOUT, MAX_OUTPUT_BYTES,
                    operator, false));
        } catch (NexoraException ex) {
            LogFailureKind kind = LogFailureMapping.of(ex);
            cursor.markFailure(kind.name(), now);
            cursorRepository.upsert(cursor);
            return CollectResult.failure(
                    kind.name(), "服务器侧失败（" + ex.getErrorCode().code() + "：" + kind + "）");
        }
        if (read.isEmpty()) {
            cursor.markFailure(LogFailureKind.SERVER_GONE.name(), now);
            cursorRepository.upsert(cursor);
            return CollectResult.failure(
                    LogFailureKind.SERVER_GONE.name(), "服务器不存在（含已删除）");
        }

        Map<Long, LogCompositeParser.SectionResult> sections =
                LogCompositeParser.parse(read.get().stdout(), built.included());
        LogCompositeParser.SectionResult section = sections.get(sourceId);
        if (section == null || section.exitCode() == null || section.exitCode() != 0) {
            cursor.markFailure(LogFailureKind.READ_FAILED.name(), now);
            cursorRepository.upsert(cursor);
            return CollectResult.failure(
                    LogFailureKind.READ_FAILED.name(),
                    "读取命令执行失败（rc=" + (section == null ? "无输出" : section.exitCode()) + "）");
        }
        LogReadAssembler.Assembly assembly =
                assembler.assemble(source, cursor.cursor(), section, now);
        try {
            int pushed = pushSupport.pushAndAdvance(source, cursor, assembly, now);
            return CollectResult.success(assembly.lines().size(), pushed);
        } catch (NexoraException ex) {
            cursor.markFailure(LogFailureKind.STORAGE_DOWN.name(), now);
            cursorRepository.upsert(cursor);
            return CollectResult.failure(
                    LogFailureKind.STORAGE_DOWN.name(), "日志存储不可达：" + ex.getMessage());
        }
    }

    /**
     * 取源（不存在 / 不属于本租户 → 404）。
     *
     * @param tenantId 租户标识
     * @param sourceId 源标识
     * @return 源
     */
    private LogSource requireSource(long tenantId, long sourceId) {
        return sourceRepository.findById(tenantId, sourceId)
                .orElseThrow(() -> new NexoraException(
                        LogErrorCode.LOG_SOURCE_NOT_FOUND, "日志源不存在：" + sourceId));
    }

    /**
     * 乐观锁版本校验（缺少 → 400；不匹配 → 409）—— 与 M10 的同名规则同源。
     *
     * @param provided 请求携带的版本（可空）
     * @param actual   服务端当前版本
     */
    private static void requireVersion(Long provided, long actual) {
        if (provided == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "缺少版本号（乐观锁需要它）");
        }
        if (provided != actual) {
            throw LogWriteSupport.concurrent();
        }
    }

    private static UnitName unitNameOrNull(String value) {
        return value == null ? null : new UnitName(value);
    }

    private static LogPath logPathOrNull(String value) {
        return value == null ? null : new LogPath(value);
    }

    private static ContainerName containerNameOrNull(String value) {
        return value == null ? null : new ContainerName(value);
    }
}

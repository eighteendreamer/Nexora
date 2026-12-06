package com.nexora.log.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.log.domain.LogErrorCode;
import java.time.Instant;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * 日志源聚合根（{@code 02-domain-model.md} §三）—— 本模块<strong>唯一自己定义「读什么」</strong>的地方。
 *
 * <h2>⚠️ 不变式（全部在构造器与领域方法里强制 —— 库层 CHECK 是第二道）</h2>
 * <ol>
 *   <li>⚠️⚠️ <strong>{@code kind} 与三个配置字段<u>恰好</u>匹配</strong>（{@code 02} §3.2 不变式 1）——
 *       两者都填或都不填会让「这个源到底读什么」<strong>没有唯一答案</strong>，
 *       而它<strong>不报错</strong>，只表现为「采回来的东西不对」；</li>
 *   <li>三个值对象的字符集校验在<strong>值对象构造器</strong>（{@code 01} D103 的第一道）；</li>
 *   <li>{@code intervalSeconds} ∈ [30, 3600]；</li>
 *   <li>{@code name} 非空、≤ 64（<strong>同一服务器内</strong>唯一由库层唯一索引守）；</li>
 *   <li>⚠️ <strong>不允许删除</strong>（只有 {@code enabled = false}）——
 *       历史日志按 {@code source_id} 打标签留在 Loki，删了配置，
 *       过去的日志就<strong>永远失去「它是什么」</strong>（{@code MEMORY.md} 4.14）。</li>
 * </ol>
 *
 * <h2>⚠️ {@code kind} 与 {@code serverId} 都<u>不可变</u></h2>
 * <p>{@code kind}：换类型 = 新建源 + 停用旧的（M12 的联调教训：改了类型会用旧 kind
 * 校验新参数，报出<strong>指向错误方向</strong>的消息）。显式拒绝 → 400
 * {@code LOG_SOURCE_KIND_IMMUTABLE}（<strong>从第一天就有</strong>）。
 * <p>{@code serverId}：换服务器 = 游标（指向旧机器的文件位置）与历史标签语义同时失效 ——
 * 同样「新建 + 停用旧的」。显式拒绝 → 400 {@code LOG_SOURCE_TARGET_INVALID}。
 */
public class LogSource {

    /** 源名长度上限（与库层 {@code varchar(64)} 一致）。 */
    public static final int NAME_MAX_LENGTH = 64;

    /** 采集间隔下限（秒）—— 防「SSH 风暴」（{@code 01} D108 的反压）。 */
    public static final int MIN_INTERVAL_SECONDS = 30;

    /** 采集间隔上限（秒）—— 防「一天一次」失去意义。 */
    public static final int MAX_INTERVAL_SECONDS = 3600;

    /** 多行合并正则长度上限（与库层 {@code varchar(256)} 一致）。 */
    public static final int MULTILINE_PATTERN_MAX_LENGTH = 256;

    private Long id;
    private final long tenantId;
    private final long serverId;
    private String name;
    private final SourceKind kind;
    private UnitName unitName;
    private LogPath logPath;
    private ContainerName containerName;
    private int intervalSeconds;
    private String multilinePattern;
    private boolean enabled;
    private long version;
    private String createdBy;
    private Instant createdAt;
    private String updatedBy;
    private Instant updatedAt;

    /**
     * 新建（未持久化）。
     *
     * @param tenantId        租户标识
     * @param serverId        服务器标识
     * @param name            源名
     * @param kind            类型
     * @param unitName        单元名（仅 SYSTEMD，其余为 {@code null}）
     * @param logPath         路径（仅 FILE，其余为 {@code null}）
     * @param containerName   容器名（仅 DOCKER，其余为 {@code null}）
     * @param intervalSeconds 采集间隔（秒）
     * @param operator        创建人
     * @param now             当前时刻
     */
    public LogSource(
            long tenantId, long serverId, String name, SourceKind kind,
            UnitName unitName, LogPath logPath, ContainerName containerName,
            int intervalSeconds, String operator, Instant now) {
        this(
                tenantId, serverId, name, kind, unitName, logPath, containerName,
                intervalSeconds, null, operator, now);
    }

    /** 新建（含可选多行合并正则）。 */
    @SuppressWarnings("ParameterNumber")
    public LogSource(
            long tenantId, long serverId, String name, SourceKind kind,
            UnitName unitName, LogPath logPath, ContainerName containerName,
            int intervalSeconds, String multilinePattern, String operator, Instant now) {
        if (tenantId <= 0 || serverId <= 0) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "租户与服务器标识必须为正");
        }
        this.tenantId = tenantId;
        this.serverId = serverId;
        this.kind = Objects.requireNonNull(kind, "kind");
        this.name = requireName(name);
        requireShape(kind, unitName, logPath, containerName);
        this.unitName = unitName;
        this.logPath = logPath;
        this.containerName = containerName;
        this.intervalSeconds = requireInterval(intervalSeconds);
        this.multilinePattern = normalizeMultilinePattern(multilinePattern);
        this.enabled = true;
        this.version = 0L;
        this.createdBy = operator;
        this.createdAt = now;
        this.updatedBy = operator;
        this.updatedAt = now;
    }

    /** 从持久化恢复（兼容旧签名）。 */
    @SuppressWarnings("ParameterNumber")
    public static LogSource restore(
            Long id, long tenantId, long serverId, String name, SourceKind kind,
            UnitName unitName, LogPath logPath, ContainerName containerName,
            int intervalSeconds, boolean enabled, long version,
            String createdBy, Instant createdAt, String updatedBy, Instant updatedAt) {
        return restore(
                id, tenantId, serverId, name, kind, unitName, logPath, containerName,
                intervalSeconds, null, enabled, version, createdBy, createdAt, updatedBy, updatedAt);
    }

    /** 从持久化恢复（含多行合并正则）。 */
    @SuppressWarnings("ParameterNumber")
    public static LogSource restore(
            Long id, long tenantId, long serverId, String name, SourceKind kind,
            UnitName unitName, LogPath logPath, ContainerName containerName,
            int intervalSeconds, String multilinePattern, boolean enabled, long version,
            String createdBy, Instant createdAt, String updatedBy, Instant updatedAt) {
        LogSource source = new LogSource(
                tenantId, serverId, name, kind, unitName, logPath, containerName,
                intervalSeconds, multilinePattern, createdBy, createdAt);
        source.id = id;
        source.enabled = enabled;
        source.version = version;
        source.updatedBy = updatedBy;
        source.updatedAt = updatedAt;
        return source;
    }

    /**
     * 改配置（⚠️ {@code kind} 不可变 —— 由调用方在收到 {@code kind} 参数时先比对）。
     *
     * <p>所有参数<strong>{@code null} = 不改</strong>（PATCH 的 null 语义；
     * 响应不回显某字段时「缺失 = 不改」是必须的）。
     *
     * @param newName         新名称（可空）
     * @param newUnitName     新单元名（可空 = 不改）
     * @param newLogPath      新路径（可空 = 不改）
     * @param newContainerName 新容器名（可空 = 不改）
     * @param newInterval     新间隔（可空 = 不改）
     * @param newEnabled      新启用态（可空 = 不改）
     * @param operator        更新人
     * @param now             当前时刻
     */
    @SuppressWarnings("ParameterNumber")
    public void update(
            String newName, UnitName newUnitName, LogPath newLogPath, ContainerName newContainerName,
            Integer newInterval, Boolean newEnabled, String operator, Instant now) {
        update(
                newName, newUnitName, newLogPath, newContainerName,
                newInterval, null, false, newEnabled, operator, now);
    }

    /** 改配置（支持更新或清空多行合并正则）。 */
    @SuppressWarnings("ParameterNumber")
    public void update(
            String newName, UnitName newUnitName, LogPath newLogPath, ContainerName newContainerName,
            Integer newInterval, String newMultilinePattern, boolean clearMultilinePattern,
            Boolean newEnabled, String operator, Instant now) {
        if (newName != null) {
            this.name = requireName(newName);
        }
        if (newUnitName != null || newLogPath != null || newContainerName != null) {
            UnitName nextUnit = newUnitName != null ? newUnitName : this.unitName;
            LogPath nextPath = newLogPath != null ? newLogPath : this.logPath;
            ContainerName nextContainer =
                    newContainerName != null ? newContainerName : this.containerName;
            requireShape(this.kind, nextUnit, nextPath, nextContainer);
            this.unitName = nextUnit;
            this.logPath = nextPath;
            this.containerName = nextContainer;
        }
        if (newInterval != null) {
            this.intervalSeconds = requireInterval(newInterval);
        }
        if (clearMultilinePattern) {
            this.multilinePattern = null;
        } else if (newMultilinePattern != null) {
            this.multilinePattern = normalizeMultilinePattern(newMultilinePattern);
        }
        if (newEnabled != null) {
            this.enabled = newEnabled;
        }
        this.updatedBy = operator;
        this.updatedAt = now;
    }

    /**
     * 校验 {@code kind} 与三个配置字段「恰好匹配」。
     *
     * @param kind          类型
     * @param unitName      单元名
     * @param logPath       路径
     * @param containerName 容器名
     * @throws NexoraException 不恰好匹配（400 {@code LOG_SOURCE_KIND_MISMATCH}）
     */
    public static void requireShape(
            SourceKind kind, UnitName unitName, LogPath logPath, ContainerName containerName) {
        boolean ok = switch (kind) {
            case SYSTEMD -> unitName != null && logPath == null && containerName == null;
            case FILE -> logPath != null && unitName == null && containerName == null;
            case DOCKER -> containerName != null && unitName == null && logPath == null;
        };
        if (!ok) {
            throw new NexoraException(
                    LogErrorCode.LOG_SOURCE_KIND_MISMATCH,
                    "类型 " + kind + " 必须恰好提供一个对应的配置字段（其余为空）");
        }
    }

    /**
     * 校验并规范化源名。
     *
     * @param name 源名
     * @return 去空白后的名字
     * @throws NexoraException 为空或超长（400）
     */
    private static String requireName(String name) {
        String trimmed = name == null ? "" : name.trim();
        if (trimmed.isEmpty() || trimmed.length() > NAME_MAX_LENGTH) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "日志源名称不能为空且不超过 " + NAME_MAX_LENGTH + " 字符");
        }
        return trimmed;
    }

    /**
     * 校验采集间隔。
     *
     * @param seconds 间隔（秒）
     * @return 原值
     * @throws NexoraException 越界（400 {@code LOG_SOURCE_INTERVAL_INVALID}）
     */
    private static int requireInterval(int seconds) {
        if (seconds < MIN_INTERVAL_SECONDS || seconds > MAX_INTERVAL_SECONDS) {
            throw new NexoraException(
                    LogErrorCode.LOG_SOURCE_INTERVAL_INVALID,
                    "采集间隔必须在 " + MIN_INTERVAL_SECONDS + " 到 " + MAX_INTERVAL_SECONDS + " 秒之间");
        }
        return seconds;
    }

    /** 校验并规范化多行合并正则（null 或全空白返回 null）。 */
    public static String normalizeMultilinePattern(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.length() > MULTILINE_PATTERN_MAX_LENGTH) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "多行合并正则不能超过 " + MULTILINE_PATTERN_MAX_LENGTH + " 个字符");
        }
        try {
            Pattern.compile(trimmed);
        } catch (PatternSyntaxException ex) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "多行合并正则语法非法：" + ex.getDescription());
        }
        return trimmed;
    }

    // ── 只读访问 ──────────────────────────────────────────────

    /** @return 标识（未持久化时为 {@code null}） */
    public Long id() {
        return id;
    }

    /** @return 租户标识 */
    public long tenantId() {
        return tenantId;
    }

    /** @return 服务器标识 */
    public long serverId() {
        return serverId;
    }

    /** @return 源名 */
    public String name() {
        return name;
    }

    /** @return 类型 */
    public SourceKind kind() {
        return kind;
    }

    /** @return 单元名（仅 SYSTEMD） */
    public UnitName unitName() {
        return unitName;
    }

    /** @return 路径（仅 FILE） */
    public LogPath logPath() {
        return logPath;
    }

    /** @return 容器名（仅 DOCKER） */
    public ContainerName containerName() {
        return containerName;
    }

    /** @return 采集间隔（秒） */
    public int intervalSeconds() {
        return intervalSeconds;
    }

    /** @return 可选多行合并正则（可空） */
    public String multilinePattern() {
        return multilinePattern;
    }

    /** @return 是否启用 */
    public boolean enabled() {
        return enabled;
    }

    /** @return 乐观锁版本 */
    public long version() {
        return version;
    }

    /** @return 创建人 */
    public String createdBy() {
        return createdBy;
    }

    /** @return 创建时刻 */
    public Instant createdAt() {
        return createdAt;
    }

    /** @return 更新人 */
    public String updatedBy() {
        return updatedBy;
    }

    /** @return 更新时刻 */
    public Instant updatedAt() {
        return updatedAt;
    }
}

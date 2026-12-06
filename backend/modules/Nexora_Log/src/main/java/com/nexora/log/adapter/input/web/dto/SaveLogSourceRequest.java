package com.nexora.log.adapter.input.web.dto;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.log.application.command.SaveLogSourceCommand;
import com.nexora.log.domain.model.SourceKind;

/**
 * 保存日志源的请求体（{@code 04} §3.4）。
 *
 * <h2>⚠️ 三处刻意的形状（都照 M12 的教训）</h2>
 * <ul>
 *   <li><strong>{@code enabled} 可空</strong>（{@code PATCH} 时 {@code null} = <b>不改</b>，不是「停用」）；</li>
 *   <li><strong>{@code version} 仅修改必填</strong>（新建不带；服务层判缺 → 400）；</li>
 *   <li><strong>{@code confirmed} 不加 {@code @NotNull}</strong>：缺省应得 <strong>428</strong>
 *       而不是 400（两者对前端的含义不同）—— 判定交给
 *       {@code CommandSupport.requireConfirmed}。</li>
 * </ul>
 *
 * @param serverId        服务器标识
 * @param name            源名
 * @param kind            类型（{@code SYSTEMD} / {@code FILE} / {@code DOCKER}）
 * @param unitName        单元名（仅 SYSTEMD）
 * @param logPath         文件路径（仅 FILE）
 * @param containerName   容器名（仅 DOCKER）
 * @param intervalSeconds 采集间隔（秒）
 * @param enabled         启用态（可空 = 不改）
 * @param version         乐观锁版本（仅修改）
 * @param confirmed       二次确认
 */
public record SaveLogSourceRequest(
        Long serverId,
        String name,
        String kind,
        String unitName,
        String logPath,
        String containerName,
        Integer intervalSeconds,
        String multilinePattern,
        Boolean clearMultilinePattern,
        Boolean enabled,
        Long version,
        Boolean confirmed) {

    /** 兼容旧签名的十参构造。 */
    @SuppressWarnings("ParameterNumber")
    public SaveLogSourceRequest(
            Long serverId,
            String name,
            String kind,
            String unitName,
            String logPath,
            String containerName,
            Integer intervalSeconds,
            Boolean enabled,
            Long version,
            Boolean confirmed) {
        this(
                serverId, name, kind, unitName, logPath, containerName,
                intervalSeconds, null, null, enabled, version, confirmed);
    }

    /**
     * 转命令（{@code kind} 字符串 → 枚举；非法值 → 400）。
     *
     * @return 命令
     */
    public SaveLogSourceCommand toCommand() {
        return new SaveLogSourceCommand(
                serverId, name, parseKind(kind), unitName, logPath, containerName,
                intervalSeconds, multilinePattern, clearMultilinePattern, enabled, version, confirmed);
    }

    /**
     * 解析类型。
     *
     * @param raw 原文（可空）
     * @return 枚举（可空）
     */
    private static SourceKind parseKind(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return SourceKind.valueOf(raw.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "日志类型只能是 SYSTEMD / FILE / DOCKER：" + raw);
        }
    }
}

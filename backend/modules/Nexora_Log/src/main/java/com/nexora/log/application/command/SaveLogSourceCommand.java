package com.nexora.log.application.command;

import com.nexora.log.domain.model.SourceKind;

/**
 * 保存日志源的命令（新建 / 修改共用一个形状 —— {@code 04} §3.4）。
 *
 * <p>⚠️ 所有可空字段的语义：**{@code null} = 不改**（PATCH）；
 * 新建时必填项由服务层逐项校验（缺了会得到明确的 400）。
 *
 * @param serverId        服务器标识（新建必填；修改时给了且不同 → 显式拒绝 —— 换服务器 = 游标失效）
 * @param name            源名
 * @param kind            类型（修改时给了且不同 → 400 {@code LOG_SOURCE_KIND_IMMUTABLE}）
 * @param unitName        单元名（仅 SYSTEMD）
 * @param logPath         文件路径（仅 FILE）
 * @param containerName   容器名（仅 DOCKER）
 * @param intervalSeconds 采集间隔（秒）
 * @param enabled         启用态
 * @param version         乐观锁版本（**仅修改必填**）
 * @param confirmed       二次确认（高危 —— 缺省由服务层判 428，不是 400）
 */
public record SaveLogSourceCommand(
        Long serverId,
        String name,
        SourceKind kind,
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
    public SaveLogSourceCommand(
            Long serverId,
            String name,
            SourceKind kind,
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
}

package com.nexora.artifact.adapter.input.web.dto;

import com.nexora.artifact.application.command.UpdateRepositoryCommand;

/**
 * 修改仓库请求体（{@code 04} §2.1 端点 3）。
 *
 * <p>⚠️ {@code null} = 不改（{@code MEMORY.md} 2.14）；⚠️ <b>没有</b> {@code kind}
 * （类型建时定死，传了也会被忽略）。
 *
 * @param name          新名称（可空）
 * @param retentionDays 新保留天数（可空）
 * @param description   新描述（可空）
 * @param enabled       启用态（可空）
 * @param version       期望版本（⚠️ 必填）
 * @param confirmed     二次确认（缺 → 428）
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record UpdateRepositoryRequest(
        String name,
        Integer retentionDays,
        String description,
        Boolean enabled,
        Long version,
        Boolean confirmed,
        Long projectId,
        Boolean clearProject) {

    public UpdateRepositoryRequest(
            String name,
            Integer retentionDays,
            String description,
            Boolean enabled,
            Long version,
            Boolean confirmed) {
        this(name, retentionDays, description, enabled, version, confirmed, null, null);
    }

    /** 转命令。 */
    public UpdateRepositoryCommand toCommand() {
        return new UpdateRepositoryCommand(
                name, retentionDays, description, enabled, version, confirmed,
                projectId, clearProject);
    }
}

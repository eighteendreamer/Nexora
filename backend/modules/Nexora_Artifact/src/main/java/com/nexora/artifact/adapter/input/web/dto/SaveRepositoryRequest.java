package com.nexora.artifact.adapter.input.web.dto;

import com.nexora.artifact.application.command.CreateRepositoryCommand;

/**
 * 新建仓库请求体（{@code 04} §2.1 端点 2）。
 *
 * @param name          名称
 * @param kind          类型（`OCI` / `FILE`；⚠️ 建时定死）
 * @param retentionDays 保留天数（可空 → 0 = 永久）
 * @param description   描述（可空）
 * @param confirmed     二次确认（缺 → 428）
 */
public record SaveRepositoryRequest(
        String name,
        String kind,
        Integer retentionDays,
        String description,
        Boolean confirmed,
        Long projectId) {

    public SaveRepositoryRequest(
            String name, String kind, Integer retentionDays, String description, Boolean confirmed) {
        this(name, kind, retentionDays, description, confirmed, null);
    }

    /** 转命令。 */
    public CreateRepositoryCommand toCommand() {
        return new CreateRepositoryCommand(
                name, kind, retentionDays, description, confirmed, projectId);
    }
}

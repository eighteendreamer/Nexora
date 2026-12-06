package com.nexora.cicd.adapter.input.web.dto;

import com.nexora.cicd.application.PipelineDetailView;
import com.nexora.cicd.domain.model.PipelineTriggers;
import java.time.Instant;

/**
 * 流水线详情响应（{@code 04} §2.2 端点 8）。
 *
 * @param id               标识
 * @param name             名称
 * @param repositoryId     归属仓库
 * @param repositoryName   仓库名（补齐）
 * @param yamlText         YAML 原文（**完整返回**——租户自己的资产）
 * @param revisionNo       当前修订号
 * @param triggers         触发配置
 * @param runnerServerId   执行目标
 * @param runnerServerName 执行目标名（M10 补齐；不可用时 {@code null}）
 * @param enabled          启用态
 * @param version          乐观锁版本
 * @param createdAt        创建时间
 * @param updatedAt        更新时间
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record PipelineDetailResponse(
        long id,
        String name,
        long repositoryId,
        String repositoryName,
        String yamlText,
        int revisionNo,
        PipelineTriggers triggers,
        long runnerServerId,
        String runnerServerName,
        boolean enabled,
        long version,
        Instant createdAt,
        Instant updatedAt,
        Long projectId) {

    @SuppressWarnings("checkstyle:ParameterNumber")
    public PipelineDetailResponse(
            long id,
            String name,
            long repositoryId,
            String repositoryName,
            String yamlText,
            int revisionNo,
            PipelineTriggers triggers,
            long runnerServerId,
            String runnerServerName,
            boolean enabled,
            long version,
            Instant createdAt,
            Instant updatedAt) {
        this(id, name, repositoryId, repositoryName, yamlText, revisionNo, triggers,
                runnerServerId, runnerServerName, enabled, version, createdAt, updatedAt, null);
    }

    /**
     * 由视图转换。
     */
    public static PipelineDetailResponse from(PipelineDetailView view) {
        return new PipelineDetailResponse(
                view.id(),
                view.name(),
                view.repositoryId(),
                view.repositoryName(),
                view.yamlText(),
                view.revisionNo(),
                view.triggers(),
                view.runnerServerId(),
                view.runnerServerName(),
                view.enabled(),
                view.version(),
                view.createdAt(),
                view.updatedAt(),
                view.projectId());
    }
}

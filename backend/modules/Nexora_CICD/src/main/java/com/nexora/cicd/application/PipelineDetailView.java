package com.nexora.cicd.application;

import com.nexora.cicd.domain.model.PipelineTriggers;
import java.time.Instant;

/**
 * 流水线详情读模型（{@code 04} §2.2 端点 8）。
 *
 * <p>⚠️ {@code yamlText} **完整返回**（租户自己的资产——{@code 01} D113）；
 * 不含 {@code parsed} 快照（它是内部结构——触发时用，前端不需要）。
 *
 * @param id               标识
 * @param name             名称
 * @param repositoryId     归属仓库
 * @param repositoryName   仓库名（补齐）
 * @param yamlText         YAML 原文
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
public record PipelineDetailView(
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
    public PipelineDetailView(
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
}

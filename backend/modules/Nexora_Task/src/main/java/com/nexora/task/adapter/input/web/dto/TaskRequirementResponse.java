package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.query.TaskRequirementView;

/**
 * 任务关联需求响应。
 *
 * <p>对应 {@code 04-api-contract.md} §8.1。
 *
 * <p><strong>刻意不含 {@code path} / {@code depth} / {@code description}</strong>：
 * M07 的 {@code RequirementSnapshot} 不含它们，Javadoc 原文是
 * 「物化路径是本模块的实现细节……暴露它会让调用方开始依赖路径格式」。
 * M08 <strong>也不暴露</strong>关联需求的层级——这是 M07 的设计意图在 M08 的落地
 * （契约 §8.1）。
 *
 * @param id              需求标识
 * @param code            需求编码
 * @param title           需求标题
 * @param status          需求状态
 * @param requirementType 需求类型
 * @param projectId       需求所属项目标识，可为 {@code null}
 */
public record TaskRequirementResponse(
        long id,
        String code,
        String title,
        String status,
        String requirementType,
        Long projectId) {

    /**
     * 由读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static TaskRequirementResponse from(TaskRequirementView view) {
        return new TaskRequirementResponse(
                view.id(),
                view.code(),
                view.title(),
                view.status(),
                view.requirementType(),
                view.projectId());
    }
}

package com.nexora.task.application.query;

/**
 * 关联需求读模型（对应 {@code GET /api/v1/tasks/{taskId}/requirements}）。
 *
 * <p>对应 {@code 04-api-contract.md} §8.1。数据来源是
 * {@code RequirementQueryFacade.findAllByIds}（一次批量调用，不是逐个）。
 *
 * <p><strong>刻意不含 {@code path} / {@code depth} / {@code description}</strong>：
 * M07 的 {@code RequirementSnapshot} 不含它们（「物化路径是本模块的实现细节」），
 * M08 因此也不暴露关联需求的层级——这是 M07 的设计意图在 M08 的落地。
 *
 * @param id              需求标识
 * @param code            需求编码
 * @param title           需求标题
 * @param status          需求状态
 * @param requirementType 需求类型
 * @param projectId       需求所属项目，可为 {@code null}（草稿）
 */
public record TaskRequirementView(
        long id,
        String code,
        String title,
        String status,
        String requirementType,
        Long projectId) {
}

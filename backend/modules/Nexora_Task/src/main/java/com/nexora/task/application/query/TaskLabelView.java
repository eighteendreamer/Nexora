package com.nexora.task.application.query;

/**
 * 标签读模型（对应 {@code GET /api/v1/tasks/{taskId}/labels}）。
 *
 * <p>对应 {@code 04-api-contract.md} §8.3。<strong>解析不到的 {@code labelId}
 * （M06 已删除该标签）返回 {@code { id, deleted: true }}</strong> 而不是静默丢弃：
 * 静默丢弃会让「任务上挂着 3 个标签」变成「显示 2 个」，而用户无法知道为什么。
 *
 * @param id      标签标识
 * @param code    标签编码；已删除时为 {@code null}
 * @param name    标签名称；已删除时为 {@code null}
 * @param color   标签颜色；已删除时为 {@code null}
 * @param deleted 是否已删除（M06 中已不存在）
 */
public record TaskLabelView(long id, String code, String name, String color, boolean deleted) {

    /**
     * 构造「标签已删除」的占位视图。
     *
     * @param labelId 标签标识
     * @return 占位视图
     */
    public static TaskLabelView deleted(long labelId) {
        return new TaskLabelView(labelId, null, null, null, true);
    }
}

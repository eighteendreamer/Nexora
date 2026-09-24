package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.query.TaskRequirementView;
import java.util.List;

/**
 * 关联需求列表响应。
 *
 * <p>对应 {@code 04-api-contract.md} §8.1。形状是 {@code { items, total }}。
 *
 * <p>数据来源是 M07 的 {@code RequirementQueryFacade.findAllByIds}——<strong>一次
 * 批量调用</strong>，不是逐个（契约 §8.1）。M07 不可用时返回空列表 + 降级记录。
 *
 * <p><strong>关联需求没有独立的分页读用例</strong>：它的内容由详情读模型
 * （{@code TaskDetailView.requirements()}）提供，因此本响应从读模型列表构造，
 * {@code total} 即列表长度。
 *
 * @param items 关联需求
 * @param total 关联需求数
 */
public record TaskRequirementListResponse(List<TaskRequirementResponse> items, long total) {

    /**
     * 由读模型列表转换。
     *
     * @param views 关联需求读模型
     * @return 响应
     */
    public static TaskRequirementListResponse from(List<TaskRequirementView> views) {
        return new TaskRequirementListResponse(
                views.stream().map(TaskRequirementResponse::from).toList(), views.size());
    }
}

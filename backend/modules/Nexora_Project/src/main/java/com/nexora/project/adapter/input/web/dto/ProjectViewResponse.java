package com.nexora.project.adapter.input.web.dto;

import com.nexora.project.application.query.ProjectSavedView;
import java.time.Instant;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 项目视图响应。
 *
 * <p>对应 {@code 04-api-contract.md} §6.2。
 *
 * <p><strong>{@code filter} 以 JSON 对象返回，而不是转义后的字符串</strong>：
 * 契约示例是 {@code "filter": { "assigneeId": 42 }}。若返回字符串，
 * 前端会拿到一个需要二次 {@code JSON.parse} 的值——而「服务端不解释语义」
 * 不等于「服务端应该把它降级成字符串」。
 *
 * <p><strong>解析失败是不可能的，因此不吞异常</strong>：{@code ViewFilter} 在构造时
 * 已经校验过 JSON 合法性（{@code 02-domain-model.md} §7.2），能进库的值必然是合法 JSON。
 * 若这里仍然解析失败，说明数据被绕过领域层写入了——那时应该暴露而不是静默返回
 * {@code null}（静默会让「数据损坏」表现为「这个视图没有筛选条件」）。
 *
 * @param id        视图标识
 * @param projectId 项目标识
 * @param name      视图名称
 * @param layout    布局（{@code LIST} / {@code BOARD} / {@code CALENDAR} / {@code TIMELINE} / {@code TABLE}）
 * @param filter    筛选条件（JSON 对象），可为 {@code null}
 * @param groupBy   分组维度，可为 {@code null}
 * @param sortSpec  排序规格，可为 {@code null}
 * @param shared    是否项目内共享
 * @param ownerId   创建者账号标识（私有视图的唯一可见者）
 * @param createdAt 创建时间
 * @param updatedAt 更新时间
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record ProjectViewResponse(
        Long id,
        long projectId,
        String name,
        String layout,
        JsonNode filter,
        String groupBy,
        String sortSpec,
        boolean shared,
        String ownerId,
        Instant createdAt,
        Instant updatedAt) {

    /**
     * 由读模型构造响应。
     *
     * @param view       视图读模型
     * @param jsonMapper JSON 解析器（把存库的 JSON 文本还原为结构）
     * @return 响应
     */
    public static ProjectViewResponse from(ProjectSavedView view, JsonMapper jsonMapper) {
        String raw = view.filter();
        return new ProjectViewResponse(
                view.id(),
                view.projectId(),
                view.name(),
                view.layout(),
                raw == null || raw.isBlank() ? null : jsonMapper.readTree(raw),
                view.groupBy(),
                view.sortSpec(),
                view.shared(),
                view.ownerId(),
                view.createdAt(),
                view.updatedAt());
    }
}

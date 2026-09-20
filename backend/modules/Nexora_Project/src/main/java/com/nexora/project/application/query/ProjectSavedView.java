package com.nexora.project.application.query;

import com.nexora.project.domain.model.ProjectView;
import java.time.Instant;

/**
 * 已保存视图（View）的读模型。
 *
 * <p>对应 {@code 04-api-contract.md} §6.2 的 {@code GET} 响应项。
 *
 * <p><strong>为什么叫 {@code ProjectSavedView} 而不是 {@code ProjectViewView}</strong>：
 * 聚合已经叫 {@code ProjectView}，读模型再叠一个 {@code View} 后缀会得到
 * 「ViewView」这种无法口头交流的名字。业务上它就是「项目里保存下来的一个筛选视图」。
 *
 * <p>{@code filter} 以<strong>原始 JSON 文本</strong>返回：服务端只校验它是合法 JSON
 * 与长度（决策 D67），<strong>不解析语义</strong>。这里刻意不反序列化成 Map——
 * 反序列化再序列化会改变键序与数字形态，而调用方拿到的应该是「他存进去的那份」。
 *
 * @param id        视图标识
 * @param projectId 项目标识
 * @param name      视图名称
 * @param layout    布局
 * @param filter    筛选条件（原始 JSON 文本），可为 {@code null}
 * @param groupBy   分组维度，可为 {@code null}
 * @param sortSpec  排序规格，可为 {@code null}
 * @param shared    是否项目内共享
 * @param ownerId   创建者账号标识（私有视图的唯一可见者）
 * @param createdAt 创建时间
 * @param updatedAt 更新时间
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record ProjectSavedView(
        Long id,
        long projectId,
        String name,
        String layout,
        String filter,
        String groupBy,
        String sortSpec,
        boolean shared,
        String ownerId,
        Instant createdAt,
        Instant updatedAt) {

    /**
     * 由视图聚合构造读模型。
     *
     * @param view 视图
     * @return 读模型
     */
    public static ProjectSavedView of(ProjectView view) {
        return new ProjectSavedView(
                view.id(),
                view.projectId(),
                view.name(),
                view.layout().name(),
                view.filter() == null ? null : view.filter().json(),
                view.groupBy(),
                view.sortSpec(),
                view.shared(),
                view.ownerId(),
                view.createdAt(),
                view.updatedAt());
    }
}

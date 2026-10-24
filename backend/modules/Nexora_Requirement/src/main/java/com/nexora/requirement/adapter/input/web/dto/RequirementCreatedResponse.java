package com.nexora.requirement.adapter.input.web.dto;

import com.nexora.requirement.application.query.RequirementDetailView;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * 创建需求响应。
 *
 * <p>对应 {@code 04-api-contract.md} §3.1 的响应形状。它<strong>不是</strong>详情：
 * 契约刻意给了一个更小的对象（没有正文、没有自定义字段、没有时间戳集合）——
 * 「刚建好的草稿」不需要把全部字段回显一遍。
 *
 * <p>{@code allowedActions} 与 {@code myRole} 仍要给出：新建的草稿只允许
 * {@code submit} / {@code cancel}，前端据此渲染按钮；而 {@code myRole} 在
 * 「无项目草稿」下是 {@code OWNER}（创建者被视作草稿的所有者），
 * 这一点由后端统一解释，前端不猜。
 *
 * <p>⚠️ <strong>{@code version} 必须给出（2026-10-24 补，O-56）</strong>：
 * 本响应给了 {@code allowedActions}，而 {@code TransitionRequest.version} 是 {@code @NotNull}
 * —— 也就是说「给了动作清单，却不给执行它所需的字段」。缺了它，前端在创建后想立刻流转
 * 只能**再 GET 一次详情**（M08 的 {@code POST /tasks} 直接返回含 {@code version} 的完整详情，
 * 平台内不再有第二种形态）。
 *
 * @param id              需求标识
 * @param code            需求编码（后端生成，决策 D22）
 * @param title           标题
 * @param status          状态（恒为 {@code DRAFT}）
 * @param requirementType 类型
 * @param priority        优先级编码，可为 {@code null}
 * @param projectId       所属项目标识，可为 {@code null}
 * @param parentId        父需求标识，可为 {@code null}
 * @param path            物化路径
 * @param depth           深度
 * @param ownerEmployeeId 负责人员工标识，可为 {@code null}
 * @param dueDate         截止日期，可为 {@code null}
 * @param allowedActions  当前状态允许的动作清单
 * @param myRole          当前用户的项目角色名
 * @param version         乐观锁版本（流转时必须回传）
 * @param createdAt       创建时间
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record RequirementCreatedResponse(
        Long id,
        String code,
        String title,
        String status,
        String requirementType,
        String priority,
        Long projectId,
        Long parentId,
        String path,
        int depth,
        Long ownerEmployeeId,
        LocalDate dueDate,
        List<String> allowedActions,
        String myRole,
        long version,
        Instant createdAt) {

    /**
     * 由详情读模型取子集构造。
     *
     * <p>创建用例只返回标识，因此这里从「创建后立刻读到的详情」取字段——
     * 用同一份读模型保证「创建响应」与「详情响应」对同一字段的解释完全一致。
     *
     * @param view 详情读模型
     * @return 响应
     */
    public static RequirementCreatedResponse from(RequirementDetailView view) {
        return new RequirementCreatedResponse(
                view.id(),
                view.code(),
                view.title(),
                view.status(),
                view.requirementType(),
                view.priority(),
                view.projectId(),
                view.parentId(),
                view.path(),
                view.depth(),
                view.ownerEmployeeId(),
                view.dueDate(),
                view.allowedActions(),
                view.myRole(),
                view.version(),
                view.createdAt());
    }
}

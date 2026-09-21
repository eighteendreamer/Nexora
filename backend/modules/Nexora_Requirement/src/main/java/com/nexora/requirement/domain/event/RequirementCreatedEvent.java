package com.nexora.requirement.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 需求创建成功事件（含从模板创建）。
 *
 * <p>预期订阅方：M08（为需求建任务时需要知道需求已存在）、M19（通知）。
 * <strong>当前无订阅方</strong>（{@code 06-event-contract.md} §3.3）。
 *
 * <p>{@code status} 进载荷是因为「从模板创建」可能直接落到 {@code DRAFT}
 * 以外的状态（模板可预置状态），订阅方若假定「创建即 DRAFT」会判断错。
 *
 * <p>{@code projectId} 可空：{@code DRAFT} 阶段允许不选项目
 * （{@code 02-domain-model.md} §3.1），提交时才强制要求。
 * 订阅方必须处理 {@code null}——不能假定「需求一定有项目」。
 *
 * <p>{@code createdBy} 是<strong>账号标识</strong>而不是员工标识：
 * 它对应审计与变更记录的 {@code operator_id}（{@code 02-domain-model.md} §2.1）。
 * 四眼原则用的 {@code created_by_employee_id} 是另一个标识空间，
 * 且它是模块内部字段，不对外暴露。
 *
 * @param tenantId        租户标识
 * @param requirementId   需求标识
 * @param projectId       所属项目标识，可为 {@code null}（草稿未选项目）
 * @param code            需求编码（{@code REQ} + 6 位零填充，租户内唯一）
 * @param title           需求标题
 * @param requirementType 需求类型（{@code EPIC} / {@code STORY} / {@code SUBTASK}）
 * @param status          初始状态（{@code DRAFT}，从模板创建时可能不同）
 * @param ownerEmployeeId 负责人员工标识，可为 {@code null}
 * @param createdBy       创建人的账号标识
 * @param occurredAt      事件发生时间
 */
public record RequirementCreatedEvent(
        long tenantId,
        long requirementId,
        Long projectId,
        String code,
        String title,
        String requirementType,
        String status,
        Long ownerEmployeeId,
        String createdBy,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 编码 / 标题 / 类型 / 状态 / 创建人 / 发生时间为空
     */
    public RequirementCreatedEvent {
        Objects.requireNonNull(code, "需求编码不能为空");
        Objects.requireNonNull(title, "需求标题不能为空");
        Objects.requireNonNull(requirementType, "需求类型不能为空");
        Objects.requireNonNull(status, "需求状态不能为空");
        Objects.requireNonNull(createdBy, "创建人不能为空");
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}

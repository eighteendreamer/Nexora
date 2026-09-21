package com.nexora.requirement.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 需求被批准事件（{@code SUBMITTED / REVIEWING → APPROVED}）。
 *
 * <p><strong>这是本模块最重要的事件</strong>（{@code 06-event-contract.md} §3.2）：
 * 它是「需求正式进入研发」的信号，也是 M08（自动建任务）、M19（通知负责人）
 * 最可能订阅的一个。<strong>当前仍无订阅方</strong>。
 *
 * <p><strong>为什么载荷比其它流转事件厚</strong>：本事件的订阅方（M08）需要
 * 「编码 / 标题 / 类型 / 优先级 / 负责人」才能建出有意义的任务。
 * 若只有标识，M08 就必须为每条需求回查一次详情接口（N+1），
 * 而回查还要再走一遍 M07 的可见性判定。因此这里带上这几个标量——
 * 它们都是短字符串，成本极低。
 *
 * <p>但<strong>四条禁令仍然生效</strong>：不含需求正文、不含自定义字段取值、
 * 不含驳回 / 取消理由。标题是唯一进入载荷的长文本，它上限 256 字符，
 * 且是订阅方建任务时的必需字段（不可省）。
 *
 * <p>{@code asGovernor} 为什么进载荷：订阅方（如 M19 的通知）可能需要区别对待
 * ——代批的通知文案应说明「由管理员代批」。这与审计的 {@code asRole} 是同一信息的
 * 两种载体（{@code 06-event-contract.md} §3.2）。
 *
 * <p>{@code priority} 与 {@code ownerEmployeeId} 可空：两者都是可选字段。
 * 但 {@code projectId} 是 {@code long}——批准时必非空，因为提交时就要求有项目，
 * 而 {@code DRAFT} 之后项目不会被清空（{@code 02-domain-model.md} §3.1）。
 *
 * @param tenantId        租户标识
 * @param requirementId   需求标识
 * @param projectId       所属项目标识（批准时必非空）
 * @param code            需求编码
 * @param title           需求标题
 * @param requirementType 需求类型（{@code EPIC} / {@code STORY} / {@code SUBTASK}）
 * @param priority        优先级 code，可为 {@code null}
 * @param ownerEmployeeId 负责人员工标识，可为 {@code null}
 * @param approvedAt      批准时间
 * @param asGovernor      {@code true} 表示这是治理者代批（绕过了四眼原则）
 * @param operatorId      操作人的账号标识
 */
public record RequirementApprovedEvent(
        long tenantId,
        long requirementId,
        long projectId,
        String code,
        String title,
        String requirementType,
        String priority,
        Long ownerEmployeeId,
        Instant approvedAt,
        boolean asGovernor,
        String operatorId) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 编码 / 标题 / 类型 / 批准时间 / 操作人为空
     */
    public RequirementApprovedEvent {
        Objects.requireNonNull(code, "需求编码不能为空");
        Objects.requireNonNull(title, "需求标题不能为空");
        Objects.requireNonNull(requirementType, "需求类型不能为空");
        Objects.requireNonNull(approvedAt, "批准时间不能为空");
        Objects.requireNonNull(operatorId, "操作人不能为空");
    }
}

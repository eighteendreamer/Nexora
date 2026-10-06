package com.nexora.testcase.domain.event;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * 测试用例基本信息更新事件。
 *
 * <p>预期订阅方：M19（通知）、M13（报表）。<strong>当前无订阅方</strong>
 * （{@code 06-event-contract.md} §3.3）。
 *
 * <p>⚠️ <strong>只在 {@code ChangeSet} 非空时发布</strong>
 * （{@code 06-event-contract.md} §5.1 的「内容不变不发事件」三个落点之一）：
 * 用户反复点「保存」而什么都没改时<strong>不发事件</strong>——
 * 否则 M19 会推送一堆「用例已更新」而实际内容没变。
 *
 * <p><strong>带 {@code changedFields} 而不带旧值 / 新值</strong>：
 * 新值可能含用例正文（{@code precondition} 里的测试账号密码），
 * 而旧值同样敏感。字段名清单<strong>足以让订阅方判断「要不要处理」</strong>，
 * 需要值的时候回查。
 *
 * <p><strong>{@code changedFields} 用 {@code List<String>} 而不是枚举集合</strong>
 * （{@code 06-event-contract.md} §3.4 禁令 3）：
 * 订阅方不会因为 M09 加了一个字段而编译失败，但<strong>必须处理未知值</strong>。
 *
 * @param tenantId      租户标识
 * @param testCaseId    用例标识
 * @param projectId     所属 M06 项目
 * @param changedFields 发生变化的字段名清单（聚合的字段名，如 {@code title} / {@code priority}）
 * @param occurredAt    事件发生时间
 */
public record TestCaseUpdatedEvent(
        long tenantId,
        long testCaseId,
        long projectId,
        List<String> changedFields,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException     字段清单或发生时间为空
     * @throws IllegalArgumentException 字段清单为空（空变更不应发事件）
     */
    public TestCaseUpdatedEvent {
        Objects.requireNonNull(changedFields, "变更字段清单不能为空");
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
        if (changedFields.isEmpty()) {
            throw new IllegalArgumentException(
                    "空变更不应发布 TestCaseUpdatedEvent（06-event-contract.md §5.1）");
        }
        changedFields = List.copyOf(changedFields);
    }
}

package com.nexora.testcase.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 用例关联需求 / 任务变更事件（<strong>跨模块关联的唯一信号</strong>）。
 *
 * <p>预期订阅方：M07（需求侧「有哪些用例覆盖了我」）、M08（任务侧）、
 * M13（覆盖率报表）、M19（通知）。<strong>当前无订阅方</strong>
 * （{@code 06-event-contract.md} §3.3）。
 *
 * <p><strong>为什么 {@code linkType} 用 {@code String} 而不是两个事件</strong>
 * （{@code 06-event-contract.md} §3.2.2）：
 *
 * <table border="1">
 *   <caption>两种方案的代价</caption>
 *   <tr><th>方案</th><th>代价</th></tr>
 *   <tr><td>两个事件（{@code RequirementLinkedEvent} / {@code TaskLinkedEvent}）</td>
 *       <td>订阅方要写两个 handler，而<strong>它做的事几乎一样</strong>
 *           （「某用例的关联变了」）；且将来若加第三种关联类型，要<strong>再加一个事件</strong></td></tr>
 *   <tr><td><strong>一个事件 + {@code linkType}（本设计）</strong></td>
 *       <td>订阅方要 {@code switch} 一下 {@code linkType}，
 *           且<strong>必须处理未知值</strong>（禁令 3 的同一理由）</td></tr>
 * </table>
 *
 * <p><strong>{@code targetId} 为 {@code null} = 解除关联</strong>
 * （与 {@code 04-api-contract.md} §8.3 的三种请求体语义对应）。
 *
 * <p>⚠️ <strong>为什么带 {@code targetId} 而不带 {@code targetTitle}</strong>
 * （{@code 02-domain-model.md} §12.3 禁令 3）：
 * 需求的标题<strong>属于 M07</strong>，把它复制进 M09 的事件等于
 * <strong>在事件里存了一份会漂移的副本</strong>。
 * 订阅方需要标题时<strong>回查 M07</strong>（那会经过权限与可见性判定）。
 *
 * <p>⚠️ <strong>本事件只覆盖「关联需求 / 任务」</strong>。
 * 标签变更（{@code test_case_tag}）<strong>不发事件</strong>：
 * 标签的变更由 {@code TestCaseUpdatedEvent} 的 {@code changedFields} 承载
 * （字段名 {@code tagIds}）。
 *
 * @param tenantId   租户标识
 * @param testCaseId 用例标识
 * @param projectId  所属 M06 项目
 * @param linkType   关联类型：{@code "REQUIREMENT"} / {@code "TASK"}（订阅方必须处理未知值）
 * @param targetId   关联目标的标识；{@code null} 表示解除关联
 * @param occurredAt 事件发生时间
 */
public record TestCaseLinkedEvent(
        long tenantId,
        long testCaseId,
        long projectId,
        String linkType,
        Long targetId,
        Instant occurredAt) {

    /** 关联类型：M07 需求。 */
    public static final String LINK_TYPE_REQUIREMENT = "REQUIREMENT";

    /** 关联类型：M08 任务 / 缺陷。 */
    public static final String LINK_TYPE_TASK = "TASK";

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 关联类型或发生时间为空
     */
    public TestCaseLinkedEvent {
        Objects.requireNonNull(linkType, "关联类型不能为空");
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}

package com.nexora.testcase.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 测试用例创建成功事件。
 *
 * <p>预期订阅方：M13（覆盖率报表：某需求下有多少用例）、M19（通知）。
 * <strong>当前无订阅方</strong>（{@code 06-event-contract.md} §3.3）。
 *
 * <p>⚠️ <strong>本事件不带 {@code title}</strong>
 * （{@code 06-event-contract.md} §3.4 的「四个看起来应该带但刻意不带」之一）：
 * 事件的定位是「<strong>通知发生了什么</strong>」，不是「<strong>传输数据</strong>」。
 * 订阅方需要标题时<strong>回查</strong>（那会经过权限与可见性判定）。
 *
 * <p>⚠️ <strong>更关键的是不带用例正文</strong>
 * （{@code description} / {@code precondition} / {@code expectedResult} / 步骤内容）：
 * <strong>本模块的正文风险高于 M07 / M08</strong> ——
 * 用例的 {@code precondition} 里<strong>经常写着测试账号与密码</strong>，
 * 而<strong>事件会被序列化进日志</strong>。
 *
 * <p><strong>{@code code} 是安全可带的</strong>：它是「能引用」的标识，
 * 不含任何内容，且订阅方（M13）需要一个稳定的锚点。
 *
 * @param tenantId      租户标识
 * @param testCaseId    用例标识
 * @param projectId     所属 M06 项目
 * @param testProjectId 所属测试项目
 * @param testSuiteId   所属套件；{@code null} 表示未分组
 * @param code          用例编码，如 {@code TC000123}
 * @param occurredAt    事件发生时间
 */
public record TestCaseCreatedEvent(
        long tenantId,
        long testCaseId,
        long projectId,
        long testProjectId,
        Long testSuiteId,
        String code,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 编码或发生时间为空
     */
    public TestCaseCreatedEvent {
        Objects.requireNonNull(code, "用例编码不能为空");
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}

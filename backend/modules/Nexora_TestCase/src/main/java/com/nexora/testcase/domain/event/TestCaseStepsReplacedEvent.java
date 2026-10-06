package com.nexora.testcase.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 测试步骤整组替换事件。
 *
 * <p>预期订阅方：M13（报表）、M19（通知）。<strong>当前无订阅方</strong>
 * （{@code 06-event-contract.md} §3.3）。
 *
 * <p>⚠️ <strong>只在内容真的变化时发布</strong>
 * （{@code 06-event-contract.md} §5.1 的「内容不变不发事件」三个落点之一，
 * 由 {@code TestCaseStepList.hasSameContent} 判定）：
 * 若漏掉，「用户反复点保存」会<strong>在每次点击都发一个事件</strong>，
 * 而 M09 当前<strong>订阅方为 0</strong>——这个噪声要等到 M13 交付才暴露，
 * 届时排查已经很难定位到源头。
 *
 * <p><strong>带 {@code stepCount} 而不带步骤内容</strong>：
 * 它是一个数字，能回答「步骤变多了还是变少了」而<strong>不泄露内容</strong>。
 * 步骤的 {@code action} / {@code testData} / {@code expectedResult}
 * 可能含客户数据与测试账号密码，属于禁令 1。
 *
 * <p>⚠️ <strong>只带替换后的数量，不带替换前的</strong>：
 * 旧数量订阅方可以从上一条事件（或回查）得到，而多带一个字段
 * 就多一处需要保持正确的数据。若订阅方确实需要差值，
 * 它可以从 {@code test_case_change_log} 的摘要里读到
 * （那里记的是 {@code "3 步"} → {@code "5 步"}）。
 *
 * @param tenantId   租户标识
 * @param testCaseId 用例标识
 * @param projectId  所属 M06 项目
 * @param stepCount  替换后的步骤数
 * @param occurredAt 事件发生时间
 */
public record TestCaseStepsReplacedEvent(
        long tenantId,
        long testCaseId,
        long projectId,
        int stepCount,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException     发生时间为空
     * @throws IllegalArgumentException 步骤数为负
     */
    public TestCaseStepsReplacedEvent {
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
        if (stepCount < 0) {
            throw new IllegalArgumentException("步骤数不能为负：" + stepCount);
        }
    }
}

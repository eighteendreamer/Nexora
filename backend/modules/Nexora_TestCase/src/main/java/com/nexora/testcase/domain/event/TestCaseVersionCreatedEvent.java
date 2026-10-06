package com.nexora.testcase.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 用例新版本生成事件（<strong>M09 独有</strong>）。
 *
 * <p>预期订阅方：M13（「用例变更频次」报表）、M19（通知）。
 * <strong>当前无订阅方</strong>（{@code 06-event-contract.md} §3.3）。
 *
 * <p>⚠️ <strong>本事件必须是「关键变更才发」</strong>
 * （{@code 06-event-contract.md} §3.2.3）：
 *
 * <table border="1">
 *   <caption>若每次写都发</caption>
 *   <tr><th>后果</th></tr>
 *   <tr><td>订阅方（M13）会收到大量<strong>内容相同</strong>的版本事件 →
 *           「这条用例这一周改了多少次」变成一个巨大的数字，
 *           而其中大部分是<strong>改标题</strong></td></tr>
 * </table>
 *
 * <p>因此<strong>只有生成新版本的写操作才发</strong>
 * （即 {@code TestCaseVersionPolicy.decide} 判定为「需要新版本」时）。
 * 「什么算关键变更」由该策略唯一决定
 * （步骤 / 用例级 {@code precondition} / 用例级 {@code expectedResult}）。
 *
 * <p>⚠️ <strong>{@code versionNo} 是业务版本号，不是乐观锁 {@code version}</strong>
 * （{@code 02-domain-model.md} §2.1.2 的区分）：
 * <ul>
 *   <li>{@code versionNo} —— <strong>用例内</strong>递增，只在关键变更时 +1，
 *       是订阅方能用来做「这版和上版比什么变了」的<strong>锚点</strong></li>
 *   <li>{@code version}（乐观锁）—— <strong>不带</strong>。它是本模块的
 *       并发控制细节，订阅方不需要、也不该知道</li>
 * </ul>
 *
 * <p>⚠️ <strong>不带 {@code snapshot} 的任何内容</strong>
 * （{@code 06-event-contract.md} §3.4 禁令 2）：它是历史内容的完整副本，
 * 含禁令 1 的全部风险（测试账号密码），且体积可能很大。
 *
 * @param tenantId   租户标识
 * @param testCaseId 用例标识
 * @param projectId  所属 M06 项目
 * @param versionNo  业务版本号（从 1 开始，用例内递增）
 * @param occurredAt 事件发生时间
 */
public record TestCaseVersionCreatedEvent(
        long tenantId,
        long testCaseId,
        long projectId,
        int versionNo,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException     发生时间为空
     * @throws IllegalArgumentException 版本号小于 1
     */
    public TestCaseVersionCreatedEvent {
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
        if (versionNo < 1) {
            throw new IllegalArgumentException("业务版本号必须从 1 开始：" + versionNo);
        }
    }
}

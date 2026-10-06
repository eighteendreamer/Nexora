package com.nexora.testcase.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 用例附件登记事件。
 *
 * <p>预期订阅方：M19（通知）。<strong>当前无订阅方</strong>
 * （{@code 06-event-contract.md} §3.3）。
 *
 * <p>⚠️ <strong>本事件带 {@code fileName}，这是禁令 1 的一处明示例外</strong>
 * （{@code 06-event-contract.md} §3.4 的注记）：
 *
 * <table border="1">
 *   <caption>为什么 {@code fileName} 可以带</caption>
 *   <tr><th>论点</th><th>内容</th></tr>
 *   <tr><td>它是<strong>元数据</strong>不是内容</td>
 *       <td>它在 {@code test_case_attachment} 表里<strong>本来就是一列</strong></td></tr>
 *   <tr><td>它的价值 &gt; 风险</td>
 *       <td>M19 做通知时「上传了 登录流程图.png」比「上传了一个附件」有用得多</td></tr>
 * </table>
 *
 * <p><strong>判据：元数据可以带，内容不可以带。</strong>
 * {@code fileName} 是元数据，{@code precondition} 是内容。
 *
 * <p>⚠️ <strong>{@code storageKey} 不带</strong>：它是<strong>敏感值</strong>
 * （拿到它就能直接访问对象），{@code 03-database-design.md} §6.2 有同一禁令。
 * 而且此时它<strong>本来就是空的</strong>——本事件在「登记元数据」时发布，
 * 上传尚未发生（{@code UploadStatus.PENDING}）。
 *
 * <p>⚠️ <strong>本事件在「登记」时发布，不在「确认上传完成」时发布</strong>：
 * 这与事件的语义一致（「登记了一个附件」）。
 * 上传完成是一个<strong>后续的、可能永远不发生的</strong>动作
 * （用户可能放弃上传），为它单独发一个事件会让订阅方
 * 收到一堆「上传完成」而其中一部分的附件随后从未被使用。
 *
 * @param tenantId     租户标识
 * @param testCaseId   用例标识
 * @param projectId    所属 M06 项目
 * @param attachmentId 附件标识
 * @param fileName     原文件名（**元数据**，可携带）
 * @param occurredAt   事件发生时间
 */
public record TestCaseAttachmentAddedEvent(
        long tenantId,
        long testCaseId,
        long projectId,
        long attachmentId,
        String fileName,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 文件名或发生时间为空
     */
    public TestCaseAttachmentAddedEvent {
        Objects.requireNonNull(fileName, "附件文件名不能为空");
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}

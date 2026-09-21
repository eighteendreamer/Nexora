package com.nexora.requirement.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 需求附件元数据登记事件。
 *
 * <p>预期订阅方：M08（任务里引用附件）、M19。<strong>当前无订阅方</strong>。
 *
 * <p><strong>触发时机是「元数据登记后」，不是「上传完成后」</strong>：
 * 登记时附件状态是 {@code PENDING}（{@code AttachmentStatus}），
 * 之后才由「更新上传状态」接口流转到 {@code READY} 或 {@code FAILED}。
 * 本事件<strong>刻意不携带状态</strong>——{@code 02-domain-model.md} §11.1 的载荷要点里没有它。
 * 订阅方若要判断「能不能下载」，必须回查附件列表（或等将来补一个
 * {@code AttachmentStatusChangedEvent}），不能假定「收到本事件就等于文件可用」。
 *
 * <p><strong>载荷里没有 {@code storageKey}</strong>（{@code 06-event-contract.md}
 * §3.4 禁令 4）：它是对象存储的内部标识，泄露后配合其它漏洞可能被利用。
 * 需要下载地址的一方走 M07 的附件下载接口——那里会重新做权限判定并签发
 * 短时效的预签名 URL，而事件里的 {@code storageKey} 是<strong>永久有效</strong>的。
 *
 * <p>{@code fileName} 进载荷是刻意保留的：它上限 256 字符，
 * 是订阅方（如任务详情里的附件列表）展示所必需的信息，且不含凭据形态
 * （{@code AttachmentFileName} 在构造时已拒绝 {@code /}、{@code \}、{@code ..}）。
 *
 * @param tenantId      租户标识
 * @param requirementId 需求标识
 * @param attachmentId  附件标识
 * @param fileName      原始文件名（已去除路径成分）
 * @param operatorId    操作人的账号标识
 * @param occurredAt    事件发生时间
 */
public record RequirementAttachmentAddedEvent(
        long tenantId,
        long requirementId,
        long attachmentId,
        String fileName,
        String operatorId,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 文件名 / 操作人 / 发生时间为空
     */
    public RequirementAttachmentAddedEvent {
        Objects.requireNonNull(fileName, "文件名不能为空");
        Objects.requireNonNull(operatorId, "操作人不能为空");
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}

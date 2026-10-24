package com.nexora.requirement.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.state.AttachmentUploadStates;
import com.nexora.requirement.domain.RequirementErrorCode;

/**
 * 附件上传状态。
 *
 * <pre>
 * PENDING ──confirm──▶ READY
 *    │
 *    └──fail──▶ FAILED ──retry──▶ PENDING
 * </pre>
 *
 * <table border="1">
 *   <caption>流转的触发者</caption>
 *   <tr><th>流转</th><th>谁触发</th></tr>
 *   <tr><td>{@code PENDING → READY}</td>
 *       <td>前端直传完成后回调 {@code PATCH /attachments/{id}} 带 {@code uploadStatus = READY}</td></tr>
 *   <tr><td>{@code PENDING → FAILED}</td><td>同上，带 {@code FAILED}</td></tr>
 *   <tr><td>{@code FAILED → PENDING}</td><td>重试（前端重新走上传流程）</td></tr>
 * </table>
 *
 * <p><strong>已知的信任缺口</strong>（决策 D31）：{@code PENDING → READY} 时 M07
 * <strong>不校验对象是否真的存在</strong>（那需要 M19 的 {@code exists} 接口，尚未交付）。
 * 前端可以回调 {@code READY} 但实际没上传，此时列表显示「可下载」、点击后 404。
 * 影响限于「某个附件下载失败」，不是安全问题（{@code storage_key} 是随机生成的，猜不到）。
 *
 * <p><strong>「前端直传 + 回调登记」是假设</strong>：M19 的设计文档不存在，
 * 实施文档只登记了模块与选型，未规定直传还是中转
 * （10-open-questions.md §7 第 5 项）。若 M19 最终采用后端中转，
 * 本状态机会简化（没有 {@code PENDING} 的窗口）。
 */
public enum AttachmentStatus {

    /** 已登记元数据，等待前端回调确认（超过 24 小时仍 {@code PENDING} 的靠运维巡检发现）。 */
    PENDING,

    /** 上传完成，可下载。 */
    READY,

    /** 上传失败，可重试（回到 {@code PENDING}）。 */
    FAILED;

    /**
     * 校验是否可以流转到目标状态（<strong>状态机的唯一实现</strong>）。
     *
     * <p>与需求主体的 8 态同一纪律：<strong>先校验、后副作用</strong>。
     * 本方法只做校验，调用方（聚合）在校验通过后才改字段。
     *
     * @param target 目标状态
     * @throws NexoraException 流转非法
     */
    public void requireTransitionTo(AttachmentStatus target) {
        // ⚠️ 转移判定走 Core 的**唯一实现**（`AttachmentUploadStates.allowsTransition`）——
        //    此前 M07/M08/M09 各写一份逐字相同的表达式（TD-20）。
        //    **状态机只有一处**，而错误码与文案仍归本模块（契约的一部分）。
        if (!AttachmentUploadStates.allowsTransition(name(), target.name())) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_ATTACHMENT_STATUS_INVALID,
                    "附件上传状态不允许从 " + this + " 流转到 " + target);
        }
    }

    /**
     * 是否已完成（可下载）。
     *
     * @return {@code READY} 返回 {@code true}
     */
    public boolean downloadable() {
        // ⚠️ 委托 Core 的唯一实现（TD-20）
        return AttachmentUploadStates.downloadable(name());
    }
}

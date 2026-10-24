package com.nexora.testcase.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.state.AttachmentUploadStates;
import com.nexora.testcase.domain.TestCaseErrorCode;

/**
 * 附件上传状态（3 值，与库层 {@code ck_test_case_attachment_status} 一致）。
 *
 * <pre>
 * PENDING ──confirm──▶ READY
 *    │
 *    └──fail──▶ FAILED ──retry──▶ PENDING
 * </pre>
 *
 * <p><strong>与 M07 的 {@code AttachmentStatus}、M08 的 {@code UploadStatus} 逐字同源</strong>：
 * M09 只存附件元数据 + 外部对象键，不存文件内容（M19 Storage 未交付）。
 *
 * <p><strong>为什么状态机放在枚举里</strong>（与主体的 4 态不同）：
 * 附件上传状态是<strong>一条链</strong>（3 个状态、3 条边），不是有分支的图——
 * 放进枚举不会让它变成「规则表容器」，反而让「状态与边」定义在一起。
 *
 * <p><strong>已知的信任缺口</strong>：{@code PENDING → READY} 时
 * <strong>不校验对象是否真的存在</strong>（那需要 M19 的 {@code exists} 接口，尚未交付）。
 * 影响限于「某个附件下载失败」，不是安全问题（{@code storage_key} 是随机生成的，猜不到）。
 */
public enum UploadStatus {

    /** 已登记元数据，等待前端回调确认（超过 24 小时仍 {@code PENDING} 的靠运维巡检发现）。 */
    PENDING,

    /** 上传完成，可下载。 */
    READY,

    /** 上传失败，可重试（回到 {@code PENDING}）。 */
    FAILED;

    /**
     * 校验是否可以流转到目标状态（<strong>状态机的唯一实现</strong>）。
     *
     * <p>与主体状态机同一纪律：<strong>先校验、后副作用</strong>。
     * 本方法只做校验，调用方（聚合）在校验通过后才改字段。
     *
     * @param target 目标状态
     * @throws NexoraException 流转非法
     */
    public void requireTransitionTo(UploadStatus target) {
        if (target == null) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_ATTACHMENT_NOT_WRITABLE, "目标上传状态不能为空");
        }
        // ⚠️ 转移判定走 Core 的**唯一实现**（`AttachmentUploadStates.allowsTransition`）——
        //    此前 M07/M08/M09 各写一份逐字相同的表达式（TD-20）。
        //    **状态机只有一处**，而错误码与文案仍归本模块（契约的一部分）。
        if (!AttachmentUploadStates.allowsTransition(name(), target.name())) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_ATTACHMENT_NOT_WRITABLE,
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

    /**
     * 是否已终结（{@code READY} / {@code FAILED} 都不允许再改元数据）。
     *
     * @return 终结返回 {@code true}
     */
    public boolean settled() {
        // ⚠️ 委托 Core 的唯一实现（TD-20）
        return AttachmentUploadStates.settled(name());
    }
}

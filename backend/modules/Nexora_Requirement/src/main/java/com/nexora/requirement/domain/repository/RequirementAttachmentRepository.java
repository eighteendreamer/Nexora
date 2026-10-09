package com.nexora.requirement.domain.repository;

import com.nexora.requirement.domain.model.AttachmentStatus;
import com.nexora.requirement.domain.model.RequirementAttachment;
import java.util.List;
import java.util.Optional;

/**
 * 需求附件仓储。
 *
 * <p>所有方法显式带 {@code tenantId}，不提供「不带租户查全部」的重载。
 *
 * <p><strong>附件用物理删除</strong>（与评论的软删除刻意不同）：
 * 附件是「文件」的元数据，删掉元数据后文件本身仍在对象存储里（M19 的事），
 * 而「某个附件曾经存在过」这个信息由审计承载。评论是<strong>业务内容</strong>
 * （讨论上下文会因删除而断裂），因此它用软删除。
 */
public interface RequirementAttachmentRepository {

    /**
     * 插入附件元数据。
     *
     * @param attachment 附件（{@code id} 为空）
     * @return 插入后的附件（含生成的标识）
     */
    RequirementAttachment insert(RequirementAttachment attachment);

    /**
     * 更新上传状态。
     *
     * @param tenantId 租户标识
     * @param id       附件标识
     * @param status   目标状态
     * @return 影响行数（0 表示附件不存在）
     */
    int updateStatus(long tenantId, long id, AttachmentStatus status);

    /**
     * 按对象存储键更新上传状态（<strong>供 M19 的事件订阅者使用</strong>）。
     *
     * <p>⚠️ <strong>为什么按 key 而不是按 id</strong>：M19 的事件载荷里只有
     * {@code key}（它不认识本模块的附件 id）—— 而「消费方存的就是这个 key」
     * 正是事件契约 {@code 06-event-contract.md} §3.1 选择把 key 放进载荷的理由。
     *
     * <p>⚠️ <strong>为什么它天然幂等</strong>（{@code 06-event-contract.md} §6.3）：
     * {@code UPDATE … WHERE storage_key = ?} 第二次执行影响 0 行。
     * 因此事件重复投递<strong>不会</strong>产生「重复置位」的副作用。
     *
     * <p>⚠️ <strong>仍然带 {@code tenantId}</strong>：事件里的 {@code key} 已含租户前缀，
     * 但「跨租户隔离靠仓储层的 SQL 条件」是本项目的硬约束
     * （{@code Nexora_Storage/01-module-design.md} D5 第 2 条）——
     * 不靠应用层过滤，也不靠前缀。
     *
     * @param tenantId   租户标识
     * @param storageKey 对象存储键
     * @param status     目标状态
     * @return 影响行数（0 表示没有附件用这个 key）
     */
    int updateStatusByStorageKey(long tenantId, String storageKey, AttachmentStatus status);

    /**
     * 物理删除附件元数据。
     *
     * @param tenantId 租户标识
     * @param id       附件标识
     * @return 影响行数（0 表示附件不存在）
     */
    int delete(long tenantId, long id);

    /**
     * 按标识查询。
     *
     * @param tenantId 租户标识
     * @param id       附件标识
     * @return 附件，不存在时为空
     */
    Optional<RequirementAttachment> findById(long tenantId, long id);

    /**
     * 某需求的附件列表（按上传时间升序）。
     *
     * @param tenantId      租户标识
     * @param requirementId 需求标识
     * @return 附件列表
     */
    List<RequirementAttachment> listByRequirement(long tenantId, long requirementId);

    /**
     * 某需求的附件计数（用于上限校验）。
     *
     * @param tenantId      租户标识
     * @param requirementId 需求标识
     * @return 附件数
     */
    int countByRequirement(long tenantId, long requirementId);
}

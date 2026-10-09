package com.nexora.notification.domain.repository;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.notification.domain.model.Notification;
import com.nexora.notification.domain.model.NotificationStatus;
import java.time.Instant;
import java.util.Optional;

/**
 * 通知仓储（{@code 03-database-design.md} §五）。
 *
 * <h2>⚠️⚠️ 收件箱的三个方法<u>必须</u>带 {@code recipientUserId}</h2>
 * <p>收件箱的五个端点<strong>没有权限点</strong>（{@code 04} §1.1）——
 * 「只能看自己的」这件事<strong>全靠这里的过滤条件</strong>。
 * 漏掉它 = <strong>任何人能读全租户的通知</strong>，而且<strong>不会报错</strong>。
 *
 * <p>⚠️ 因此本接口<strong>刻意不提供</strong>「只按 {@code tenantId} 查通知」的方法 ——
 * 用接口的形状强制这一点（与 M19 的 {@code StorageObjectRepository} 同一纪律）。
 *
 * <h2>⚠️ 不提供物理 {@code delete}</h2>
 * <p>通知是<strong>收件人的历史</strong>（{@code 04} §六）——
 * 没有「删除通知」这个动作，只有「已读」。用接口的形状强制它。
 */
public interface NotificationRepository {

    /**
     * 按标识查（带租户过滤）。
     *
     * <p>⚠️ <strong>它只用于「管理侧」的读取</strong>（如投递任务、事件载荷的补全）。
     * 收件箱的读<strong>必须</strong>用 {@link #findByIdForRecipient}。
     *
     * @param tenantId 租户标识
     * @param id       通知标识
     * @return 通知，不存在时为空
     */
    Optional<Notification> findById(long tenantId, long id);

    /**
     * 按标识查（<strong>带收件人过滤</strong>）—— 收件箱详情与标记已读用。
     *
     * <p>⚠️ 不属于该收件人时返回<strong>空</strong>（调用方转 404）——
     * <strong>不</strong>用 403：403 会外泄「这条通知存在」（{@code MEMORY.md} 4.10）。
     *
     * @param tenantId        租户标识
     * @param recipientUserId 收件人账号 id
     * @param id              通知标识
     * @return 通知，不存在或不属于该收件人时为空
     */
    Optional<Notification> findByIdForRecipient(long tenantId, long recipientUserId, long id);

    /**
     * 收件箱列表（**只返回自己的**）。
     *
     * <p>⚠️ 计数与列表<strong>必须用同一组条件</strong> —— 否则会出现
     * 「列表 3 条、总数 10 条」（M09 踩过）。
     *
     * @param tenantId        租户标识
     * @param recipientUserId 收件人账号 id
     * @param unreadOnly      只看未读
     * @param page            页码（从 1 开始）
     * @param pageSize        每页条数
     * @return 分页结果
     */
    PageSlice<Notification> listInbox(
            long tenantId, long recipientUserId, boolean unreadOnly, int page, int pageSize);

    /**
     * 未读数（顶栏红点）。
     *
     * <p>⚠️ 走 {@code idx_notification_unread} 部分索引（只扫未读行）——
     * 已读的行会持续增长，全表索引会越来越慢。
     *
     * @param tenantId        租户标识
     * @param recipientUserId 收件人账号 id
     * @return 未读条数
     */
    long countUnread(long tenantId, long recipientUserId);

    /**
     * 全部已读（**只影响自己**）。
     *
     * @param tenantId        租户标识
     * @param recipientUserId 收件人账号 id
     * @param operator        操作人
     * @param now             时刻
     * @return 影响的行数
     */
    int markAllRead(long tenantId, long recipientUserId, String operator, Instant now);

    /**
     * 列表查询（**管理侧**，按状态筛选）。
     *
     * @param tenantId 租户标识
     * @param status   状态过滤，{@code null} 表示全部
     * @param page     页码（从 1 开始）
     * @param pageSize 每页条数
     * @return 分页结果
     */
    PageSlice<Notification> list(long tenantId, NotificationStatus status, int page, int pageSize);

    /**
     * 插入并<strong>回填数据库生成的主键</strong>（{@code MEMORY.md} 2.11）。
     *
     * @param notification 新通知（{@code id} 为 {@code null}）
     * @return 带主键的通知
     */
    Notification insert(Notification notification);

    /**
     * 乐观锁更新。
     *
     * <p>⚠️ <strong>返回 {@code Optional.empty()} 而不是抛异常</strong> ——
     * 版本冲突是<strong>业务上的正常结果</strong>（投递任务与人工操作可能撞上）。
     *
     * @param notification 带当前 {@code version} 的通知
     * @return 更新后的通知；版本不匹配时为空
     */
    Optional<Notification> updateWithVersion(Notification notification);
}

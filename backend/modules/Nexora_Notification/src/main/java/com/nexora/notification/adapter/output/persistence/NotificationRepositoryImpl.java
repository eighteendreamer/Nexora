package com.nexora.notification.adapter.output.persistence;

import static com.nexora.notification.adapter.output.persistence.entity.table.NotificationEntityTableDef.NOTIFICATION_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.notification.adapter.output.persistence.entity.NotificationEntity;
import com.nexora.notification.adapter.output.persistence.mapper.NotificationMapper;
import com.nexora.notification.domain.model.Notification;
import com.nexora.notification.domain.model.NotificationStatus;
import com.nexora.notification.domain.model.TemplateCode;
import com.nexora.notification.domain.repository.NotificationRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 通知仓储实现。
 *
 * <h2>⚠️⚠️ 收件箱的三个方法<u>必须</u>带 {@code recipient_user_id}</h2>
 * <p>收件箱的五个端点<strong>没有权限点</strong>（{@code 04} §1.1）——
 * 「只能看自己的」这件事<strong>全靠这里的 SQL 条件</strong>。
 * 漏掉它 = <strong>任何人能读全租户的通知</strong>，而且<strong>不会报错</strong>。
 *
 * <p>⚠️ 因此本实现里 {@code findByIdForRecipient} / {@code listInbox} / {@code countUnread} /
 * {@code markAllRead} <strong>四个方法都有那个条件</strong>，且它是
 * <strong>独立的一行</strong>（便于 grep 复核：漏掉任何一个都会在评审里显形）。
 *
 * <h2>⚠️ 没有物理删除</h2>
 * <p>通知是收件人的历史（{@code 04} §六）—— 只有「已读」。
 */
@Repository
public class NotificationRepositoryImpl implements NotificationRepository {

    private final NotificationMapper notificationMapper;

    /**
     * 构造。
     *
     * @param notificationMapper 通知 Mapper
     */
    public NotificationRepositoryImpl(NotificationMapper notificationMapper) {
        this.notificationMapper = notificationMapper;
    }

    @Override
    public Optional<Notification> findById(long tenantId, long id) {
        NotificationEntity entity =
                notificationMapper.selectOneByQuery(
                        QueryWrapper.create()
                                .where(NOTIFICATION_ENTITY.ID.eq(id))
                                .and(NOTIFICATION_ENTITY.TENANT_ID.eq(tenantId)));
        return Optional.ofNullable(entity).map(NotificationRepositoryImpl::toDomain);
    }

    @Override
    public Optional<Notification> findByIdForRecipient(
            long tenantId, long recipientUserId, long id) {
        NotificationEntity entity =
                notificationMapper.selectOneByQuery(
                        QueryWrapper.create()
                                .where(NOTIFICATION_ENTITY.ID.eq(id))
                                .and(NOTIFICATION_ENTITY.TENANT_ID.eq(tenantId))
                                // ⚠️ 跨用户防线：不属于该收件人时返回空（调用方转 404）
                                .and(NOTIFICATION_ENTITY.RECIPIENT_USER_ID.eq(recipientUserId)));
        return Optional.ofNullable(entity).map(NotificationRepositoryImpl::toDomain);
    }

    @Override
    public PageSlice<Notification> listInbox(
            long tenantId, long recipientUserId, boolean unreadOnly, int page, int pageSize) {
        // ⚠️ 计数与列表用**同一组条件**（否则「列表 3 条、总数 10 条」）
        long total = notificationMapper.selectCountByQuery(inboxFilter(tenantId, recipientUserId, unreadOnly));
        List<NotificationEntity> entities =
                notificationMapper.selectListByQuery(
                        inboxFilter(tenantId, recipientUserId, unreadOnly)
                                // ⚠️ 倒序 + id 参与排序：给同一 created_at 一个稳定顺序
                                .orderBy(NOTIFICATION_ENTITY.ID.desc())
                                .limit((page - 1) * pageSize, pageSize));
        return new PageSlice<>(
                entities.stream().map(NotificationRepositoryImpl::toDomain).toList(),
                total, page, pageSize);
    }

    @Override
    public long countUnread(long tenantId, long recipientUserId) {
        // ⚠️ 走 idx_notification_unread 部分索引（只扫未读行）
        return notificationMapper.selectCountByQuery(
                QueryWrapper.create()
                        .where(NOTIFICATION_ENTITY.TENANT_ID.eq(tenantId))
                        .and(NOTIFICATION_ENTITY.RECIPIENT_USER_ID.eq(recipientUserId))
                        .and(NOTIFICATION_ENTITY.READ_AT.isNull()));
    }

    @Override
    public int markAllRead(long tenantId, long recipientUserId, String operator, Instant now) {
        NotificationEntity patch = new NotificationEntity();
        patch.setReadAt(now);
        patch.setUpdatedBy(operator);
        patch.setUpdatedAt(now);

        QueryWrapper wrapper =
                QueryWrapper.create()
                        .where(NOTIFICATION_ENTITY.TENANT_ID.eq(tenantId))
                        .and(NOTIFICATION_ENTITY.RECIPIENT_USER_ID.eq(recipientUserId))
                        // ⚠️ 只改未读的行 —— 重复调用不该刷新已读行的 read_at
                        .and(NOTIFICATION_ENTITY.READ_AT.isNull());
        // ⚠️ ignoreNulls = true：本方法只写三列，其余列**不能**被覆盖成 null
        //    （MEMORY.md 2.10 的反面用法：这里的 SQL 形状是「列 = 固定值」，因此可行）
        return notificationMapper.updateByQuery(patch, true, wrapper);
    }

    @Override
    public PageSlice<Notification> list(
            long tenantId, NotificationStatus status, int page, int pageSize) {
        long total = notificationMapper.selectCountByQuery(manageFilter(tenantId, status));
        List<NotificationEntity> entities =
                notificationMapper.selectListByQuery(
                        manageFilter(tenantId, status)
                                .orderBy(NOTIFICATION_ENTITY.ID.desc())
                                .limit((page - 1) * pageSize, pageSize));
        return new PageSlice<>(
                entities.stream().map(NotificationRepositoryImpl::toDomain).toList(),
                total, page, pageSize);
    }

    @Override
    public Notification insert(Notification notification) {
        NotificationEntity entity = toEntity(notification);
        notificationMapper.insert(entity);
        // ⚠️ 回填主键（MEMORY.md 2.11）
        return toDomain(entity);
    }

    @Override
    public Optional<Notification> updateWithVersion(Notification notification) {
        if (notification.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带通知标识（id 不能为空）");
        }
        long expectedVersion = notification.version();
        NotificationEntity entity = toEntity(notification);
        entity.setVersion(expectedVersion + 1);

        QueryWrapper wrapper =
                QueryWrapper.create()
                        .where(NOTIFICATION_ENTITY.ID.eq(notification.id()))
                        .and(NOTIFICATION_ENTITY.TENANT_ID.eq(notification.tenantId()))
                        .and(NOTIFICATION_ENTITY.VERSION.eq(expectedVersion));
        int rows = notificationMapper.updateByQuery(entity, false, wrapper);
        return rows == 0 ? Optional.empty() : Optional.of(toDomain(entity));
    }

    /**
     * 收件箱的过滤条件（<strong>含跨用户防线</strong>）。
     *
     * @param tenantId        租户标识
     * @param recipientUserId 收件人账号 id
     * @param unreadOnly      只看未读
     * @return 查询条件
     */
    private static QueryWrapper inboxFilter(
            long tenantId, long recipientUserId, boolean unreadOnly) {
        QueryWrapper wrapper =
                QueryWrapper.create()
                        .where(NOTIFICATION_ENTITY.TENANT_ID.eq(tenantId))
                        .and(NOTIFICATION_ENTITY.RECIPIENT_USER_ID.eq(recipientUserId));
        if (unreadOnly) {
            wrapper.and(NOTIFICATION_ENTITY.READ_AT.isNull());
        }
        return wrapper;
    }

    /**
     * 管理侧的过滤条件（<strong>不带收件人</strong> —— 它按状态筛，不按人）。
     *
     * @param tenantId 租户标识
     * @param status   状态，可为 {@code null}
     * @return 查询条件
     */
    private static QueryWrapper manageFilter(long tenantId, NotificationStatus status) {
        QueryWrapper wrapper =
                QueryWrapper.create().where(NOTIFICATION_ENTITY.TENANT_ID.eq(tenantId));
        if (status != null) {
            wrapper.and(NOTIFICATION_ENTITY.STATUS.eq(status.name()));
        }
        return wrapper;
    }

    /**
     * 实体 → 领域。
     *
     * @param entity 实体
     * @return 聚合
     */
    private static Notification toDomain(NotificationEntity entity) {
        return Notification.restore(
                entity.getId(),
                entity.getTenantId(),
                entity.getRecipientUserId(),
                new TemplateCode(entity.getTemplateCode()),
                entity.getTitle(),
                entity.getBody(),
                NotificationStatus.valueOf(entity.getStatus()),
                entity.getSuppressedCount() == null ? 0 : entity.getSuppressedCount(),
                entity.getReadAt(),
                entity.getCreatedBy(),
                entity.getCreatedAt(),
                entity.getUpdatedBy(),
                entity.getUpdatedAt(),
                entity.getVersion() == null ? 0L : entity.getVersion());
    }

    /**
     * 领域 → 实体。
     *
     * @param notification 聚合
     * @return 实体
     */
    private static NotificationEntity toEntity(Notification notification) {
        NotificationEntity entity = new NotificationEntity();
        entity.setId(notification.id());
        entity.setTenantId(notification.tenantId());
        entity.setRecipientUserId(notification.recipientUserId());
        entity.setTemplateCode(notification.templateCode().value());
        entity.setTitle(notification.title());
        entity.setBody(notification.body());
        entity.setStatus(notification.status().name());
        entity.setSuppressedCount(notification.suppressedCount());
        entity.setReadAt(notification.readAt());
        entity.setVersion(notification.version());
        entity.setCreatedBy(notification.createdBy());
        entity.setCreatedAt(notification.createdAt());
        entity.setUpdatedBy(notification.updatedBy());
        entity.setUpdatedAt(notification.updatedAt());
        return entity;
    }
}

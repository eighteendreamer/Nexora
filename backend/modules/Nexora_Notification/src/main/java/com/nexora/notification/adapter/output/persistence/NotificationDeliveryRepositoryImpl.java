package com.nexora.notification.adapter.output.persistence;

import static com.nexora.notification.adapter.output.persistence.entity.table.NotificationDeliveryEntityTableDef.NOTIFICATION_DELIVERY_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.notification.adapter.output.persistence.entity.NotificationDeliveryEntity;
import com.nexora.notification.adapter.output.persistence.mapper.NotificationDeliveryMapper;
import com.nexora.notification.domain.model.DeliveryOutcome;
import com.nexora.notification.domain.model.DeliveryStatus;
import com.nexora.notification.domain.model.NotificationChannel;
import com.nexora.notification.domain.model.NotificationDelivery;
import com.nexora.notification.domain.repository.NotificationDeliveryRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 投递仓储实现。
 *
 * <h2>⚠️⚠️ {@link #updateIfStatus} 是本模块的<u>并发控制点</u></h2>
 * <p>{@code notification_delivery} <strong>没有 {@code version} 列</strong> ——
 * 它的并发点是「<strong>两个投递任务同时领取同一条</strong>」，
 * 而问题<strong>不是</strong>「谁先写谁赢」，是「<strong>只能有一个人领到</strong>」。
 * 因此把<strong>期望的当前状态</strong>放进 {@code WHERE}：
 * 影响行数为 0 = 有人先领走了 → 调用方<strong>跳过</strong>（不是报错）。
 *
 * <h2>⚠️ 两个扫描方法刻意不带 {@code tenantId}</h2>
 * <p>定时任务是<strong>平台维护</strong>，要跨全部租户扫（{@code 01} D108）。
 * 返回的聚合里带着 {@code tenantId}，后续更新仍按租户收敛。
 *
 * <h2>⚠️ 清理不用 {@code DELETE ... LIMIT}</h2>
 * <p><strong>PostgreSQL 的 {@code DELETE} 不支持 {@code LIMIT}</strong> ——
 * 因此先查出本批 id，再按 id 删（见 {@link #deleteOlderThan}）。
 */
@Repository
public class NotificationDeliveryRepositoryImpl implements NotificationDeliveryRepository {

    private final NotificationDeliveryMapper notificationDeliveryMapper;

    /**
     * 构造。
     *
     * @param notificationDeliveryMapper 投递 Mapper
     */
    public NotificationDeliveryRepositoryImpl(NotificationDeliveryMapper notificationDeliveryMapper) {
        this.notificationDeliveryMapper = notificationDeliveryMapper;
    }

    @Override
    public Optional<NotificationDelivery> findById(long tenantId, long id) {
        NotificationDeliveryEntity entity =
                notificationDeliveryMapper.selectOneByQuery(
                        QueryWrapper.create()
                                .where(NOTIFICATION_DELIVERY_ENTITY.ID.eq(id))
                                .and(NOTIFICATION_DELIVERY_ENTITY.TENANT_ID.eq(tenantId)));
        return Optional.ofNullable(entity).map(NotificationDeliveryRepositoryImpl::toDomain);
    }

    @Override
    public List<NotificationDelivery> listByNotification(long tenantId, long notificationId) {
        List<NotificationDeliveryEntity> entities =
                notificationDeliveryMapper.selectListByQuery(
                        QueryWrapper.create()
                                .where(NOTIFICATION_DELIVERY_ENTITY.TENANT_ID.eq(tenantId))
                                .and(NOTIFICATION_DELIVERY_ENTITY.NOTIFICATION_ID.eq(notificationId))
                                // ⚠️ 稳定顺序：让「投递行的创建顺序」可预测
                                .orderBy(NOTIFICATION_DELIVERY_ENTITY.ID.asc()));
        return entities.stream().map(NotificationDeliveryRepositoryImpl::toDomain).toList();
    }

    @Override
    public List<NotificationDelivery> findClaimable(int limit) {
        List<NotificationDeliveryEntity> entities =
                notificationDeliveryMapper.selectListByQuery(
                        QueryWrapper.create()
                                .where(NOTIFICATION_DELIVERY_ENTITY.STATUS.eq(DeliveryStatus.PENDING.name()))
                                // ⚠️ **列与列比较**（`attempt_count < max_attempts`）——
                                //    QueryWrapper 的「值比较」API 表达不了它，
                                //    而传 QueryColumn 给 `lt(Object)` 会渲染成什么**我没核实**，
                                //    因此用**显式的原生条件**（可读且确定）。
                                //    ⚠️ 这条条件是必需的：`recycle`（超时回收）会留下
                                //    「PENDING 且 attempt == max」的行，而那种行**不能**再被领取
                                //    （领取会撞上「已达上限」的拒绝）。
                                .and("attempt_count < max_attempts")
                                .orderBy(NOTIFICATION_DELIVERY_ENTITY.ID.asc())
                                .limit(limit));
        return entities.stream().map(NotificationDeliveryRepositoryImpl::toDomain).toList();
    }

    @Override
    public List<NotificationDelivery> findStuckSending(Instant before, int limit) {
        List<NotificationDeliveryEntity> entities =
                notificationDeliveryMapper.selectListByQuery(
                        QueryWrapper.create()
                                .where(NOTIFICATION_DELIVERY_ENTITY.STATUS.eq(DeliveryStatus.SENDING.name()))
                                .and(NOTIFICATION_DELIVERY_ENTITY.UPDATED_AT.lt(before))
                                .orderBy(NOTIFICATION_DELIVERY_ENTITY.ID.asc())
                                .limit(limit));
        return entities.stream().map(NotificationDeliveryRepositoryImpl::toDomain).toList();
    }

    @Override
    public NotificationDelivery insert(NotificationDelivery delivery) {
        NotificationDeliveryEntity entity = toEntity(delivery);
        notificationDeliveryMapper.insert(entity);
        // ⚠️ 回填主键（MEMORY.md 2.11）
        return toDomain(entity);
    }

    @Override
    public boolean updateIfStatus(NotificationDelivery delivery, DeliveryStatus expectedStatus) {
        if (delivery.id() == null) {
            throw new IllegalArgumentException("条件更新必须携带投递标识（id 不能为空）");
        }
        NotificationDeliveryEntity entity = toEntity(delivery);
        QueryWrapper wrapper =
                QueryWrapper.create()
                        .where(NOTIFICATION_DELIVERY_ENTITY.ID.eq(delivery.id()))
                        .and(NOTIFICATION_DELIVERY_ENTITY.TENANT_ID.eq(delivery.tenantId()))
                        // ⚠️⚠️ 并发控制：期望的**当前**状态
                        .and(NOTIFICATION_DELIVERY_ENTITY.STATUS.eq(expectedStatus.name()));
        // ⚠️ ignoreNulls = false：本表有多个可空列（provider_code / outcome_* / delivered_at），
        //    而「从 SENDING 回 PENDING」时 outcome 要保留、delivered_at 必须写 null
        int rows = notificationDeliveryMapper.updateByQuery(entity, false, wrapper);
        return rows > 0;
    }

    @Override
    public int deleteOlderThan(Instant before, int limit) {
        // ⚠️ **PostgreSQL 的 DELETE 不支持 LIMIT** —— 先查本批 id，再按 id 删。
        //    直接给 deleteByQuery 加 limit 会生成**语法错误的 SQL**。
        List<NotificationDeliveryEntity> candidates =
                notificationDeliveryMapper.selectListByQuery(
                        QueryWrapper.create()
                                .select(NOTIFICATION_DELIVERY_ENTITY.ID)
                                // ⚠️ 用 UPDATED_AT 而不是 CREATED_AT —— 重试会刷新它，
                                //    而**一条一直在重试的行不该因为「创建得早」被删掉**
                                //    （03-database-design §4.3 论证了这条）。
                                .where(NOTIFICATION_DELIVERY_ENTITY.UPDATED_AT.lt(before))
                                .orderBy(NOTIFICATION_DELIVERY_ENTITY.ID.asc())
                                .limit(limit));
        if (candidates.isEmpty()) {
            return 0;
        }
        List<Long> ids = candidates.stream().map(NotificationDeliveryEntity::getId).toList();
        return notificationDeliveryMapper.deleteBatchByIds(ids);
    }

    /**
     * 实体 → 领域。
     *
     * @param entity 实体
     * @return 聚合
     */
    private static NotificationDelivery toDomain(NotificationDeliveryEntity entity) {
        DeliveryOutcome outcome =
                entity.getOutcomeCode() == null && entity.getOutcomeMessage() == null
                        ? DeliveryOutcome.none()
                        : DeliveryOutcome.of(entity.getOutcomeCode(), entity.getOutcomeMessage());
        return NotificationDelivery.restore(
                entity.getId(),
                entity.getTenantId(),
                entity.getNotificationId(),
                NotificationChannel.parse(entity.getChannel()),
                entity.getProviderCode(),
                DeliveryStatus.valueOf(entity.getStatus()),
                entity.getAttemptCount() == null ? 0 : entity.getAttemptCount(),
                entity.getMaxAttempts() == null
                        ? NotificationDelivery.DEFAULT_MAX_ATTEMPTS
                        : entity.getMaxAttempts(),
                outcome,
                entity.getSuppressedReason(),
                entity.getDeliveredAt(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }

    /**
     * 领域 → 实体。
     *
     * @param delivery 聚合
     * @return 实体
     */
    private static NotificationDeliveryEntity toEntity(NotificationDelivery delivery) {
        NotificationDeliveryEntity entity = new NotificationDeliveryEntity();
        entity.setId(delivery.id());
        entity.setTenantId(delivery.tenantId());
        entity.setNotificationId(delivery.notificationId());
        entity.setChannel(delivery.channel().name());
        entity.setProviderCode(delivery.providerCode());
        entity.setStatus(delivery.status().name());
        entity.setAttemptCount(delivery.attemptCount());
        entity.setMaxAttempts(delivery.maxAttempts());
        entity.setOutcomeCode(delivery.outcome().code());
        entity.setOutcomeMessage(delivery.outcome().message());
        // ⚠️ 与 outcome_* 分开：`suppressed_reason` 是**本模块**的原因（O-50），
        //    不是供应商返回了什么。库层有布尔等值约束钉住它与 status 同进同退。
        entity.setSuppressedReason(delivery.suppressedReason());
        entity.setDeliveredAt(delivery.deliveredAt());
        entity.setCreatedAt(delivery.createdAt());
        entity.setUpdatedAt(delivery.updatedAt());
        return entity;
    }
}

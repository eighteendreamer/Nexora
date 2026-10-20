package com.nexora.billing.adapter.output.persistence;

import static com.nexora.billing.adapter.output.persistence.entity.table.BillingSubscriptionEntityTableDef.BILLING_SUBSCRIPTION_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.billing.adapter.output.persistence.entity.BillingSubscriptionEntity;
import com.nexora.billing.adapter.output.persistence.mapper.BillingSubscriptionMapper;
import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.billing.domain.model.Subscription;
import com.nexora.billing.domain.model.SubscriptionStatus;
import com.nexora.billing.domain.repository.SubscriptionStore;
import com.nexora.core.common.exception.NexoraException;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

/**
 * 订阅仓储实现。
 *
 * <h2>⚠️ 唯一索引的 409 只有一处翻译</h2>
 * <p>{@code uk_billing_subscription_active} 命中 → 409 {@code SUBSCRIPTION_EXISTS}。
 * 应用层**不做**「先查再插」：那是两个事务之间的竞态（{@code MEMORY.md} 4.15）。
 */
@Repository
public class SubscriptionStoreImpl implements SubscriptionStore {

    private final BillingSubscriptionMapper mapper;

    /**
     * 构造。
     *
     * @param mapper 订阅 Mapper
     */
    public SubscriptionStoreImpl(BillingSubscriptionMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public Subscription insert(Subscription subscription) {
        BillingSubscriptionEntity entity = toEntity(subscription);
        try {
            mapper.insert(entity);
        } catch (DuplicateKeyException error) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_SUBSCRIPTION_EXISTS,
                    "该租户已有活跃订阅（一个租户至多一个）");
        }
        return toDomain(entity);
    }

    @Override
    public Optional<Subscription> findById(long tenantId, long id) {
        QueryWrapper query = QueryWrapper.create()
                .from(BILLING_SUBSCRIPTION_ENTITY)
                .where(BILLING_SUBSCRIPTION_ENTITY.ID.eq(id))
                .and(BILLING_SUBSCRIPTION_ENTITY.TENANT_ID.eq(tenantId));
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public Optional<Subscription> findActiveByTenant(long tenantId) {
        QueryWrapper query = QueryWrapper.create()
                .from(BILLING_SUBSCRIPTION_ENTITY)
                .where(BILLING_SUBSCRIPTION_ENTITY.TENANT_ID.eq(tenantId))
                .and(BILLING_SUBSCRIPTION_ENTITY.STATUS.in(
                        SubscriptionStatus.TRIALING.name(),
                        SubscriptionStatus.ACTIVE.name(),
                        SubscriptionStatus.PAST_DUE.name()));
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public List<Subscription> findHistory(long tenantId, int offset, int limit) {
        QueryWrapper query = QueryWrapper.create()
                .from(BILLING_SUBSCRIPTION_ENTITY)
                .where(BILLING_SUBSCRIPTION_ENTITY.TENANT_ID.eq(tenantId))
                .orderBy(BILLING_SUBSCRIPTION_ENTITY.CREATED_AT.desc())
                .orderBy(BILLING_SUBSCRIPTION_ENTITY.ID.desc())
                .limit(Math.max(0, offset), Math.max(1, limit));
        return mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
    }

    @Override
    public long countHistory(long tenantId) {
        QueryWrapper query = QueryWrapper.create()
                .from(BILLING_SUBSCRIPTION_ENTITY)
                .where(BILLING_SUBSCRIPTION_ENTITY.TENANT_ID.eq(tenantId));
        return mapper.selectCountByQuery(query);
    }

    @Override
    public Optional<Subscription> updateWithVersion(Subscription subscription) {
        if (subscription.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带订阅标识（id 不能为空）");
        }
        long expected = subscription.version();
        BillingSubscriptionEntity entity = toEntity(subscription);
        entity.setVersion(expected + 1);
        QueryWrapper wrapper = QueryWrapper.create()
                .where(BILLING_SUBSCRIPTION_ENTITY.ID.eq(subscription.id()))
                .and(BILLING_SUBSCRIPTION_ENTITY.TENANT_ID.eq(subscription.tenantId()))
                .and(BILLING_SUBSCRIPTION_ENTITY.VERSION.eq(expected));
        int rows;
        try {
            rows = mapper.updateByQuery(entity, false, wrapper);
        } catch (DuplicateKeyException error) {
            // ⚠️ 把终态订阅改回活跃会撞部分唯一索引 —— 这里如实翻译成 409
            throw new NexoraException(
                    BillingErrorCode.BILLING_SUBSCRIPTION_EXISTS,
                    "该租户已有活跃订阅（不能同时有两个）");
        }
        if (rows == 0) {
            return Optional.empty();
        }
        return Optional.of(toDomain(entity));
    }

    private BillingSubscriptionEntity toEntity(Subscription subscription) {
        BillingSubscriptionEntity entity = new BillingSubscriptionEntity();
        entity.setId(subscription.id());
        entity.setTenantId(subscription.tenantId());
        entity.setPlanId(subscription.planId());
        entity.setStatus(subscription.status().name());
        entity.setStartedAt(subscription.startedAt());
        entity.setCurrentPeriodStart(subscription.currentPeriodStart());
        entity.setCurrentPeriodEnd(subscription.currentPeriodEnd());
        entity.setTrialEndsAt(subscription.trialEndsAt());
        entity.setCancelledAt(subscription.cancelledAt());
        entity.setExpiredAt(subscription.expiredAt());
        entity.setVersion(subscription.version());
        entity.setCreatedAt(subscription.createdAt());
        entity.setUpdatedAt(subscription.updatedAt());
        return entity;
    }

    private Subscription toDomain(BillingSubscriptionEntity entity) {
        return Subscription.restore(
                entity.getId(),
                entity.getTenantId(),
                entity.getPlanId(),
                SubscriptionStatus.valueOf(entity.getStatus()),
                entity.getStartedAt(),
                entity.getCurrentPeriodStart(),
                entity.getCurrentPeriodEnd(),
                entity.getTrialEndsAt(),
                entity.getCancelledAt(),
                entity.getExpiredAt(),
                entity.getVersion() == null ? 0L : entity.getVersion(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }
}

package com.nexora.billing.adapter.output.persistence;

import static com.nexora.billing.adapter.output.persistence.entity.table.BillingCouponEntityTableDef.BILLING_COUPON_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.billing.adapter.output.persistence.entity.BillingCouponEntity;
import com.nexora.billing.adapter.output.persistence.entity.BillingCouponRedemptionEntity;
import com.nexora.billing.adapter.output.persistence.mapper.BillingCouponMapper;
import com.nexora.billing.adapter.output.persistence.mapper.BillingCouponRedemptionMapper;
import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.billing.domain.model.Coupon;
import com.nexora.billing.domain.model.DiscountType;
import com.nexora.billing.domain.repository.CouponStore;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

/** 优惠券仓储实现。 */
@Repository
public class CouponStoreImpl implements CouponStore {

    /** 平台租户标识（券是平台资产）。 */
    private static final long PLATFORM_TENANT = 0L;

    private final BillingCouponMapper mapper;

    private final BillingCouponRedemptionMapper redemptionMapper;

    /**
     * 构造。
     *
     * @param mapper           券 Mapper
     * @param redemptionMapper 核销 Mapper
     */
    public CouponStoreImpl(
            BillingCouponMapper mapper, BillingCouponRedemptionMapper redemptionMapper) {
        this.mapper = mapper;
        this.redemptionMapper = redemptionMapper;
    }

    @Override
    public Optional<Coupon> findByCode(String code) {
        QueryWrapper query = QueryWrapper.create()
                .from(BILLING_COUPON_ENTITY)
                .where(BILLING_COUPON_ENTITY.CODE.eq(code));
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public List<Coupon> findAll() {
        QueryWrapper query = QueryWrapper.create()
                .from(BILLING_COUPON_ENTITY)
                .orderBy(BILLING_COUPON_ENTITY.CODE.asc());
        return mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
    }

    @Override
    public Coupon insert(Coupon coupon) {
        BillingCouponEntity entity = toEntity(coupon);
        try {
            mapper.insert(entity);
        } catch (DuplicateKeyException error) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_COUPON_NOT_FOUND, "已存在同 code 的优惠券");
        }
        return toDomain(entity);
    }

    @Override
    public Optional<Coupon> updateWithVersion(Coupon coupon) {
        if (coupon.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带券标识（id 不能为空）");
        }
        long expected = coupon.version();
        BillingCouponEntity entity = toEntity(coupon);
        entity.setVersion(expected + 1);
        QueryWrapper wrapper = QueryWrapper.create()
                .where(BILLING_COUPON_ENTITY.ID.eq(coupon.id()))
                .and(BILLING_COUPON_ENTITY.VERSION.eq(expected));
        if (mapper.updateByQuery(entity, false, wrapper) == 0) {
            return Optional.empty();
        }
        return Optional.of(toDomain(entity));
    }

    @Override
    public void insertRedemption(
            long tenantId, long couponId, long invoiceId, long amountMinor, Instant now) {
        BillingCouponRedemptionEntity entity = new BillingCouponRedemptionEntity();
        entity.setTenantId(tenantId);
        entity.setCouponId(couponId);
        entity.setInvoiceId(invoiceId);
        entity.setAmountMinor(amountMinor);
        entity.setCreatedAt(now);
        try {
            redemptionMapper.insert(entity);
        } catch (DuplicateKeyException error) {
            // ⚠️ uk_billing_redemption：同一张券在同一张账单上只能用一次
            throw new NexoraException(
                    BillingErrorCode.BILLING_COUPON_ALREADY_REDEEMED,
                    "该券已在这张账单上使用过");
        }
    }

    private BillingCouponEntity toEntity(Coupon coupon) {
        BillingCouponEntity entity = new BillingCouponEntity();
        entity.setId(coupon.id());
        entity.setTenantId(PLATFORM_TENANT);
        entity.setCode(coupon.code());
        entity.setDiscountType(coupon.discountType().name());
        entity.setDiscountValue(coupon.discountValue());
        entity.setMaxDiscountMinor(coupon.maxDiscountMinor());
        entity.setValidFrom(coupon.validFrom());
        entity.setValidTo(coupon.validTo());
        entity.setMaxRedemptions(coupon.maxRedemptions());
        entity.setRedeemedCount(coupon.redeemedCount());
        entity.setEnabled(coupon.enabled());
        entity.setVersion(coupon.version());
        entity.setCreatedAt(coupon.createdAt());
        entity.setUpdatedAt(coupon.updatedAt());
        return entity;
    }

    private Coupon toDomain(BillingCouponEntity entity) {
        return Coupon.restore(
                entity.getId(),
                entity.getCode(),
                DiscountType.valueOf(entity.getDiscountType()),
                entity.getDiscountValue(),
                entity.getMaxDiscountMinor(),
                entity.getValidFrom(),
                entity.getValidTo(),
                entity.getMaxRedemptions(),
                entity.getRedeemedCount() == null ? 0 : entity.getRedeemedCount(),
                Boolean.TRUE.equals(entity.getEnabled()),
                entity.getVersion() == null ? 0L : entity.getVersion(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }
}

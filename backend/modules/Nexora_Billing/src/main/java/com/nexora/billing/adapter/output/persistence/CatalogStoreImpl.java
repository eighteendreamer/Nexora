package com.nexora.billing.adapter.output.persistence;

import static com.nexora.billing.adapter.output.persistence.entity.table.BillingPlanEntityTableDef.BILLING_PLAN_ENTITY;
import static com.nexora.billing.adapter.output.persistence.entity.table.BillingProductEntityTableDef.BILLING_PRODUCT_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.billing.adapter.output.persistence.entity.BillingPlanEntity;
import com.nexora.billing.adapter.output.persistence.entity.BillingProductEntity;
import com.nexora.billing.adapter.output.persistence.mapper.BillingPlanMapper;
import com.nexora.billing.adapter.output.persistence.mapper.BillingProductMapper;
import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.billing.domain.model.BillingPeriod;
import com.nexora.billing.domain.model.Plan;
import com.nexora.billing.domain.model.Product;
import com.nexora.billing.domain.repository.CatalogStore;
import com.nexora.core.common.exception.NexoraException;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

/**
 * 商品与套餐仓储实现。
 *
 * <p>⚠️ 商品 / 套餐是**平台资产**（{@code tenant_id = 0}）—— 这里显式写 0，
 * 而不是依赖列默认值：默认值只在「列被省略」时生效，而 MyBatis 的 insert 可能带上 null。
 */
@Repository
public class CatalogStoreImpl implements CatalogStore {

    /** 平台租户标识。 */
    private static final long PLATFORM_TENANT = 0L;

    private final BillingProductMapper productMapper;

    private final BillingPlanMapper planMapper;

    /**
     * 构造。
     *
     * @param productMapper 商品 Mapper
     * @param planMapper    套餐 Mapper
     */
    public CatalogStoreImpl(BillingProductMapper productMapper, BillingPlanMapper planMapper) {
        this.productMapper = productMapper;
        this.planMapper = planMapper;
    }

    @Override
    public Product insertProduct(Product product) {
        BillingProductEntity entity = new BillingProductEntity();
        entity.setTenantId(PLATFORM_TENANT);
        entity.setCode(product.code());
        entity.setName(product.name());
        entity.setDescription(product.description());
        entity.setEnabled(product.enabled());
        entity.setVersion(product.version());
        entity.setCreatedAt(product.createdAt());
        entity.setUpdatedAt(product.updatedAt());
        try {
            productMapper.insert(entity);
        } catch (DuplicateKeyException error) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_PRODUCT_NAME_DUPLICATE,
                    "已存在同 code 的商品：" + product.code());
        }
        return toProduct(entity);
    }

    @Override
    public Optional<Product> findProduct(long id) {
        QueryWrapper query = QueryWrapper.create()
                .from(BILLING_PRODUCT_ENTITY)
                .where(BILLING_PRODUCT_ENTITY.ID.eq(id));
        return Optional.ofNullable(productMapper.selectOneByQuery(query)).map(this::toProduct);
    }

    @Override
    public List<Product> findProducts() {
        QueryWrapper query = QueryWrapper.create()
                .from(BILLING_PRODUCT_ENTITY)
                .orderBy(BILLING_PRODUCT_ENTITY.CODE.asc());
        return productMapper.selectListByQuery(query).stream().map(this::toProduct).toList();
    }

    @Override
    public Optional<Product> updateProductWithVersion(Product product) {
        if (product.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带商品标识（id 不能为空）");
        }
        long expected = product.version();
        BillingProductEntity entity = new BillingProductEntity();
        entity.setId(product.id());
        entity.setTenantId(PLATFORM_TENANT);
        entity.setCode(product.code());
        entity.setName(product.name());
        entity.setDescription(product.description());
        entity.setEnabled(product.enabled());
        entity.setVersion(expected + 1);
        entity.setCreatedAt(product.createdAt());
        entity.setUpdatedAt(product.updatedAt());
        QueryWrapper wrapper = QueryWrapper.create()
                .where(BILLING_PRODUCT_ENTITY.ID.eq(product.id()))
                .and(BILLING_PRODUCT_ENTITY.VERSION.eq(expected));
        if (productMapper.updateByQuery(entity, false, wrapper) == 0) {
            return Optional.empty();
        }
        return Optional.of(toProduct(entity));
    }

    @Override
    public Plan insertPlan(Plan plan) {
        BillingPlanEntity entity = toPlanEntity(plan);
        try {
            planMapper.insert(entity);
        } catch (DuplicateKeyException error) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_PRODUCT_NAME_DUPLICATE,
                    "已存在同 code 的套餐：" + plan.code());
        }
        return toPlan(entity);
    }

    @Override
    public Optional<Plan> findPlan(long id) {
        QueryWrapper query = QueryWrapper.create()
                .from(BILLING_PLAN_ENTITY)
                .where(BILLING_PLAN_ENTITY.ID.eq(id));
        return Optional.ofNullable(planMapper.selectOneByQuery(query)).map(this::toPlan);
    }

    @Override
    public List<Plan> findPlans(Long productId) {
        QueryWrapper query = QueryWrapper.create().from(BILLING_PLAN_ENTITY);
        if (productId != null) {
            query.and(BILLING_PLAN_ENTITY.PRODUCT_ID.eq(productId));
        }
        query.orderBy(BILLING_PLAN_ENTITY.CODE.asc());
        return planMapper.selectListByQuery(query).stream().map(this::toPlan).toList();
    }

    @Override
    public Optional<Plan> updatePlanWithVersion(Plan plan) {
        if (plan.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带套餐标识（id 不能为空）");
        }
        long expected = plan.version();
        BillingPlanEntity entity = toPlanEntity(plan);
        entity.setVersion(expected + 1);
        QueryWrapper wrapper = QueryWrapper.create()
                .where(BILLING_PLAN_ENTITY.ID.eq(plan.id()))
                .and(BILLING_PLAN_ENTITY.VERSION.eq(expected));
        if (planMapper.updateByQuery(entity, false, wrapper) == 0) {
            return Optional.empty();
        }
        return Optional.of(toPlan(entity));
    }

    private BillingPlanEntity toPlanEntity(Plan plan) {
        BillingPlanEntity entity = new BillingPlanEntity();
        entity.setId(plan.id());
        entity.setTenantId(PLATFORM_TENANT);
        entity.setProductId(plan.productId());
        entity.setCode(plan.code());
        entity.setName(plan.name());
        entity.setDescription(plan.description());
        entity.setPriceMinor(plan.price().amountMinor());
        entity.setCurrency(plan.price().currency());
        entity.setBillingPeriod(plan.period().name());
        entity.setTrialDays(plan.trialDays());
        entity.setEnabled(plan.enabled());
        entity.setVersion(plan.version());
        entity.setCreatedAt(plan.createdAt());
        entity.setUpdatedAt(plan.updatedAt());
        return entity;
    }

    private Product toProduct(BillingProductEntity entity) {
        return Product.restore(
                entity.getId(),
                entity.getCode(),
                entity.getName(),
                entity.getDescription(),
                Boolean.TRUE.equals(entity.getEnabled()),
                entity.getVersion() == null ? 0L : entity.getVersion(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }

    private Plan toPlan(BillingPlanEntity entity) {
        return Plan.restore(
                entity.getId(),
                entity.getProductId(),
                entity.getCode(),
                entity.getName(),
                entity.getDescription(),
                entity.getPriceMinor(),
                entity.getCurrency(),
                BillingPeriod.parse(entity.getBillingPeriod()),
                entity.getTrialDays() == null ? 0 : entity.getTrialDays(),
                Boolean.TRUE.equals(entity.getEnabled()),
                entity.getVersion() == null ? 0L : entity.getVersion(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }
}

package com.nexora.billing.domain.repository;

import com.nexora.billing.domain.model.Plan;
import com.nexora.billing.domain.model.Product;
import java.util.List;
import java.util.Optional;

/**
 * 商品与套餐仓储（{@code platform.billing_product} / {@code billing_plan}）。
 *
 * <p>⚠️ 两者放同一个接口：它们**总是一起用**（建套餐要先有商品、列表页一起展示），
 * 拆成两个接口会让调用方在两个仓储之间来回倒（`MEMORY.md` 1.8①：
 * 同一形状不要造第二个家）。
 */
public interface CatalogStore {

    /**
     * 插入商品。
     *
     * @param product 聚合
     * @return 带标识的聚合
     * @throws com.nexora.core.common.exception.NexoraException code 重复（409）
     */
    Product insertProduct(Product product);

    /**
     * 按标识查商品。
     *
     * @param id 标识
     * @return 聚合
     */
    Optional<Product> findProduct(long id);

    /**
     * 商品列表（平台级，不分页）。
     *
     * @return 列表（按 code 排序）
     */
    List<Product> findProducts();

    /**
     * 乐观锁更新商品。
     *
     * @param product 聚合
     * @return 更新后的聚合；版本不匹配 → 空
     */
    Optional<Product> updateProductWithVersion(Product product);

    /**
     * 插入套餐。
     *
     * @param plan 聚合
     * @return 带标识的聚合
     * @throws com.nexora.core.common.exception.NexoraException code 重复（409）
     */
    Plan insertPlan(Plan plan);

    /**
     * 按标识查套餐。
     *
     * @param id 标识
     * @return 聚合
     */
    Optional<Plan> findPlan(long id);

    /**
     * 套餐列表。
     *
     * @param productId 商品（可空 = 全部）
     * @return 列表
     */
    List<Plan> findPlans(Long productId);

    /**
     * 乐观锁更新套餐（⚠️ 只改名 / 描述 / 启停 —— 价格不可改是**领域**保证）。
     *
     * @param plan 聚合
     * @return 更新后的聚合；版本不匹配 → 空
     */
    Optional<Plan> updatePlanWithVersion(Plan plan);
}

package com.nexora.tenant.domain.repository;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.tenant.domain.model.Tenant;
import com.nexora.tenant.domain.model.TenantCode;
import com.nexora.tenant.domain.model.TenantStatus;
import java.util.Optional;

/**
 * 租户仓储。
 *
 * <p>接口定义在领域层、实现放在 {@code adapter/output/persistence}——
 * 依赖倒置，保证领域层不依赖 MyBatis-Flex。
 *
 * <p>保存操作需保证乐观锁语义：并发修改同一租户时，后者应失败而不是覆盖。
 */
public interface TenantRepository {

    /**
     * 保存租户（新增或更新）。
     *
     * @param tenant 租户聚合
     * @return 保存后的租户，已回填主键
     */
    Tenant save(Tenant tenant);

    /**
     * 按主键查询。
     *
     * @param id 租户主键
     * @return 租户，不存在时为空
     */
    Optional<Tenant> findById(long id);

    /**
     * 按编码查询。
     *
     * @param code 租户编码
     * @return 租户，不存在时为空
     */
    Optional<Tenant> findByCode(TenantCode code);

    /**
     * 判断编码是否已被占用。
     *
     * @param code 租户编码
     * @return 已存在返回 true
     */
    boolean existsByCode(TenantCode code);

    /**
     * 分页查询租户。此查询面向平台管理员，跨租户。
     *
     * @param status     状态筛选，为 null 表示不筛选
     * @param keyword    关键字，匹配编码或名称，为 null 表示不筛选
     * @param pageNumber 页码，从 1 开始
     * @param pageSize   每页条数
     * @return 分页结果
     */
    PageSlice<Tenant> page(TenantStatus status, String keyword, int pageNumber, int pageSize);
}

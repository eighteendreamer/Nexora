package com.nexora.organization.domain.repository;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.organization.domain.model.Organization;
import com.nexora.organization.domain.model.OrganizationCode;
import com.nexora.organization.domain.model.OrganizationStatus;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 企业仓储。
 *
 * <p>接口定义在领域层、实现放在 {@code adapter/output/persistence}——依赖倒置，
 * 保证领域层不依赖 MyBatis-Flex。
 *
 * <p>{@code organization} 表自身不带 {@code organization_id}（它就是企业定义），
 * 因此本仓储只需一层隔离（{@code tenantId}），这是本模块双层隔离的唯一例外
 * （{@code 03-database-design.md} §2.1）。
 *
 * <p>保存操作需保证乐观锁语义：并发修改同一企业时，后者应失败而不是覆盖。
 */
public interface OrganizationRepository {

    /**
     * 保存企业（新增或更新）。
     *
     * @param organization 企业聚合
     * @return 保存后的企业，已回填主键
     */
    Organization save(Organization organization);

    /**
     * 按租户与主键查询。
     *
     * <p>必须同时携带 {@code tenantId}：企业主键虽然全局唯一，但只按主键查询
     * 会绕过租户隔离，一旦调用方传入外部租户的标识就会静默串数据。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @return 企业，不存在或不属于该租户时为空
     */
    Optional<Organization> findById(long tenantId, long organizationId);

    /**
     * 按租户与主键集合批量查询企业（消除跨模块列表页 N+1）。
     *
     * @param tenantId        租户标识
     * @param organizationIds 企业标识集合，为空时返回空列表
     * @return 企业列表（仅含属于该租户的记录）
     */
    List<Organization> findByIds(long tenantId, Collection<Long> organizationIds);

    /**
     * 按租户与编码查询。
     *
     * @param tenantId 租户标识
     * @param code     企业编码
     * @return 企业，不存在时为空
     */
    Optional<Organization> findByCode(long tenantId, OrganizationCode code);

    /**
     * 判断编码在租户内是否已被占用。
     *
     * @param tenantId 租户标识
     * @param code     企业编码
     * @return 已存在返回 {@code true}
     */
    boolean existsByCode(long tenantId, OrganizationCode code);

    /**
     * 分页查询租户下的企业。
     *
     * @param tenantId   租户标识
     * @param status     状态筛选，为 {@code null} 表示不筛选
     * @param keyword    关键字，匹配编码或名称，为 {@code null} 表示不筛选
     * @param pageNumber 页码，从 1 开始
     * @param pageSize   每页条数
     * @return 分页结果
     */
    PageSlice<Organization> page(
            long tenantId,
            OrganizationStatus status,
            String keyword,
            int pageNumber,
            int pageSize);
}

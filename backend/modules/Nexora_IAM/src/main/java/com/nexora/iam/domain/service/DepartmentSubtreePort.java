package com.nexora.iam.domain.service;

import java.util.List;

/**
 * 部门子树查询端口。
 *
 * <p>DEPARTMENT_AND_SUB 数据范围需要把「部门及其子树」展开成部门标识集合，
 * 而部门树是 M02 Organization 的权威数据。本端口把这次跨模块查询抽象成
 * 领域层的一个接口，由 {@code infrastructure} 适配到
 * {@code com.nexora.organization.api.OrganizationQueryFacade}：
 * <ul>
 *   <li>领域层不直接依赖其它模块的契约包，模块边界更清晰；</li>
 *   <li>领域测试可用桩实现，不启动整个应用上下文。</li>
 * </ul>
 *
 * <p>M02 的物化路径（{@code path} 前缀匹配）是本能力的基础，因此
 * {@code DepartmentMovedEvent} / {@code DepartmentDisabledEvent} 到达时
 * 本模块需失效相关缓存（{@code 06-event-contract.md} §3）。
 */
public interface DepartmentSubtreePort {

    /**
     * 查询部门子树内的全部部门标识（含子树根自身）。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param departmentId   子树根部门标识
     * @return 部门标识列表，部门不存在时为空列表
     */
    List<Long> listSubtreeDepartmentIds(long tenantId, long organizationId, long departmentId);
}

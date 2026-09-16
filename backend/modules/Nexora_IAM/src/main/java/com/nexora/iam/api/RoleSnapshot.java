package com.nexora.iam.api;

/**
 * 角色只读快照。
 *
 * <p>只含标识与必要标量。权限点集合刻意<strong>不</strong>内联：角色可能挂很多权限点，
 * 内联会让快照随权限规模膨胀；需要权限集合时用
 * {@link IamQueryFacade#effectivePermissions(long, long, long)} 取用户视角的并集。
 *
 * @param id       角色标识
 * @param tenantId 所属租户标识，平台内置角色为 0
 * @param code     角色编码
 * @param name     角色名称
 * @param scope    作用域：PLATFORM / TENANT / ORGANIZATION
 * @param builtIn  是否内置角色
 */
public record RoleSnapshot(
        long id, long tenantId, String code, String name, String scope, boolean builtIn) {
}

package com.nexora.iam.api;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 身份与访问管理查询门面，供其它模块依赖。
 *
 * <p>这是 Nexora_IAM 对外暴露的查询能力边界。其它模块<strong>只能</strong>
 * 依赖本包（{@code com.nexora.iam.api}）与
 * {@code com.nexora.iam.domain.event}，不得引用 domain / application / adapter
 * 下的任何类型——该约束由架构测试强制。
 *
 * <p>本门面只提供读取能力。账号、角色、授权的写操作不对外开放，
 * 必须经 HTTP 接口并受权限管控。
 *
 * <p><strong>权限判定不在这里</strong>：业务模块需要「能不能做」的判断时，
 * 应依赖 {@code com.nexora.core.security.PermissionChecker} 端口，
 * 由本模块的 {@code PermissionCheckerImpl} 提供唯一实现
 * （{@code 01-module-design.md} §3.3）。
 */
public interface IamQueryFacade {

    /**
     * 按标识查询用户快照。
     *
     * @param tenantId 租户标识
     * @param userId   用户标识
     * @return 用户快照，不存在时为空
     */
    Optional<UserSnapshot> findUser(long tenantId, long userId);

    /**
     * 按登录名查询用户快照。
     *
     * @param tenantId 租户标识
     * @param username 登录名
     * @return 用户快照，不存在时为空
     */
    Optional<UserSnapshot> findUserByUsername(long tenantId, String username);

    /**
     * 查询用户在某企业上下文下的生效角色。
     *
     * @param tenantId       租户标识
     * @param userId         用户标识
     * @param organizationId 企业标识，0 表示无企业上下文
     * @return 角色快照列表
     */
    List<RoleSnapshot> listRoles(long tenantId, long userId, long organizationId);

    /**
     * 查询用户在某企业上下文下的有效权限点集合。
     *
     * @param tenantId       租户标识
     * @param userId         用户标识
     * @param organizationId 企业标识，0 表示无企业上下文
     * @return 权限点编码集合
     */
    Set<String> effectivePermissions(long tenantId, long userId, long organizationId);

    /**
     * 解析用户在某企业上下文下的数据范围。
     *
     * @param tenantId       租户标识
     * @param userId         用户标识
     * @param organizationId 企业标识，0 表示无企业上下文
     * @return 数据范围快照，用户不存在时为空
     */
    Optional<DataScopeSnapshot> resolveDataScope(long tenantId, long userId, long organizationId);

    /**
     * 查询用户可见的菜单树。
     *
     * @param tenantId 租户标识
     * @param userId   用户标识
     * @return 可见菜单树（根节点列表）
     */
    List<MenuSnapshot> visibleMenus(long tenantId, long userId);
}

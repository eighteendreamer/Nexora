package com.nexora.core.security;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;

/**
 * 权限校验端口。
 *
 * <p>实施文档 §13 定义了完整权限模型（Tenant -&gt; Organization -&gt; Role -&gt; Permission
 * -&gt; Resource -&gt; Action -&gt; Data Scope）。本接口是 Nexora_Core 暴露的<strong>校验端口</strong>，
 * 由 Nexora_IAM（M03）模块实现，核心模块不感知角色与权限的存储细节。
 *
 * <p>权限命名遵循实施文档 §13，例如 {@code project:view}、{@code server:terminal}、
 * {@code deployment:rollback}、{@code database:query}。
 */
public interface PermissionChecker {

    /**
     * 判断当前登录主体是否具备指定权限。
     *
     * @param permission 权限标识，如 {@code project:create}
     * @return 是否具备
     */
    boolean hasPermission(String permission);

    /**
     * 断言当前登录主体具备指定权限，否则抛出 {@code FORBIDDEN}。
     *
     * <p>实现类可覆盖以补充审计埋点（实施文档 §15 要求「权限拒绝」进入审计）。
     *
     * @param permission 权限标识
     * @throws NexoraException 缺少权限
     */
    default void require(String permission) {
        if (!hasPermission(permission)) {
            throw new NexoraException(ErrorCode.FORBIDDEN, "缺少权限 " + permission);
        }
    }
}

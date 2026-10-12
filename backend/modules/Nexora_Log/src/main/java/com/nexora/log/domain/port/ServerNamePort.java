package com.nexora.log.domain.port;

import java.util.Collection;
import java.util.Map;

/**
 * 服务器名查询端口（源列表补 {@code serverName} —— {@code 07} §九 的第 2 条回写）。
 *
 * <p>⚠️ 本模块<strong>不拥有服务器</strong>（M10 拥有）；这里只是把名字批量取回来给界面用 ——
 * <strong>一次查询，不是 N+1</strong>。
 */
public interface ServerNamePort {

    /**
     * 批量查服务器名。
     *
     * @param tenantId  租户标识
     * @param serverIds 服务器标识集合
     * @return 服务器 id → 名称（**查不到的 id 不在 map 里** —— 含已被软删除的）
     */
    Map<Long, String> findNames(long tenantId, Collection<Long> serverIds);
}

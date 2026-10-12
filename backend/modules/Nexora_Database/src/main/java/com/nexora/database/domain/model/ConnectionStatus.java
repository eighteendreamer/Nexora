package com.nexora.database.domain.model;

/**
 * 连接状态（{@code 02} §3.4 状态机：{@code ENABLED ⇄ DISABLED}）。
 *
 * <p>「停用」与「软删」是两个概念：停用可逆（列表仍在，只是不能执行）；
 * 软删 = 从一切视图消失（{@code deleted_at}，{@code 02} §3.5）。
 *
 * <p>⚠️ 对停用连接**执行查询** → 409 {@code DATABASE_CONNECTION_DISABLED}；
 * 但**测试连接仍允许**（诊断动作——{@code 02} §3.4 的刻意例外）。
 */
public enum ConnectionStatus {

    /** 启用（默认）。 */
    ENABLED,

    /** 停用（可恢复；执行被拒，测试仍可）。 */
    DISABLED
}

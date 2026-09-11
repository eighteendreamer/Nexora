package com.nexora.tenant.api;

import java.time.Instant;

/**
 * 租户只读快照。
 *
 * <p>模块对外暴露的<strong>唯一</strong>租户数据形态。刻意不是领域实体：
 * 实施文档 §4.2 要求模块间只通过 Public API 通信，直接暴露实体会让调用方
 * 依赖本模块的内部模型，任何内部重构都会波及外部。
 *
 * @param id        租户标识
 * @param code      租户编码
 * @param name      租户名称
 * @param status    租户状态
 * @param expiredAt 到期时间，可为空
 * @param accessible 当前是否可访问（状态为 ACTIVE 且未过期）
 */
public record TenantSnapshot(
        long id, String code, String name, String status, Instant expiredAt, boolean accessible) {
}

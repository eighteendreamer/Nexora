package com.nexora.organization.api;

import java.time.Instant;

/**
 * 企业只读快照。
 *
 * <p>模块对外暴露的<strong>唯一</strong>企业数据形态。刻意不是领域实体：
 * 实施文档 §4.2 要求模块间只通过 Public API 通信，直接暴露实体会让调用方
 * 依赖本模块的内部模型，任何内部重构都会波及外部（{@code 04-api-contract.md} §8）。
 *
 * @param id        企业标识
 * @param tenantId  所属租户标识
 * @param code      企业编码
 * @param name      企业名称
 * @param shortName 简称，可为 {@code null}
 * @param status    企业状态
 * @param active    当前是否可用（状态为 ACTIVE）
 * @param createdAt 创建时间
 */
public record OrganizationSnapshot(
        long id,
        long tenantId,
        String code,
        String name,
        String shortName,
        String status,
        boolean active,
        Instant createdAt) {
}

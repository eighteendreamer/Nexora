package com.nexora.server.application.query;

import com.nexora.server.domain.model.HostKeyFingerprint;

/**
 * 服务器详情读模型（{@code 04-api-contract.md} §2.3）。
 *
 * <h2>⚠️ 它是「列表项 + 详情专属字段」，不是另一份完整视图</h2>
 * <p>详情页的头部与列表页展示的字段<strong>完全一致</strong>，
 * 差别只在多出 {@code description} / {@code osInfo} / {@code hostKey}。
 * <p>因此本记录<strong>复用</strong> {@link ServerListView} 而不是把 16 个字段抄一遍 ——
 * 抄一遍的代价是「以后加一个字段要记得改两处」，
 * 而漏改的表现是<strong>详情页少一个字段，不报错</strong>。
 *
 * <h2>⚠️ {@code ports} 与 {@code latestMetrics} <u>不在</u>本记录里</h2>
 * <p>它们由 {@code ServerObservationQueryService} 提供，
 * 在 <strong>Web 层</strong>组装进同一个响应（{@code 04-api-contract.md} §2.3 的
 * {@code ports} / {@code latestMetrics} 两段）。
 * <p>理由：把它们塞进来会让本服务依赖观测服务，
 * 而「详情」与「观测」是两个不同的读取面（后者有自己的端点与权限）。
 *
 * <h2>⚠️ {@code hostKey} 里<u>没有</u> {@code changed} 字段</h2>
 * <p>契约 §2.3 原写了 {@code "changed": false}，<strong>已更正删除</strong>（2026-10-03）：
 * <p>本模块<strong>不持久化「有待确认的变更」这个状态</strong> ——
 * 指纹变更时连接被<strong>直接拒绝</strong>，库里仍然只有旧指纹；
 * 「有变更」是一个<strong>瞬时的观测结果</strong>，它由
 * {@code POST /servers/{id}/connection-test} 的 {@code hostKeyChanged} 给出。
 * <p>造一个恒为 {@code false} 的字段会让前端<strong>永远显示「无变更」</strong>，
 * 那比没有这个字段更坏。
 *
 * @param summary     列表项（详情页头部复用它）
 * @param description 描述，可为 {@code null}
 * @param osInfo      OS 信息的 jsonb 字符串，可为 {@code null}（尚未采集）
 * @param hostKey     主机密钥指纹，可为 {@code null}（**尚未连接过**）
 */
public record ServerDetailView(
        ServerListView summary,
        String description,
        String osInfo,
        HostKeyFingerprint hostKey) {
}

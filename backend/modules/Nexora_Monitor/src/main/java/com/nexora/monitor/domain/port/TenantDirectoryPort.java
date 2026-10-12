package com.nexora.monitor.domain.port;

import java.util.List;

/**
 * ⚠️ <strong>平台级</strong>租户目录端口（{@code 01-module-design.md} D102 的驱动源）。
 *
 * <h2>⚠️⚠️ 为什么需要它（2026-10-12 实现时发现的设计缺口）</h2>
 * <p>{@code 01} D102/D103 说聚合任务要「遍历有样本的服务器」，而
 * {@code MetricQueryPort} 的<strong>每个方法都带 {@code tenantId}</strong>
 * （与 M10 的 {@code ServerQueryFacade} 一致，那是刻意的租户隔离）。
 *
 * <p>→ 一个<strong>没有请求上下文的后台任务</strong>因此无法自己知道
 * 「有哪些租户」 —— 而它又<strong>不能</strong>去查租户表
 * （{@code AGENTS.md}：禁止跨模块的 Mapper / Entity 访问）。
 *
 * <p>本端口把「租户清单从哪来」这个<strong>会变的事实</strong>关在接口后面 ——
 * 与 {@link MetricQueryPort} 同一条判据（D101）。
 *
 * <h2>⚠️ 它<u>只</u>返回标识</h2>
 * <p>调用方拿到 id 之后，<strong>仍然只能走各模块带 {@code tenantId} 的 api</strong>
 * 去取数据 —— 因此它<strong>不构成一条绕过租户隔离的读路径</strong>。
 * <strong>判据：平台级端口只交「钥匙的名字」，不交「钥匙能开的东西」。</strong>
 *
 * <h2>⚠️ 分页，不是「一次全返回」</h2>
 * <p>租户数会增长，而一个后台任务<strong>不该把整张租户表读进内存</strong>。
 * 调用方按页码递增直到返回空列表。
 */
public interface TenantDirectoryPort {

    /**
     * 分页列出「启用中」的租户标识。
     *
     * @param pageNumber 页码（<strong>从 1 开始</strong>）
     * @param pageSize   每页条数（&gt; 0）
     * @return 租户标识（按标识升序）
     */
    List<Long> listActiveTenantIds(int pageNumber, int pageSize);
}

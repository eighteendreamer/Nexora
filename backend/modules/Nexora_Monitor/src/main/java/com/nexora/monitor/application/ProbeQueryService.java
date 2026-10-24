package com.nexora.monitor.application;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.tenant.TenantContext;
import com.nexora.monitor.domain.MonitorErrorCode;
import com.nexora.monitor.domain.model.Probe;
import com.nexora.monitor.domain.model.ProbeResult;
import com.nexora.monitor.domain.repository.ProbeRepository;
import com.nexora.monitor.domain.repository.ProbeResultRepository;
import org.springframework.stereotype.Service;

/**
 * 探测项查询服务（{@code 04-api-contract} §2.2 端点 5 / §2.3 端点 9）。
 *
 * <h2>⚠️ 租户<u>不</u>从请求里取</h2>
 * <p>一律走 {@link TenantContext#requireId()} —— 接受客户端传 {@code tenantId}
 * 等于把租户隔离交给调用方。
 *
 * <h2>⚠️ 分页返回 {@code PageSlice}（内部类型），控制器转成 {@code PageResult}（对外）</h2>
 * <p>与 M20 同一取舍：{@code PageSlice} 是 Core 的<strong>内部</strong>分页形状，
 * 对外的 {@code PageResult} 是契约形状 —— 两者的字段名不同，
 * 混用会让「契约里的 {@code records}」在某处变成 {@code items}。
 */
@Service
public class ProbeQueryService {

    private final ProbeRepository probeRepository;
    private final ProbeResultRepository resultRepository;

    /**
     * 构造。
     *
     * @param probeRepository  探测项仓储
     * @param resultRepository 探测记录仓储
     */
    public ProbeQueryService(
            ProbeRepository probeRepository, ProbeResultRepository resultRepository) {
        this.probeRepository = probeRepository;
        this.resultRepository = resultRepository;
    }

    /**
     * 分页列出本租户的探测项（端点 5）。
     *
     * @param page     页码（从 1 开始）
     * @param pageSize 每页条数
     * @return 分页结果
     */
    public PageSlice<Probe> list(int page, int pageSize) {
        requirePage(page, pageSize);
        long tenantId = TenantContext.requireId();
        return new PageSlice<>(
                probeRepository.findPage(tenantId, offset(page, pageSize), pageSize),
                probeRepository.countByTenant(tenantId),
                page,
                pageSize);
    }

    /**
     * 分页列出某个探测项的记录（端点 9，<strong>倒序</strong>）。
     *
     * <p>⚠️ <strong>先确认这个探测项属于本租户</strong> —— 否则会得到一个
     * 「不存在」的探测项的（空的）记录列表，而调用方以为「它就是没有记录」。
     * 两者必须分得开：前者 <strong>404</strong>，后者 <strong>200 + 空列表</strong>。
     *
     * @param probeId  探测项标识
     * @param page     页码（从 1 开始）
     * @param pageSize 每页条数
     * @return 分页结果
     * @throws NexoraException 探测项不存在或不属于本租户（404）
     */
    public PageSlice<ProbeResult> results(long probeId, int page, int pageSize) {
        long tenantId = TenantContext.requireId();
        if (probeRepository.findById(tenantId, probeId).isEmpty()) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_PROBE_NOT_FOUND, "探测项不存在：" + probeId);
        }
        return new PageSlice<>(
                resultRepository.findPage(tenantId, probeId, offset(page, pageSize), pageSize),
                resultRepository.countByProbe(tenantId, probeId),
                page,
                pageSize);
    }

    /**
     * 页码 → 偏移（⚠️ 页码从 1 开始，偏移从 0 开始）。
     *
     * @param page     页码
     * @param pageSize 每页条数
     * @return 偏移
     */
    private static int offset(int page, int pageSize) {
        return Math.max(0, page - 1) * pageSize;
    }

    /**
     * 页码与每页条数的下限/上限校验。
     *
     * <p>⚠️⚠️ <strong>为什么必须校验（2026-10-24 实测修复）</strong>：
     * {@code pageSize = -1} 时本模块**直接把它拼进了 SQL 的 {@code LIMIT}** ——
     * PostgreSQL 报 {@code LIMIT must not be negative} → {@code DataIntegrityViolationException}
     * → 落进全局兜底 → **500 {@code INTERNAL_ERROR}**。
     * 这是「**客户端错误不该是 500**」那一族的又一例（{@code MEMORY.md} 4.15b）：
     * 调用方传错参数，却让服务端看起来像崩了。
     *
     * <p>⚠️ 口径与本仓既有实现一致（照 {@code Nexora_Task} 的 {@code TaskPaging}）：
     * **越界即拒绝，不做静默钳制** —— 把 -1 悄悄改成 1 会让调用方无法察觉自己参数写错。
     * 错误码用**平台级** {@code BAD_REQUEST}（不新造同义码，{@code MEMORY.md} 4.5）。
     *
     * @param page     页码（从 1 开始）
     * @param pageSize 每页条数（1..MAX_PAGE_SIZE）
     */
    private static void requirePage(int page, int pageSize) {
        if (page < 1) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "页码必须从 1 开始：" + page);
        }
        if (pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "每页条数必须在 1.." + MAX_PAGE_SIZE + " 之间：" + pageSize);
        }
    }

    /** 每页条数上限（与其它模块的列表端点一致）。 */
    private static final int MAX_PAGE_SIZE = 100;
}

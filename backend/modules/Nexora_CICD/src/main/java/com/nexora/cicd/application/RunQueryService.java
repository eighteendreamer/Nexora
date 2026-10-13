package com.nexora.cicd.application;

import com.nexora.cicd.domain.CiErrorCode;
import com.nexora.cicd.domain.model.PipelineRun;
import com.nexora.cicd.domain.model.RunStatus;
import com.nexora.cicd.domain.model.TriggerKind;
import com.nexora.cicd.domain.repository.CiRunLogRepository;
import com.nexora.cicd.domain.repository.PipelineRunRepository;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.server.api.ServerQueryFacade;
import com.nexora.server.api.ServerSnapshot;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * 运行查询（{@code 04} §2.3 端点 12 / 13 / 14 —— 列表 / 详情 / 分段日志）。
 *
 * <h2>⚠️ 端点 14 的形状（{@code 04} §3.3 逐字）</h2>
 * <p>{@code segments}（只含 {@code seq > afterSeq} 的新段）+ {@code runStatus} +
 * {@code nextAfterSeq}——「一次拿到状态 + 新日志」（前端轮询少一半请求）。
 */
@Component("ciRunQueryService")
public class RunQueryService {

    /** 每页条数上限（照 M13/M17）。 */
    public static final int MAX_PAGE_SIZE = 100;

    private final PipelineRunRepository runRepository;

    private final CiRunLogRepository runLogRepository;

    private final ObjectProvider<ServerQueryFacade> serverQueryFacadeProvider;

    /**
     * 构造。
     *
     * @param runRepository            运行仓储
     * @param runLogRepository         日志仓储
     * @param serverQueryFacadeProvider M10 门面（runnerServerName 补齐；可降级）
     */
    public RunQueryService(
            PipelineRunRepository runRepository,
            CiRunLogRepository runLogRepository,
            ObjectProvider<ServerQueryFacade> serverQueryFacadeProvider) {
        this.runRepository = runRepository;
        this.runLogRepository = runLogRepository;
        this.serverQueryFacadeProvider = serverQueryFacadeProvider;
    }

    /**
     * 分页列表（{@code 04} 端点 12——三个筛选均可空）。
     *
     * @param tenantId    租户
     * @param pipelineId  筛选（可空）
     * @param status      筛选（可空——字符串，服务层转枚举；非法值 400）
     * @param triggerKind 筛选（可空）
     * @param page        页码（从 1 起）
     * @param pageSize    每页条数
     * @return 分页结果
     */
    public RunPage list(
            long tenantId,
            Long pipelineId,
            String status,
            String triggerKind,
            int page,
            int pageSize) {
        RunStatus statusFilter = parseStatus(status);
        TriggerKind triggerFilter = parseTriggerKind(triggerKind);
        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(1, pageSize), MAX_PAGE_SIZE);
        List<RunView> records =
                runRepository
                        .findPage(
                                tenantId, pipelineId, statusFilter, triggerFilter,
                                (safePage - 1) * safeSize, safeSize)
                        .stream()
                        .map(RunView::from)
                        .toList();
        return new RunPage(
                records,
                safePage,
                safeSize,
                runRepository.count(tenantId, pipelineId, statusFilter, triggerFilter));
    }

    /**
     * 详情（{@code 04} 端点 13）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 详情视图
     */
    public RunDetailView detail(long tenantId, long id) {
        PipelineRun run = requireExisting(tenantId, id);
        String runnerServerName = null;
        ServerQueryFacade facade = serverQueryFacadeProvider.getIfAvailable();
        if (facade != null) {
            Optional<ServerSnapshot> server = facade.findById(tenantId, run.runnerServerId());
            runnerServerName = server.map(ServerSnapshot::name).orElse(null);
        }
        return RunDetailView.from(run, runnerServerName);
    }

    /**
     * 分段日志增量拉取（{@code 04} 端点 14 —— 前端轮询）。
     *
     * @param tenantId 租户
     * @param id       运行
     * @param afterSeq 已读到的序号（可空 = 从 0 起）
     * @return 日志视图（段 + 状态 + 下一序号）
     */
    public LogsView logs(long tenantId, long id, Integer afterSeq) {
        PipelineRun run = requireExisting(tenantId, id);
        int after = afterSeq == null ? 0 : Math.max(0, afterSeq);
        List<LogSegmentView> segments =
                runLogRepository.findByRunIdAfterSeq(tenantId, id, after).stream()
                        .map(LogSegmentView::from)
                        .toList();
        int nextAfterSeq = segments.isEmpty() ? after : segments.get(segments.size() - 1).seq();
        return new LogsView(segments, run.status().name(), nextAfterSeq);
    }

    /**
     * 取存在的运行（404 语义的唯一实现）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 聚合
     * @throws NexoraException 不存在（404——跨租户**不区分**）
     */
    public PipelineRun requireExisting(long tenantId, long id) {
        return runRepository
                .findById(tenantId, id)
                .orElseThrow(() -> new NexoraException(CiErrorCode.CI_RUN_NOT_FOUND, "运行记录不存在"));
    }

    // ────────────────────────── 内部 ──────────────────────────

    private static RunStatus parseStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        try {
            return RunStatus.valueOf(status);
        } catch (IllegalArgumentException bad) {
            throw new NexoraException(com.nexora.core.common.exception.ErrorCode.BAD_REQUEST,
                    "状态只能是 PENDING / RUNNING / SUCCEEDED / FAILED / CANCELLED：" + status);
        }
    }

    private static TriggerKind parseTriggerKind(String triggerKind) {
        if (triggerKind == null || triggerKind.isBlank()) {
            return null;
        }
        try {
            return TriggerKind.valueOf(triggerKind);
        } catch (IllegalArgumentException bad) {
            throw new NexoraException(com.nexora.core.common.exception.ErrorCode.BAD_REQUEST,
                    "触发来源只能是 MANUAL / WEBHOOK / SCHEDULE / RETRY：" + triggerKind);
        }
    }

    /**
     * 运行分页结果。
     *
     * @param records  记录
     * @param page     页码
     * @param pageSize 每页条数
     * @param total    总数
     */
    public record RunPage(List<RunView> records, int page, int pageSize, long total) {
    }

    /**
     * 日志视图（{@code 04} §3.3）。
     *
     * @param segments     新段（{@code seq > afterSeq}）
     * @param runStatus    当前运行状态（轮询一次拿到「状态 + 新日志」）
     * @param nextAfterSeq 下一轮的 {@code afterSeq}
     */
    public record LogsView(List<LogSegmentView> segments, String runStatus, int nextAfterSeq) {
    }
}

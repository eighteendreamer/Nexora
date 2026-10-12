package com.nexora.log.adapter.output.server;

import com.nexora.log.domain.port.LogReadPort;
import com.nexora.server.api.CommandOrigin;
import com.nexora.server.api.CommandOutcome;
import com.nexora.server.api.ServerExecutionFacade;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * 采集通道适配器：把 {@link LogReadPort} 接到 M10 的 {@code api} 上
 * （<strong>M10 门面的唯一跨模块落点</strong>）。
 *
 * <h2>⚠️⚠️ {@code scheduled} → {@code CommandOrigin} 的映射<u>只在这里</u></h2>
 * <p>定时采集 → {@code SCHEDULER}（<strong>不写审计</strong>，M10 的 {@code runAndRecord}
 * 分级留痕）；用户点「立即采集」→ {@code USER}（审计 + 命令日志）。
 * <p>⚠️ 留痕<strong>策略</strong>在 M10：本模块只声明「谁触发的」（{@code 01} D101 第 1 条）。
 *
 * <h2>⚠️ 「服务器不存在」→ {@code Optional.empty}</h2>
 * <p>与门面语义同形（含<strong>已软删除</strong>）——调用方据此记
 * {@code SERVER_GONE} + 退避。
 */
@Component("logServerExecAdapter")
public class ServerExecAdapter implements LogReadPort {

    private final ServerExecutionFacade executionFacade;

    /**
     * 构造。
     *
     * @param executionFacade M10 的执行门面
     */
    public ServerExecAdapter(ServerExecutionFacade executionFacade) {
        this.executionFacade = executionFacade;
    }

    @Override
    public Optional<ReadResult> execute(ReadRequest request) {
        Optional<CommandOutcome> outcome = executionFacade.execute(
                request.tenantId(), request.serverId(), request.command(),
                request.timeout(), request.maxOutputBytes(), request.operator(),
                request.scheduled() ? CommandOrigin.SCHEDULER : CommandOrigin.USER);
        return outcome.map(result -> new ReadResult(
                result.exitCode(), result.stdout(), result.stderr(), result.truncated()));
    }
}

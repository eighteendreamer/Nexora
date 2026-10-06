package com.nexora.resource.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.resource.domain.ResourceErrorCode;
import com.nexora.resource.domain.event.ResourceOperationExecutedEvent;
import com.nexora.resource.infrastructure.ServerExecutionAdapter;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * 「在被管的机器上执行一条命令」并把结果<strong>记录下来</strong>。
 *
 * <h2>⚠️⚠️ 为什么从 {@code ResourceOperationService} 抽出来</h2>
 * <p>那个类同时在做三件事：<strong>编排</strong>（确认 → 查容器 → 拼命令）、
 * <strong>执行</strong>（调 M10 的门面）、<strong>记录</strong>（审计 + 事件）。
 * <p>⚠️ 抽它的直接触发是 {@code checkstyle-service-length}（{@code *Service.java} ≤ 500 行），
 * 但<strong>行数只是症状</strong>。
 * <p><strong>判据（与 {@code DiscoveryOutcomeMapper} 同源）：
 * 文件长度上限的价值不在于限制行数，而在于它逼你把「两件事」分开。</strong>
 *
 * <h2>⚠️⚠️ 危险命令判定、命令日志、审计<u>都在 M10 的门面后面</u></h2>
 * <p>{@code 01-module-design} D6：本类<strong>不重复任何一项</strong>。
 * <p>⚠️ 尤其：{@code docker system prune} 已经在 M10 的 {@code CommandPolicy} 九条里，
 * 因此「清理」<strong>自动获得</strong>二次确认 —— M11 一行策略代码都不用写。
 * <p>⚠️ 本类只<strong>额外</strong>做两件 M11 自己的事：
 * <ol>
 *   <li><strong>审计</strong>（走 Core 的端口，不依赖 M05 模块）；</li>
 *   <li><strong>发「一次操作执行完成」事件</strong>（{@code 06-event-contract} §3.3）。</li>
 * </ol>
 */
@Component
public class OperationExecutor {

    /** 单条容器操作的超时（30s —— 远小于代理超时，因此**同步**即可）。 */
    private static final Duration OPERATION_TIMEOUT = Duration.ofSeconds(30);

    /** 操作的输出上限（容器操作输出很小，64 KiB 足够）。 */
    private static final int OPERATION_MAX_OUTPUT = 64 * 1024;

    private final ResourceWriteSupport writeSupport;
    private final ServerExecutionAdapter executionAdapter;

    /**
     * 构造。
     *
     * @param writeSupport     写支持（审计 + 事件）
     * @param executionAdapter M10 的执行门面适配器
     */
    public OperationExecutor(
            ResourceWriteSupport writeSupport, ServerExecutionAdapter executionAdapter) {
        this.writeSupport = writeSupport;
        this.executionAdapter = executionAdapter;
    }

    /**
     * 一次操作的结果。
     *
     * @param containerRowId 容器行标识（服务器级操作为 {@code null}）
     * @param action         动作
     * @param exitCode       退出码
     * @param stdout         标准输出（**原样**）
     * @param stderr         标准错误（**原样**）
     * @param durationMs     耗时
     */
    public record OperationOutcome(
            Long containerRowId, String action, int exitCode,
            String stdout, String stderr, int durationMs) {
    }

    /**
     * 操作失败时带回的现场（{@code 04-api-contract} §3.6）。
     *
     * @param exitCode      退出码
     * @param stderrExcerpt stderr 摘要
     */
    public record OperationFailure(int exitCode, String stderrExcerpt) {
    }

    /**
     * 执行一次操作（**调用 M10 的门面**）。
     *
     * @param tenantId       租户标识
     * @param serverId       服务器标识
     * @param containerRowId 容器行标识（服务器级操作为 {@code null}）
     * @param containerName  容器名（**事件载荷要给人看**；服务器级操作为 {@code null}）
     * @param action         动作
     * @param command        命令
     * @param operator       操作人
     * @return 结果
     * @throws NexoraException 服务器不存在（404）/ 执行失败（502）/ 超时（504）
     */
    public OperationOutcome execute(
            long tenantId, long serverId, Long containerRowId, String containerName,
            OperationAction action, String command, String operator) {
        long startedAt = System.nanoTime();
        Optional<com.nexora.server.api.CommandOutcome> outcome = executionAdapter.execute(
                tenantId, serverId, command, OPERATION_TIMEOUT, OPERATION_MAX_OUTPUT, operator);
        // ⚠️ 耗时在这里量 —— `CommandOutcome` 里**没有**耗时字段
        //    （它是 M10 的契约，而 M10 的 `CommandExecutionView` 才有）。
        //    初稿把它写死成 0 —— 那会让审计里的「耗时 0ms」看起来像「瞬间完成」。
        int durationMs = (int) ((System.nanoTime() - startedAt) / 1_000_000);
        if (outcome.isEmpty()) {
            throw new NexoraException(
                    ResourceErrorCode.RESOURCE_SERVER_NOT_FOUND, "服务器不存在：" + serverId);
        }
        com.nexora.server.api.CommandOutcome result = outcome.get();

        if (!result.succeeded()) {
            // ⚠️ **命令退出码非 0 是 502 而不是 500** ——
            //    失败的是**被管的机器**（上游），不是平台自己。
            //    500 会让用户以为「平台坏了」，而实际是「那台机器上那个容器不见了」。
            writeSupport.audit(serverId, ResourceWriteSupport.ACTION_CONTAINER, true,
                    action.code() + " 失败（退出码 " + result.exitCode() + "）");
            // ⚠️⚠️ **失败也要发事件**（`06-event-contract` §3.3）：
            //    「重启成功了」与「重启失败了」**同样是事实**。
            //    只在失败时发会让「成功的操作」在事件流里**不存在**。
            // ⚠️ 必须在 throw **之前**发 —— 否则这条事实随异常一起消失。
            publishOperation(tenantId, serverId, containerRowId, containerName,
                    action, result.exitCode(), durationMs, operator);
            throw new NexoraException(
                    ResourceErrorCode.RESOURCE_OPERATION_FAILED,
                    "命令执行失败（退出码 " + result.exitCode() + "）",
                    new OperationFailure(result.exitCode(), excerpt(result.stderr())));
        }

        writeSupport.audit(serverId, ResourceWriteSupport.ACTION_CONTAINER,
                action.isHighRisk(),
                action.code() + " 成功（退出码 0）");
        publishOperation(tenantId, serverId, containerRowId, containerName,
                action, result.exitCode(), durationMs, operator);
        return new OperationOutcome(
                containerRowId, action.code(), result.exitCode(),
                result.stdout(), result.stderr(), durationMs);
    }

    /**
     * 发「一次操作执行完成」事件（{@code 06-event-contract} §3.3）。
     *
     * <h2>⚠️⚠️ 只读动作<u>不</u>发事件</h2>
     * <p>{@code LOGS} / {@code INSPECT} / {@code PROCESSES} 走的是同一个
     * {@link #execute} —— 但契约 §3.3 的 {@code action} 取值里
     * <strong>没有它们</strong>。
     * <p>⚠️ 给只读动作也发会让事件流被「有人看了一眼日志」淹没，
     * 而订阅方（M20 通知）会把它们当成**操作**。
     * <p>判据：<strong>「谁改了东西」才是事件，而「谁看了东西」是审计</strong>。
     *
     * @param tenantId       租户标识
     * @param serverId       服务器标识
     * @param containerRowId 容器行标识（服务器级操作为 {@code null}）
     * @param containerName  容器名（服务器级操作为 {@code null}）
     * @param action         动作
     * @param exitCode       退出码
     * @param durationMs     耗时
     * @param operator       操作人
     */
    private void publishOperation(
            long tenantId, long serverId, Long containerRowId, String containerName,
            OperationAction action, int exitCode, int durationMs, String operator) {
        if (action.isReadOnly()) {
            return;
        }
        writeSupport.publish(List.of(new ResourceOperationExecutedEvent(
                tenantId, serverId, containerRowId, containerName, action.code(),
                exitCode, durationMs, operator, java.time.Instant.now())));
    }

    /**
     * 截断 stderr（进错误响应体）。
     *
     * @param stderr stderr
     * @return 摘要（可为 {@code null}）
     */
    private static String excerpt(String stderr) {
        if (stderr == null || stderr.isBlank()) {
            return null;
        }
        String trimmed = stderr.trim();
        return trimmed.length() <= 500 ? trimmed : trimmed.substring(0, 500);
    }
}

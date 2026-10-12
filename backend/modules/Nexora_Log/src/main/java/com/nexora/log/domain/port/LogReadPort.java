package com.nexora.log.domain.port;

import java.time.Duration;
import java.util.Optional;

/**
 * 「经 M10 通道读目标机」的端口（{@code 01} §一）—— 领域侧的抽象。
 *
 * <p>⚠️ <strong>本模块不直接依赖 M10 的 {@code api} 类型</strong>：
 * 适配器（{@code adapter/output/server/ServerExecAdapter}）负责把
 * {@code ServerExecutionFacade} 的返回翻译成本端口自己的记录 ——
 * 与 M11 的 {@code DiscoveryService} 同一手法（「跨模块调用的唯一落点」）。
 */
public interface LogReadPort {

    /**
     * 执行一条只读采集命令。
     *
     * @param request 请求（见记录定义）
     * @return 结果；<strong>服务器不存在（含已软删除）时为空</strong>
     *     —— 调用方据此记 {@code SERVER_GONE} + 退避（{@code 06} §四）
     *     （与 M10 门面的「空 = 可跳过」语义同形）
     * @throws com.nexora.core.common.exception.NexoraException 未配凭据（400）/
     *     命令被拒（403）/ 服务器不可达（502）/ 超时（504）——
     *     ⚠️ 真正的失败**一律抛异常**（调用方据此映射 {@code failureKind}）
     */
    Optional<ReadResult> execute(ReadRequest request);

    /**
     * 读请求。
     *
     * @param tenantId       租户标识（**显式传入** —— 定时任务没有请求上下文）
     * @param serverId       服务器标识
     * @param command        命令（由 {@code LogCommandBuilder} 生成）
     * @param timeout        超时
     * @param maxOutputBytes 输出上限
     * @param operator       操作人（进命令日志；定时采集传 {@code system:log-ingest}）
     * @param scheduled      {@code true} = 定时采集（适配器映射 M10 的
     *                       {@code CommandOrigin.SCHEDULER}：<strong>不写审计</strong>）；
     *                       {@code false} = 用户点「立即采集」（{@code USER}：审计 + 命令日志）
     */
    record ReadRequest(
            long tenantId, long serverId, String command,
            Duration timeout, int maxOutputBytes, String operator, boolean scheduled) {
    }

    /**
     * 读结果。
     *
     * @param exitCode  退出码（恒非空 —— 失败路径抛异常）
     * @param stdout    标准输出（复合脚本的输出）
     * @param stderr    标准错误
     * @param truncated 是否被截断
     */
    record ReadResult(int exitCode, String stdout, String stderr, boolean truncated) {
    }
}

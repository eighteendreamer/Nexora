package com.nexora.server.api;

import java.time.Duration;
import java.util.Optional;

/**
 * 服务器执行门面（<strong>M10 对外唯一的「执行」契约</strong>）。
 *
 * <p>消费方：**M11 Resource**（资源发现的 9 条命令）、
 * **M13 Log**（日志采集 —— `Nexora_Log/01-module-design.md` D101：
 * 复用本门面 + `origin = SCHEDULER`，**不新增通道**）。
 * 将来 M14（CI/CD）、M17（数据库探测）也可能用 —— 但**它们要各自评估**
 * 「同步门面够不够」（见下）。
 *
 * <h2>⚠️ 留痕分级：由 {@link CommandOrigin} 声明「谁触发的」，<u>由 M10</u> 决定「记什么」</h2>
 * <p>两条路径：
 * <ul>
 *   <li>{@code USER}（默认）→ 命令日志 + 事件 + <strong>审计</strong>（既有行为，一字未变）；</li>
 *   <li>{@code SCHEDULER}（M13 的定时采集）→ 命令日志 + 事件，<strong>不写审计</strong> ——
 *       高频、无用户动作，写审计会把 M05 淹成噪声（判据与 M12 的定时任务逐字相同）。</li>
 * </ul>
 * <p>⚠️ 调用方只<strong>声明来源</strong>，不选择留痕项 ——
 * 策略在 M10 内部一处实现（{@code ServerConnectionService#runAndRecord} 的穷举 switch）。
 * <p>⚠️ <strong>一处刻意不分级</strong>：命令命中危险规则被拒绝（DENY）时，
 * 无论来源都写审计（`server.command.denied`）—— 那是<strong>安全事件</strong>，不是例行执行。
 *
 *
 * <h2>⚠️⚠️ 为什么需要它（而不是让消费方自己连）</h2>
 * <p>M11 要在被管的机器上执行发现命令。它有三条路，只有一条是对的：
 *
 * <table border="1">
 *   <caption>三条路</caption>
 *   <tr><th>路</th><th>判断</th></tr>
 *   <tr><td>读 {@link ServerSnapshot} 的 host/sshUser，自己连</td>
 *       <td>❌ <strong>做不到</strong> —— {@code ServerSnapshot} <strong>刻意不带凭据</strong></td></tr>
 *   <tr><td>直接 import M10 的 {@code adapter/output/transport}</td>
 *       <td>❌ <strong>违反硬约束</strong> —— 跨模块只能用 Facade / Event / Infrastructure Adapter</td></tr>
 *   <tr><td><strong>本门面</strong></td><td>✅ 采用</td></tr>
 * </table>
 *
 * <h2>⚠️⚠️ 三条不可协商的约束</h2>
 * <ol>
 *   <li><strong>不返回凭据、不接受 host/port/user</strong> —— 只接受 {@code serverId}
 *       （「给能力，不给原料」，与 {@link ServerQueryFacade} 同源）；</li>
 *   <li><strong>必须过 M10 的 {@code CommandPolicy}</strong> ——
 *       否则 M11 就成了「绕过危险命令拦截的第二条路径」，
 *       而 §40 要求<strong>所有</strong>命令都过策略。
 *       ⚠️ 「M11 执行的是平台生成的命令」<strong>不能</strong>作为绕过的理由 ——
 *       因为<strong>这个前提无法被机器验证</strong>；</li>
 *   <li><strong>写命令日志（脱敏）+ 审计</strong> ——
 *       M11 的执行与用户在 M10 界面里敲命令<strong>是同一件事</strong>，必须同样留痕。</li>
 * </ol>
 *
 * <h2>⚠️ 调用方必须显式提供 {@code tenantId} 与 {@code operator}</h2>
 * <p><strong>不能用 {@code TenantContext}</strong> —— 因为 M11 的发现是
 * <strong>异步</strong>的（{@code Nexora_Resource/04-api-contract.md} §1.3：202 + 轮询），
 * 它跑在<strong>没有请求上下文的线程</strong>上。
 * <p>若本门面去读 {@code TenantContext}：轻则抛错，重则
 * <strong>把「操作人」记成 {@code anonymous}</strong> —— 而审计里丢失操作人
 * 是<strong>最不该发生</strong>的一件事。
 *
 * <h2>⚠️ 它是<u>同步</u>的（以及什么时候需要异步版本）</h2>
 * <p>当前消费方（M11 的发现与容器操作）的单次命令都在 **120s 以内**，
 * 而同步调用配合调用方的异步外壳（202 + 轮询）是够的。
 * <p>⚠️ <strong>但 M14（CI/CD）的构建命令是分钟级的</strong> ——
 * 到那时需要一个异步版本（返回任务 id + 轮询），
 * <strong>而不是把本方法的超时调大</strong>（那会让 HTTP 线程被占满）。
 * <p>登记位置：{@code Nexora_Resource/00-scope.md} §八 第 2 项。
 */
public interface ServerExecutionFacade {

    /**
     * 在指定服务器上执行一条命令（<strong>带触发来源</strong>）。
     *
     * @param tenantId       租户标识（<strong>显式传入</strong>，见类注释）
     * @param serverId       服务器标识
     * @param command        命令（**必须过 {@code CommandPolicy}**）
     * @param timeout        超时（硬上限 600s，由 {@code CommandRequest} 夹紧）
     * @param maxOutputBytes 输出上限（硬上限 4 MiB，由 {@code CommandRequest} 夹紧）
     * @param operator       操作人（进命令日志与审计）
     * @param origin         触发来源（决定留痕级别，见类注释）
     * @return 执行结果；<strong>服务器不存在（含已软删除）时为空</strong>
     * @throws com.nexora.core.common.exception.NexoraException 未配凭据（400）/
     *     命令被拒（403）/ 服务器不可达（502）/ 超时（504）——
     *     ⚠️ <strong>失败一律抛异常而不是返回空</strong>：
     *     调用方据此区分「没找到」与「执行失败」，
     *     而两者的处置完全不同（前者跳过，后者记 `failureKind`）
     */
    Optional<CommandOutcome> execute(
            long tenantId, long serverId, String command,
            Duration timeout, int maxOutputBytes, String operator, CommandOrigin origin);

    /**
     * 在指定服务器上执行一条命令（<strong>等价于 {@code origin = USER}</strong>）。
     *
     * <p>⚠️ 保留这个 6 参版的理由：<strong>M11 零改动</strong>（`MEMORY.md` 1.8：
     * 公开 API 一字不改 ⇒ 调用方零改动）。它只是一个 {@code default} 委托 ——
     * <strong>留痕分级只有一处实现</strong>（7 参版），两个重载不会分叉。
     *
     * @param tenantId       租户标识（<strong>显式传入</strong>，见类注释）
     * @param serverId       服务器标识
     * @param command        命令（**必须过 {@code CommandPolicy}**）
     * @param timeout        超时（硬上限 600s，由 {@code CommandRequest} 夹紧）
     * @param maxOutputBytes 输出上限（硬上限 4 MiB，由 {@code CommandRequest} 夹紧）
     * @param operator       操作人（进命令日志与审计）
     * @return 执行结果；<strong>服务器不存在（含已软删除）时为空</strong>
     * @throws com.nexora.core.common.exception.NexoraException 未配凭据（400）/
     *     命令被拒（403）/ 服务器不可达（502）/ 超时（504）
     */
    default Optional<CommandOutcome> execute(
            long tenantId, long serverId, String command,
            Duration timeout, int maxOutputBytes, String operator) {
        return execute(tenantId, serverId, command, timeout, maxOutputBytes, operator,
                CommandOrigin.USER);
    }
}

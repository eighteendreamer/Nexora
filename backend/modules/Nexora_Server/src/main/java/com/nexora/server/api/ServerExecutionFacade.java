package com.nexora.server.api;

import java.time.Duration;
import java.util.Optional;

/**
 * 服务器执行门面（<strong>M10 对外唯一的「执行」契约</strong>）。
 *
 * <p>消费方：**M11 Resource**（资源发现的 9 条命令）。
 * 将来 M14（CI/CD）、M17（数据库探测）也可能用 —— 但**它们要各自评估**
 * 「同步门面够不够」（见下）。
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
     * 在指定服务器上执行一条命令。
     *
     * @param tenantId       租户标识（<strong>显式传入</strong>，见类注释）
     * @param serverId       服务器标识
     * @param command        命令（**必须过 {@code CommandPolicy}**）
     * @param timeout        超时（硬上限 600s，由 {@code CommandRequest} 夹紧）
     * @param maxOutputBytes 输出上限（硬上限 4 MiB，由 {@code CommandRequest} 夹紧）
     * @param operator       操作人（进命令日志与审计）
     * @return 执行结果；<strong>服务器不存在（含已软删除）时为空</strong>
     * @throws com.nexora.core.common.exception.NexoraException 未配凭据（400）/
     *     命令被拒（403）/ 服务器不可达（502）/ 超时（504）——
     *     ⚠️ <strong>失败一律抛异常而不是返回空</strong>：
     *     调用方据此区分「没找到」与「执行失败」，
     *     而两者的处置完全不同（前者跳过，后者记 `failureKind`）
     */
    Optional<CommandOutcome> execute(
            long tenantId, long serverId, String command,
            Duration timeout, int maxOutputBytes, String operator);
}

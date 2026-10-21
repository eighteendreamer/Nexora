package com.nexora.server.application;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.server.adapter.output.transport.CommandRequest;
import com.nexora.server.adapter.output.transport.CommandResult;
import com.nexora.server.adapter.output.transport.ConnectionProbeResult;
import com.nexora.server.adapter.output.transport.ServerTransport;
import com.nexora.server.api.CommandOrigin;
import com.nexora.server.domain.ServerErrorCode;
import com.nexora.server.domain.event.ServerCommandDeniedEvent;
import com.nexora.server.domain.event.ServerCommandExecutedEvent;
import com.nexora.server.domain.event.ServerHostKeyChangedEvent;
import com.nexora.server.domain.event.ServerOnlineStatusChangedEvent;
import com.nexora.server.domain.model.CommandText;
import com.nexora.server.domain.model.HostKeyFingerprint;
import com.nexora.server.domain.model.OnlineStatus;
import com.nexora.server.domain.model.Server;
import com.nexora.server.domain.repository.ServerCommandLogRepository;
import com.nexora.server.domain.repository.ServerRepository;
import com.nexora.server.domain.service.CommandDecision;
import com.nexora.server.domain.service.CommandPolicy;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 连接与执行的<strong>门面</strong>（{@code 01-module-design.md} §一：「唯一入口」）。
 *
 * <h2>⚠️⚠️ 命令执行的五项约束必须都在这里</h2>
 * <p>{@code 01-module-design.md} D5 把 §40 的「所有命令必须…」逐条落点，
 * 而它们<strong>全部落在 {@link #executeCommand}</strong>：
 *
 * <table border="1">
 *   <caption>五项约束的落点</caption>
 *   <tr><th>§40 要求</th><th>落点</th><th>漏掉的后果</th></tr>
 *   <tr><td>权限验证</td><td>Web 层 {@code @RequiresPermission} + {@code ServerAccessGuard}</td><td>越权执行</td></tr>
 *   <tr><td>审计</td><td>{@code ServerWriteSupport.audit} + {@code server_command_log}</td><td>无法追溯</td></tr>
 *   <tr><td>超时</td><td>{@code CommandRequest}（默认 30s，硬上限 600s）</td><td>命令挂死占住连接</td></tr>
 *   <tr><td>输出限制</td><td>{@code CommandRequest}（默认 256 KiB，硬上限 4 MiB）</td><td>平台被 {@code yes} 打满内存</td></tr>
 *   <tr><td>危险命令拦截</td><td>{@link CommandPolicy#decide(String)}</td><td>见 D4</td></tr>
 * </table>
 *
 * <p><strong>判据：「必须同时满足的 N 个条件」应当写在同一个方法里。</strong>
 * 分散写会让「新增一条执行路径时漏掉其中一项」成为可能 ——
 * 而漏掉的那一项<strong>不会有任何报错</strong>。
 *
 * <h2>⚠️ 顺序：命令执行的顺序与其它写操作<u>不同</u></h2>
 * <p>其它写操作是「① 持久化 → ② 发事件 → ③ 写审计」；
 * 命令执行是<strong>「① 执行 → ② 写命令日志 → ③ 发事件 → ④ 写审计」</strong>
 * （{@code 06-event-contract.md} §3.4）。
 * <p>理由：<strong>审计必须含退出码</strong>，而退出码来自 SSH 执行。
 * 把审计写在执行之前，就会出现「审计说执行了、实际超时了」。
 */
@Component("serverConnectionService")
public class ServerConnectionService {

    /** 审计动作：连接测试。 */
    private static final String ACTION_TEST = "server.connection.test";

    /** 审计动作：命令执行。 */
    private static final String ACTION_EXECUTE = "server.command.execute";

    /** 审计动作：命令被拦截（**安全事件**）。 */
    private static final String ACTION_DENIED = "server.command.denied";

    /** 审计动作：重启。 */
    private static final String ACTION_RESTART = "server.restart";

    /** 审计动作：确认主机密钥变更（**安全事件**）。 */
    private static final String ACTION_HOST_KEY_CONFIRM = "server.hostkey.confirm";

    private final ServerAccessGuard guard;
    private final ServerWriteSupport writeSupport;
    private final ServerConnectionFactory connectionFactory;
    private final ServerTransport transport;
    private final ServerCommandLogRepository commandLogRepository;
    private final CommandPolicy commandPolicy;
    private final ServerRepository serverRepository;

    /**
     * 构造。
     *
     * @param guard                访问守卫
     * @param writeSupport         写操作载体（持久化 / 事件 / 审计）
     * @param connectionFactory    连接参数装配
     * @param transport            传输端口（SSH / Agent）
     * @param commandLogRepository 命令日志仓储
     * @param commandPolicy        危险命令策略
     * @param serverRepository     服务器仓储（**仅供 {@code executeInternal} 用显式租户查**）
     */
    public ServerConnectionService(
            ServerAccessGuard guard,
            ServerWriteSupport writeSupport,
            ServerConnectionFactory connectionFactory,
            ServerTransport transport,
            ServerCommandLogRepository commandLogRepository,
            CommandPolicy commandPolicy,
            ServerRepository serverRepository) {
        this.guard = guard;
        this.writeSupport = writeSupport;
        this.connectionFactory = connectionFactory;
        this.transport = transport;
        this.commandLogRepository = commandLogRepository;
        this.commandPolicy = commandPolicy;
        this.serverRepository = serverRepository;
    }

    // ────────────────────────────────────────────────────────────
    // 连接测试
    // ────────────────────────────────────────────────────────────

    /**
     * 连接测试（<strong>只读探测</strong>）。
     *
     * <p>⚠️ <strong>首次连接会记录指纹（TOFU 的「首次接受」）</strong>；
     * 指纹<strong>变更</strong>时传输层直接拒绝连接，
     * 此时 {@code hostKeyChanged = true} —— 那是<strong>安全事件</strong>，
     * 与「连不上」是两件事（见 {@link ConnectionTestView}）。
     *
     * <p>⚠️ <strong>不自动确认变更</strong>：确认必须走
     * {@link #confirmHostKeyChange}（需要权限点、指纹比对与原因）。
     *
     * @param serverId 服务器标识
     * @return 测试结果
     */
    public ConnectionTestView testConnection(long serverId) {
        Server server = guard.requireServer(serverId);
        guard.requireCredentialConfigured(server);
        ConnectionProbeResult probe = transport.probe(connectionFactory.forServer(server));
        long elapsedMs = probe.elapsed() == null ? 0L : probe.elapsed().toMillis();

        // ⚠️⚠️ 探测**之后**重新加载：探测要数秒，期间心跳任务可能已改过这一行 →
        //    用旧版本 persist 会 409「服务器已被他人修改」，而改它的是平台自己（2026-10-21）。
        Server fresh = guard.requireServer(serverId);

        if (probe.success()) {
            HostKeyFingerprint observed = new HostKeyFingerprint(
                    probe.hostKeyAlgorithm(), probe.observedHostKey(), Instant.now());
            boolean firstSeen = fresh.observeHostKey(observed);
            List<Object> events = new ArrayList<>();
            OnlineStatus before = fresh.onlineStatus();
            fresh.recordHeartbeat(true, Instant.now());
            collectFlip(fresh, before, events);
            Server saved = writeSupport.persist(fresh, fresh.version(), events);
            writeSupport.audit(serverId, ACTION_TEST, false,
                    "连接成功，耗时 " + elapsedMs + "ms"
                            + (firstSeen ? "，首次记录主机密钥" : ""));
            return new ConnectionTestView(
                    true, null, observed.sha256(), observed.algorithm(),
                    elapsedMs, firstSeen, false, saved.version());
        }

        boolean hostKeyChanged = probe.reason()
                == ConnectionProbeResult.FailureReason.HOST_KEY_REJECTED;
        Server saved = fresh;
        if (!hostKeyChanged) {
            // ⚠️ 指纹变更时**不动状态** —— 机器可能好好的，是我们不再信任它了。
            //    把它标成 OFFLINE 会让用户以为「服务器挂了」，从而找错方向。
            List<Object> events = new ArrayList<>();
            OnlineStatus before = fresh.onlineStatus();
            fresh.recordHeartbeat(false, Instant.now());
            collectFlip(fresh, before, events);
            saved = writeSupport.persist(fresh, fresh.version(), events);
        }
        writeSupport.audit(serverId, ACTION_TEST, false,
                "连接失败：" + probe.reason() + "，耗时 " + elapsedMs + "ms"
                        + (hostKeyChanged ? "（主机密钥变更，已拒绝）" : ""));
        return new ConnectionTestView(
                false, probe.reason() == null ? "OTHER" : probe.reason().name(),
                null, null, elapsedMs, false, hostKeyChanged, saved.version());
    }

    // ────────────────────────────────────────────────────────────
    // 命令执行
    // ────────────────────────────────────────────────────────────

    /**
     * 执行一条命令（<strong>五项约束都在本方法内</strong>，见类注释）。
     *
     * @param serverId       服务器标识
     * @param rawCommand     命令原文
     * @param timeoutSeconds 超时秒数，可为 {@code null}（取默认 30s）
     * @param maxOutputBytes 输出上限字节，可为 {@code null}（取默认 256 KiB）
     * @param confirmed      二次确认标记，可为 {@code null}
     * @return 执行结果
     * @throws NexoraException 命令被拒（403）/ 需要确认（428）/ 不可达（502）/ 超时（504）
     */
    public CommandExecutionView executeCommand(
            long serverId, String rawCommand, Integer timeoutSeconds,
            Integer maxOutputBytes, Boolean confirmed) {
        Server server = guard.requireServer(serverId);
        guard.requireCredentialConfigured(server);

        // ⚠️ 长度上限**必须在策略之前**生效（CommandText 的类注释：
        //    超长输入可能让正则回溯爆炸，也可能被用来藏危险命令）
        CommandText command = new CommandText(rawCommand);
        CommandDecision decision = commandPolicy.decide(command.value());
        rejectIfNotAllowed(server, command, decision, confirmed);

        Duration timeout = timeoutSeconds == null ? null : Duration.ofSeconds(timeoutSeconds);
        int maxOutput = maxOutputBytes == null
                ? CommandRequest.DEFAULT_MAX_OUTPUT : maxOutputBytes;
        return runAndRecord(server, command, timeout, maxOutput, ACTION_EXECUTE,
                guard.operator(), CommandOrigin.USER);
    }

    /**
     * 供 {@code ServerExecutionFacade} 调用的<strong>无确认路径</strong>（M11 资源发现用）。
     *
     * <h2>⚠️⚠️ 它与 {@link #executeCommand} 的三处差异（每一处都有理由）</h2>
     *
     * | # | 差异 | 理由 |
     * |---|---|---|
     * | 1 | **显式收 {@code tenantId} / {@code operator}**，<strong>不读 {@code TenantContext}</strong> | ⚠️ M11 的发现是**异步**的（`04-api-contract` §1.3：202 + 轮询）→ 它跑在**没有请求上下文的线程**上。<br>读 `TenantContext` 会抛错；读 `CurrentOperatorResolver` 会得到 `anonymous`（审计里**丢失了操作人**） |
     * | 2 | **`CONFIRM` 视为已确认** | 调用方是**平台**（用户点了「发现」按钮，**按钮本身就是确认**）—— 与「用户在命令框里敲了一条命令」不是一回事 |
     * | 3 | **输出上限可调** | 发现的复合脚本输出远超默认的 256 KiB（`nginx -T` + `ps` + `docker ps` 加起来） |
     *
     * <h2>⚠️⚠️ 但 <u>{@code DENY} 分支<u>不变</u></h2>
     * <p>「调用方是平台」<strong>不能</strong>成为绕过危险命令拦截的理由 ——
     * 因为<strong>这个前提无法被机器验证</strong>（没有任何机制阻止将来有人加一条带参数的命令）。
     * <p>⚠️ <strong>这是本模块最需要评审的一行</strong>（`Nexora_Resource/01-module-design` §4.1）。
     *
     * @param tenantId       租户标识（**显式传入**）
     * @param serverId       服务器标识
     * @param command        命令
     * @param timeout        超时
     * @param maxOutputBytes 输出上限
     * @param operator       操作人（进审计与命令日志）
     * @param origin         触发来源（**决定留痕级别**，见 {@link #runAndRecord}）——
     *                       M13 的定时采集传 {@code SCHEDULER}（不写审计）；
     *                       M11 经 6 参门面进来的调用恒为 {@code USER}
     * @return 执行结果
     * @throws NexoraException 服务器不存在 / 未配凭据 / 命令被拒（403）
     */
    public CommandExecutionView executeInternal(
            long tenantId, long serverId, String command, Duration timeout,
            int maxOutputBytes, String operator, CommandOrigin origin) {
        // ⚠️ 用显式 tenantId 查，**不走 ServerAccessGuard**（它要 TenantContext）
        Server server = serverRepository.findById(tenantId, serverId)
                .orElseThrow(() -> new NexoraException(
                        ServerErrorCode.SERVER_NOT_FOUND, "服务器不存在：" + serverId));
        if (!server.hasCredential()) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_CREDENTIAL_NOT_FOUND,
                    "服务器「" + server.name().value() + "」尚未配置凭据，无法连接");
        }
        CommandText text = new CommandText(command);
        CommandDecision decision = commandPolicy.decide(text.value());
        if (decision.denied()) {
            // ⚠️ DENY 仍然拒绝 —— 见方法注释
            denyAndThrow(server, text, decision, operator);
        }
        // ⚠️ CONFIRM 不在这里拦 —— 调用方是平台，按钮本身就是确认
        return runAndRecord(
                server, text, timeout, maxOutputBytes, ACTION_EXECUTE, operator, origin);
    }

    /**
     * 重启服务器（<strong>一等端点</strong>，{@code 04-api-contract.md} §2.8）。
     *
     * <h2>⚠️ 为什么它是一等端点而不是让用户敲 {@code reboot}</h2>
     * <p>① §13 明列了 {@code server:restart} 权限点 —— <strong>没有端点就没有它的落点</strong>；
     * ② {@code reboot} 在 §58 的危险清单里，走通用命令会让用户<strong>必须知道该敲什么</strong>；
     * ③ 一等端点能给出<strong>更精确的确认文案</strong>。
     *
     * <p>⚠️ <strong>它仍然过 {@link CommandPolicy}</strong>（最终执行的就是 {@code reboot}）——
     * <strong>两条路径共用同一个策略</strong>，不是绕过。
     *
     * @param serverId 服务器标识
     * @param graceful {@code true} 用 {@code systemctl reboot}；{@code false} 用 {@code reboot -f}
     * @param confirmed 必须为 {@code true}，否则 428
     * @return 执行结果（**调用方返回 202**，不等待机器回来）
     * @throws NexoraException 未确认（428）/ 不可达（502）
     */
    public CommandExecutionView restart(long serverId, Boolean graceful, Boolean confirmed) {
        Server server = guard.requireServer(serverId);
        guard.requireCredentialConfigured(server);
        if (!Boolean.TRUE.equals(confirmed)) {
            throw new NexoraException(
                    ErrorCode.CONFIRMATION_REQUIRED,
                    "重启服务器需要二次确认",
                    new CommandDeniedData(null, "CONFIRM", "reboot"));
        }
        CommandText command = new CommandText(
                Boolean.FALSE.equals(graceful) ? "reboot -f" : "systemctl reboot");
        rejectIfNotAllowed(server, command, commandPolicy.decide(command.value()), Boolean.TRUE);
        return runAndRecord(
                server, command, Duration.ofSeconds(30), 64 * 1024, ACTION_RESTART,
                guard.operator(), CommandOrigin.USER);
    }

    // ────────────────────────────────────────────────────────────
    // 主机密钥
    // ────────────────────────────────────────────────────────────

    /**
     * 确认主机密钥变更（<strong>安全决策</strong>，{@code 04-api-contract.md} §五）。
     *
     * <h2>⚠️⚠️ 它是本模块唯一「确认的是一个<u>安全判断</u>」的操作</h2>
     * <p>它的 {@code confirmed} 语义不是「我知道后果」，而是「<strong>我核对过指纹</strong>」——
     * 因此请求体要求一个额外的 {@code fingerprint} 字段，
     * 且服务端<strong>校验它与当前看到的指纹一致</strong>（防「无脑点确认」）。
     *
     * <p>⚠️ <strong>「当前看到的指纹」怎么来</strong>：用一个
     * {@code expectedHostKey = null} 的探测连接（{@link ServerConnectionFactory#forObservation}）——
     * 它<strong>不</strong>因指纹变更而拒绝，从而能把真实指纹取回来比对。
     * 比对在<strong>之后</strong>发生，因此 MITM 拿不出与用户粘贴值一致的密钥。
     *
     * <p>⚠️ 这是 {@code ServerHostKeyChangedEvent} 的<strong>唯一</strong>触发点
     * （{@code 06-event-contract.md} §3 第 7 行：「人工确认主机密钥变更」）。
     *
     * @param serverId    服务器标识
     * @param fingerprint 用户在界面上粘贴的指纹（应与当前观察到的一致）
     * @param reason      变更原因（进审计与事件）
     * @param confirmed   必须为 {@code true}
     * @return 更新后的服务器
     * @throws NexoraException 未确认（428）/ 不可达（502）/ 指纹不匹配（409）
     */
    public Server confirmHostKeyChange(
            long serverId, String fingerprint, String reason, Boolean confirmed) {
        Server server = guard.requireServer(serverId);
        guard.requireCredentialConfigured(server);
        if (!Boolean.TRUE.equals(confirmed)) {
            throw new NexoraException(
                    ErrorCode.CONFIRMATION_REQUIRED,
                    "确认主机密钥变更需要二次确认",
                    new CommandDeniedData(null, "CONFIRM", null));
        }
        ConnectionProbeResult probe = transport.probe(connectionFactory.forObservation(server));
        if (!probe.success() || probe.observedHostKey() == null) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_UNREACHABLE,
                    "无法观察当前主机密钥（服务器不可达）",
                    new CommandDeniedData(null, "ALLOW", null));
        }
        HostKeyFingerprint old = server.hostKey();
        HostKeyFingerprint observed = new HostKeyFingerprint(
                probe.hostKeyAlgorithm(), probe.observedHostKey(), Instant.now());
        // ⚠️ 指纹比对与原因校验都在聚合里 —— 规则只有一处实现
        server.confirmHostKeyChange(observed, fingerprint, reason);
        Server saved = writeSupport.persist(server, server.version(), List.of(
                ServerHostKeyChangedEvent.of(
                        server.tenantId(), serverId, server.name().value(),
                        old == null ? null : old.algorithm(),
                        old == null ? null : old.sha256(),
                        observed.algorithm(), observed.sha256(),
                        reason, guard.operator())));
        writeSupport.audit(serverId, ACTION_HOST_KEY_CONFIRM, true,
                "确认主机密钥变更：" + oldDisplay(old) + " -> " + observed.display()
                        + "，原因：" + reason);
        return saved;
    }

    // ────────────────────────────────────────────────────────────
    // 内部
    // ────────────────────────────────────────────────────────────

    /**
     * 策略不允许时抛错（{@code DENY} → 403，{@code CONFIRM} 未确认 → 428）。
     *
     * <p>⚠️ <strong>被拦截也要留痕</strong>：写一条「被拒绝」的命令日志 +
     * 发 {@code ServerCommandDeniedEvent}（安全告警）+ 写审计 ——
     * 三条都在 {@link #denyAndThrow} 里。
     *
     * @param server    服务器
     * @param command   命令
     * @param decision  判定
     * @param confirmed 二次确认标记
     */
    private void rejectIfNotAllowed(
            Server server, CommandText command, CommandDecision decision, Boolean confirmed) {
        if (decision.denied()) {
            denyAndThrow(server, command, decision, guard.operator());
        }
        if (decision.needsConfirmation() && !Boolean.TRUE.equals(confirmed)) {
            throw new NexoraException(
                    ErrorCode.CONFIRMATION_REQUIRED,
                    "命令命中危险规则 [" + decision.ruleId() + "]，需要二次确认",
                    new CommandDeniedData(
                            decision.ruleId(), decision.mode().name(), command.digest()));
        }
    }

    /**
     * 记录一次「被拒绝」并抛 403。
     *
     * <p>⚠️ <strong>它<u>不</u>按 {@link CommandOrigin} 分级</strong>（与 {@link #runAndRecord} 刻意不同）：
     * 被拒绝的命令是<strong>安全事件</strong>（低频、高价值）——
     * 即便来源是定时任务（{@code SCHEDULER}），也必须留下「有人在目标机上试了一条危险命令」
     * 的审计记录。分级的对象是「<strong>成功的例行执行</strong>」，不是「被拦下的可疑动作」。
     *
     * @param server   服务器
     * @param command  命令
     * @param decision 判定
     */
    private void denyAndThrow(
            Server server, CommandText command, CommandDecision decision, String operator) {
        commandLogRepository.append(new ServerCommandLogRepository.CommandLogView(
                null, server.tenantId(), server.id(), command.sha256(), command.digest(),
                null, null, null, false, true, decision.ruleId(), operator, Instant.now()));
        writeSupport.publish(List.of(ServerCommandDeniedEvent.of(
                server.tenantId(), server.id(), command.sha256(), command.digest(),
                decision.ruleId(), decision.mode().name(), operator)));
        writeSupport.audit(server.id(), ACTION_DENIED, true,
                "命中规则 " + decision.ruleId() + "，摘要 " + command.digest());
        throw new NexoraException(
                ServerErrorCode.SERVER_COMMAND_DENIED,
                "命令命中危险规则 [" + decision.ruleId() + "]，已拒绝执行",
                new CommandDeniedData(
                        decision.ruleId(), decision.mode().name(), command.digest()));
    }

    /**
     * 真正执行并落库（<strong>顺序：执行 → 日志 → 事件 → 审计</strong>）。
     *
     * <h2>⚠️⚠️ 留痕分级：由 {@code origin} 决定，<u>穷举 switch</u> 在下面</h2>
     * <p>它只影响<strong>审计</strong>一项：{@code SCHEDULER}（M13 的定时采集）
     * <strong>不写审计</strong> —— 高频、无用户动作（判据与 M12 的定时任务逐字相同：
     * 每分钟一条审计，一年就是 52 万行，而它们不回答任何「谁做了什么」）。
     * 命令日志与 {@code ServerCommandExecutedEvent} <strong>两条路径都写</strong>
     * （前者可查、可轮转；后者订阅方需要）。
     *
     * <p>⚠️ <strong>为什么用穷举 switch 而不是 {@code if (origin != SCHEDULER)}</strong>：
     * 将来给 {@link CommandOrigin} 加第三个值时，穷举 switch 会让本方法
     * <strong>编不过</strong>，从而强制新来者<strong>显式决定</strong>它的留痕级别；
     * 而「非 SCHEDULER 就写」的写法会让新值<strong>静默继承</strong>某一边
     * （不管继承哪边，都可能不是它想要的）。
     *
     * @param server    服务器
     * @param command   命令
     * @param timeout   超时，可为 {@code null}
     * @param maxOutput 输出上限
     * @param action    审计动作名
     * @param operator  操作人（**显式传入**，不在这里读 {@code TenantContext}）——
     *                  ⚠️ 因为 {@link #executeInternal} 可能跑在**没有请求上下文的线程**上
     * @param origin    触发来源（决定是否写审计）
     * @return 执行结果
     */
    private CommandExecutionView runAndRecord(
            Server server, CommandText command, Duration timeout, int maxOutput, String action,
            String operator, CommandOrigin origin) {
        CommandResult result = transport.execute(
                connectionFactory.forServer(server),
                new CommandRequest(command.value(), timeout, maxOutput));
        int durationMs = (int) result.duration().toMillis();
        ServerCommandLogRepository.CommandLogView logged = commandLogRepository.append(
                new ServerCommandLogRepository.CommandLogView(
                        null, server.tenantId(), server.id(), command.sha256(), command.digest(),
                        result.exitCode(), durationMs, result.outputBytes(), result.truncated(),
                        false, null, operator, Instant.now()));
        writeSupport.publish(List.of(ServerCommandExecutedEvent.of(
                server.tenantId(), server.id(), logged.id(), command.sha256(), command.digest(),
                result.exitCode(), durationMs, result.outputBytes(), result.truncated(), operator)));
        boolean auditWorthy = switch (origin) {
            case USER -> true;
            case SCHEDULER -> false;
        };
        if (auditWorthy) {
            writeSupport.audit(server.id(), action, true,
                    "退出码 " + result.exitCode() + "，耗时 " + durationMs + "ms，摘要 "
                            + command.digest());
        }
        return new CommandExecutionView(
                logged.id(), result.exitCode(), result.stdout(), result.stderr(),
                durationMs, result.outputBytes(), result.truncated(), false);
    }

    /**
     * 状态翻转时收集事件（<strong>不翻转则 0 个</strong>）。
     *
     * <p>⚠️ {@code 06-event-contract.md} §3.3：每次心跳都发会产生
     * 144,000 个事件/天（60s × 100 台），而其中绝大多数是「还是 ONLINE」。
     * <strong>「状态事件」的语义是「状态变了」，不是「我检查过了」。</strong>
     *
     * @param server 服务器（**已**被改过状态）
     * @param before 改之前的状态
     * @param events 事件收集器
     */
    private static void collectFlip(Server server, OnlineStatus before, List<Object> events) {
        if (before == server.onlineStatus()) {
            return;
        }
        events.add(ServerOnlineStatusChangedEvent.of(
                server.tenantId(), server.id(), server.name().value(),
                before.name(), server.onlineStatus().name()));
    }

    /**
     * 把指纹渲染成可读形式（审计里用）。
     *
     * @param fingerprint 指纹，可为 {@code null}（首次记录）
     * @return 可读形式
     */
    private static String oldDisplay(HostKeyFingerprint fingerprint) {
        return fingerprint == null ? "(无)" : fingerprint.display();
    }
}

package com.nexora.server.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.server.domain.ServerErrorCode;
import com.nexora.server.domain.model.Server;
import com.nexora.server.domain.repository.ServerRepository;
import com.nexora.server.domain.repository.TerminalTicketPort;
import com.nexora.server.infrastructure.RedisTerminalTicketStore;
import org.springframework.stereotype.Component;

/**
 * 在线终端的票据服务（{@code 01-module-design.md} D6）。
 *
 * <h2>⚠️ 链路是两段，第二段<u>没有</u>登录态</h2>
 * <pre>
 *   ① POST /servers/{id}/terminal-ticket   （普通 HTTP，带 nexora-token）
 *      → 签发票据（绑 tenantId + serverId + operator）
 *   ② WS  /ws/servers/{id}/terminal?ticket=xxx
 *      → 校验票据（**取用即删**）→ 开 PTY → 双向转发
 * </pre>
 *
 * <p>⚠️ <strong>第 ② 段不能用 {@code ServerAccessGuard}</strong>：
 * 它从 {@code TenantContext} 取租户，而 WS 握手<strong>没有那个上下文</strong>
 * （没有经过租户过滤器）。
 * <p>因此 {@link #consumeTicket} 用<strong>票据里携带的租户</strong>去查服务器 ——
 * 而票据是第 ① 段在<strong>有登录态时</strong>签发的，因此这个租户是可信的。
 *
 * <p>⚠️ <strong>这正是票据必须绑 {@code tenantId} 的原因</strong>：
 * 若只绑 {@code serverId}，第 ② 段就<strong>没有可信的租户来源</strong>了。
 */
@Component("serverTerminalService")
public class ServerTerminalService {

    /** 审计动作：打开终端。 */
    private static final String ACTION_OPEN = "server.terminal.open";

    private final ServerAccessGuard guard;
    private final ServerWriteSupport writeSupport;
    private final ServerRepository serverRepository;
    private final TerminalTicketPort ticketPort;

    /**
     * 构造。
     *
     * @param guard            访问守卫（**只用于第 ① 段**）
     * @param writeSupport     写操作载体（审计）
     * @param serverRepository 服务器仓储（**第 ② 段用票据里的租户**）
     * @param ticketPort       票据端口
     */
    public ServerTerminalService(
            ServerAccessGuard guard,
            ServerWriteSupport writeSupport,
            ServerRepository serverRepository,
            TerminalTicketPort ticketPort) {
        this.guard = guard;
        this.writeSupport = writeSupport;
        this.serverRepository = serverRepository;
        this.ticketPort = ticketPort;
    }

    /**
     * 签发一张终端票据（<strong>第 ① 段</strong>）。
     *
     * @param serverId 服务器标识
     * @return 票据与过期时间
     */
    public TerminalTicketView issueTicket(long serverId) {
        Server server = guard.requireServer(serverId);
        guard.requireCredentialConfigured(server);
        String operator = guard.operator();
        TerminalTicketPort.Ticket ticket = ticketPort.issue(
                server.tenantId(), serverId, operator, RedisTerminalTicketStore.DEFAULT_TTL);
        writeSupport.audit(serverId, ACTION_OPEN, true,
                "签发终端票据（60 秒一次性），操作人：" + operator);
        return new TerminalTicketView(ticket.value(), ticket.expiresAt());
    }

    /**
     * 校验并取用票据（<strong>第 ② 段，无登录态</strong>）。
     *
     * <p>⚠️ <strong>取用即删</strong>由 {@link TerminalTicketPort#consume(String)}
     * 的原子实现保证 —— 两个并发的 WS 连接只有一个能成功。
     *
     * <p>⚠️ <strong>三种不匹配都返回同一个 401</strong>：
     * 票据不存在 / 服务器不匹配 / 租户不匹配。
     * 分开报错会让攻击者能<strong>枚举</strong>「哪些 serverId 存在」
     * （与 M03 登录失败不区分「用户不存在」与「密码错」同源）。
     *
     * @param ticketValue WS 握手带来的票据
     * @param serverId    路径里的服务器标识
     * @return 服务器
     * @throws NexoraException 票据无效（401）
     */
    public Server consumeTicket(String ticketValue, long serverId) {
        TerminalTicketPort.Ticket ticket = ticketPort.consume(ticketValue)
                .orElseThrow(ServerTerminalService::invalidTicket);
        if (ticket.serverId() != serverId) {
            throw invalidTicket();
        }
        return serverRepository.findById(ticket.tenantId(), serverId)
                .orElseThrow(ServerTerminalService::invalidTicket);
    }

    /**
     * 构造一个「票据无效」异常（<strong>401</strong>）。
     *
     * @return 异常
     */
    private static NexoraException invalidTicket() {
        return new NexoraException(
                ServerErrorCode.SERVER_TERMINAL_TICKET_INVALID,
                "终端票据无效、已过期或已使用");
    }
}

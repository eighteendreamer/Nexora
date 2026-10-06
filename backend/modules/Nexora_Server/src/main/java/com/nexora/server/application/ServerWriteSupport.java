package com.nexora.server.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.server.domain.ServerErrorCode;
import com.nexora.server.domain.model.Server;
import com.nexora.server.domain.repository.ServerRepository;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * 服务器写操作的公共动作载体。
 *
 * <p><strong>为什么抽成一个类而不是继承</strong>（照抄 M08 的 {@code TaskWriteSupport}
 * 与 M09 的 {@code TestCaseWriteSupport}）：Java 单继承会让多个服务无法同时复用；
 * 而把这几段逻辑各写一遍必然分叉 —— 最典型的是
 * 「先持久化、再发事件、最后写审计」的<strong>顺序</strong>：
 * 反过来写会在乐观锁冲突时留下一条「说了但没发生」的审计记录。
 *
 * <h2>⚠️ 与 M09 的一处差异：<u>没有</u>变更记录</h2>
 * <p>M09 有 {@code test_case_change_log} 表（逐字段的变更历史），
 * <strong>M10 没有</strong> —— §20 的业务清单里没有「服务器的变更历史」。
 * 因此本类的 {@code persist} 比 M09 的少一步。
 *
 * <h2>⚠️ 顺序：持久化 → 发事件 → 写审计</h2>
 * <p>与 {@code 06-event-contract.md} §3.4 逐字一致。
 * <p><strong>例外</strong>：命令执行的顺序是
 * 「① 执行 → ② 写命令日志 → ③ 发事件 → ④ 写审计」——
 * 因为审计必须含<strong>退出码</strong>，而退出码来自 SSH 执行。
 */
@Component("serverWriteSupport")
public class ServerWriteSupport {

    /** 审计资源类型（本模块的审计资源名，与模块短名一致）。 */
    public static final String RESOURCE_TYPE = "server";

    private final ServerRepository serverRepository;
    private final AuditEventPublisher auditPublisher;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 构造。
     *
     * @param serverRepository 服务器仓储
     * @param auditPublisher  审计发布器
     * @param eventPublisher  领域事件发布器
     */
    public ServerWriteSupport(
            ServerRepository serverRepository,
            AuditEventPublisher auditPublisher,
            ApplicationEventPublisher eventPublisher) {
        this.serverRepository = serverRepository;
        this.auditPublisher = auditPublisher;
        this.eventPublisher = eventPublisher;
    }

    /**
     * 落库 + 发领域事件。
     *
     * <p><strong>顺序不可调换</strong>：先 {@code updateWithVersion} 再发事件。
     * 若先发事件，订阅方可能在数据还没落库时就收到了通知 ——
     * 于是它处理了一条<strong>不存在</strong>的服务器。
     *
     * @param server          服务器（其 {@code version} 是期望的旧版本）
     * @param expectedVersion 期望版本（加载时的值）
     * @param events          要发布的领域事件（可为 {@code null} 或空）
     * @return 落库后的服务器（{@code version} 已 +1）
     * @throws NexoraException 版本不匹配（409）
     */
    public Server persist(Server server, long expectedVersion, List<Object> events) {
        Server saved = serverRepository.updateWithVersion(server).orElseThrow(this::concurrent);
        publish(events);
        return saved;
    }

    /**
     * 发布领域事件（空列表直接跳过）。
     *
     * @param events 要发布的事件
     */
    public void publish(List<Object> events) {
        if (events != null && !events.isEmpty()) {
            CommandSupport.publish(eventPublisher, events);
        }
    }

    /**
     * 写一条审计。
     *
     * @param resourceId 资源标识（服务器的 id）
     * @param action     审计动作名（{@code 01-module-design.md} D9 的 20 项清单）
     * @param highRisk   是否高危
     * @param detail     明细（<strong>不得含凭据、命令全文等敏感值</strong>）
     */
    public void audit(long resourceId, String action, boolean highRisk, String detail) {
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, action, String.valueOf(resourceId), highRisk, detail);
    }

    /**
     * 校验乐观锁版本。
     *
     * <p>版本不匹配时<strong>带回服务端最新的版本号与状态</strong>：
     * 这两个值本就在手上（{@code server} 是刚加载出来的），
     * 给出去可以让前端就地更新重试，而不是只能整页重载。
     *
     * <h2>⚠️ 「缺少版本号」是 <strong>400</strong>，不是 409</h2>
     * <p>正常情况下 web 层已经先拦下了（query 参数必填、请求体带 {@code @NotNull}），
     * 这里是一道<strong>兜底</strong>：万一有调用方绕过 web 层传了 {@code null}，
     * 必须<strong>立刻失败</strong>，而不是拿 {@code null} 继续往下比版本。
     *
     * <p>⚠️ 为什么是 400 而不是 409：{@code 409} 的语义是「请求与目标资源的
     * <u>当前状态</u>冲突」，而缺参数时服务器<strong>还没有机会看资源状态</strong> ——
     * 它是「请求不完整」，属于客户端错误。这条规则由平台的
     * {@code GlobalExceptionHandler} 统一实现（缺必填参数 → 400），
     * <strong>M10 早期版本绕过了它</strong>（见 {@code docs/ROADMAP.md} TD-9）。
     *
     * @param server  服务器（服务端当前状态）
     * @param version 请求携带的版本
     * @throws NexoraException 缺少版本号（400）或版本不匹配（409，带最新版本号与状态）
     */
    public void requireVersion(Server server, Long version) {
        if (version == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "缺少版本号（乐观锁需要它）");
        }
        if (version != server.version()) {
            throw concurrent(server.version(), server.onlineStatus().name());
        }
    }

    /**
     * 校验乐观锁版本（<strong>不依赖聚合类型</strong>，供凭据 / 分组 / 标签复用）。
     *
     * <p>为什么需要这个重载：那三类聚合<strong>没有 {@code status} 概念</strong>
     * （只有凭据有，而它的状态名与服务器的不同）。把「版本 + 一个状态串」
     * 作为参数传进来，让<strong>版本递增与冲突判定的逻辑只有一处实现</strong>。
     *
     * @param version        请求携带的版本，可为 {@code null}（兜底报 400，见上一个重载）
     * @param currentVersion 服务端当前版本
     * @param currentStatus  服务端当前状态串（用于回给前端）
     * @throws NexoraException 缺少版本号（400）或版本不匹配（409，带最新版本号与状态）
     */
    public void requireVersion(Long version, long currentVersion, String currentStatus) {
        if (version == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "缺少版本号（乐观锁需要它）");
        }
        if (version != currentVersion) {
            throw concurrent(currentVersion, currentStatus);
        }
    }

    /**
     * 构造一个「并发冲突」异常（<strong>带回服务端当前值</strong>）。
     *
     * @return 异常（409）
     */
    public NexoraException concurrent() {
        return new NexoraException(
                ServerErrorCode.SERVER_VERSION_CONFLICT, "服务器已被他人修改，请刷新后重试");
    }

    /**
     * 构造一个「并发冲突」异常（带最新版本号与状态）。
     *
     * @param currentVersion 服务端当前版本
     * @param currentStatus  服务端当前状态
     * @return 异常（409）
     */
    public NexoraException concurrent(long currentVersion, String currentStatus) {
        return new NexoraException(
                ServerErrorCode.SERVER_VERSION_CONFLICT,
                "服务器已被他人修改，请刷新后重试",
                new ConflictSnapshot(currentVersion, currentStatus));
    }

    /**
     * 冲突时回给前端的快照。
     *
     * @param version 服务端当前版本
     * @param status  服务端当前在线状态
     */
    public record ConflictSnapshot(long version, String status) {
    }
}

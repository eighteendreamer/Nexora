package com.nexora.server.application;

import org.springframework.dao.DataAccessException;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.server.adapter.output.transport.HostMetrics;
import com.nexora.server.adapter.output.transport.ServerTransport;
import com.nexora.server.domain.ServerErrorCode;
import com.nexora.server.domain.event.ServerOnlineStatusChangedEvent;
import com.nexora.server.domain.model.OnlineStatus;
import com.nexora.server.domain.model.Server;
import com.nexora.server.domain.repository.ServerMetricSampleRepository;
import com.nexora.server.domain.repository.ServerPortRepository;
import com.nexora.server.domain.repository.ServerRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * 心跳任务（{@code 01-module-design.md} D7）：采集指标、刷新在线状态与 OS 信息。
 *
 * <h2>⚠️⚠️ 它是本模块<u>唯一</u>没有请求上下文的连接路径</h2>
 * <p>因此它<strong>不能</strong>用 {@code ServerAccessGuard}（那要 {@code TenantContext}）——
 * 它走 {@link ServerRepository#findHeartbeatBatch}（**跨租户**，
 * 那个方法的名字里带 {@code Heartbeat} 就是为了防止被误用）。
 *
 * <h2>⚠️ 采集频率 60s，且它<u>不是</u>一次请求</h2>
 * <p>{@code 00-scope} §2.4：指标的价值在于<strong>等间隔</strong>。
 * 因此<strong>不提供手动触发的端点</strong>（契约 §六）——
 * 那会让「谁在什么时候采的」变得模糊。
 *
 * <h2>⚠️ 本任务<u>不</u>写审计</h2>
 * <p>{@code 01-module-design.md} D9 的审计清单最后一行：
 * 「指标采集 ❌ —— 高频、无用户动作」。采集失败写<strong>应用日志</strong>，不进审计。
 * <p>若进了审计，100 台 × 每分钟会让审计表<strong>每天多 144,000 行</strong>，
 * 而它们不回答任何「谁做了什么」的问题。
 *
 * <h2>⚠️ 三个必须处理的边界</h2>
 * <ol>
 *   <li><strong>乐观锁冲突要让路</strong>：用户正在编辑这台服务器时，
 *       心跳的 {@code updateWithVersion} 会失败。心跳<strong>放弃本轮</strong>而不是重试 ——
 *       用户的编辑优先，而下一轮 60 秒后就到；</li>
 *   <li><strong>主机密钥变更要记 WARN</strong>：那是安全事件，
 *       不能混在普通的「连不上」里被 DEBUG 掉；</li>
 *   <li><strong>一轮要有上限</strong>：机器数很多时不能让一次调度跑几十分钟，
 *       否则下一轮会与之重叠。</li>
 * </ol>
 *
 * <h2>⚠️ {@code osInfo} 必须是<u>合法 JSON</u></h2>
 * <p>{@code server.os_info} 是 <strong>jsonb 列</strong>。
 * 直接写 {@code HostMetrics.osInfo()}（那是 {@code /etc/os-release} 的原文）
 * 会被 PostgreSQL <strong>静默拒绝</strong> —— 与 M04 的
 * 「jsonb 列用 varchar 写」是同一类事故。因此这里包装成对象。
 */
@Component("serverHeartbeatTask")
public class ServerHeartbeatTask {

    private static final Logger LOG = LoggerFactory.getLogger(ServerHeartbeatTask.class);

    /** 每批取多少台（游标分页）。 */
    private static final int BATCH_SIZE = 50;

    /** 一轮最多处理多少批（防一轮跑太久与下一轮重叠）。 */
    private static final int MAX_BATCHES = 40;

    private final ServerRepository serverRepository;
    private final ServerMetricSampleRepository metricRepository;
    private final ServerPortRepository portRepository;
    private final ServerConnectionFactory connectionFactory;
    private final ServerTransport transport;
    private final ServerWriteSupport writeSupport;
    private final JsonMapper jsonMapper;

    /**
     * 构造。
     *
     * @param serverRepository  服务器仓储（**跨租户批量取**）
     * @param metricRepository  指标样本仓储
     * @param portRepository    监听端口仓储
     * @param connectionFactory 连接参数装配
     * @param transport         传输端口
     * @param writeSupport      写操作载体（持久化 + 事件）
     * @param jsonMapper        JSON 编解码器（jsonb 列）
     */
    public ServerHeartbeatTask(
            ServerRepository serverRepository,
            ServerMetricSampleRepository metricRepository,
            ServerPortRepository portRepository,
            ServerConnectionFactory connectionFactory,
            ServerTransport transport,
            ServerWriteSupport writeSupport,
            JsonMapper jsonMapper) {
        this.serverRepository = serverRepository;
        this.metricRepository = metricRepository;
        this.portRepository = portRepository;
        this.connectionFactory = connectionFactory;
        this.transport = transport;
        this.writeSupport = writeSupport;
        this.jsonMapper = jsonMapper;
    }

    /**
     * 采集一轮（由调度器按 {@code nexora.server.heartbeat.interval-seconds} 触发）。
     *
     * <p>⚠️ 用 {@code fixedDelay} 而不是 {@code fixedRate}：
     * {@code fixedRate} 在上一轮未结束时<strong>会并发起下一轮</strong>，
     * 而「同一台机器被两个采集线程同时连」会让 {@code uk_metric_server_time} 冲突。
     *
     * <p>⚠️ 首次延迟 30 秒：让应用先完成启动（迁移、权限注册），
     * 否则第一次采集会与启动竞争。
     */
    @Scheduled(
            fixedDelayString = "${nexora.server.heartbeat.interval-seconds:60}000",
            initialDelayString = "30000")
    public void collectAll() {
        long cursor = 0L;
        int processed = 0;
        for (int batch = 0; batch < MAX_BATCHES; batch++) {
            List<Server> servers = serverRepository.findHeartbeatBatch(cursor, BATCH_SIZE);
            if (servers.isEmpty()) {
                break;
            }
            for (Server server : servers) {
                Long id = server.id();
                if (id != null) {
                    cursor = Math.max(cursor, id);
                }
                collectOne(server);
                processed++;
            }
        }
        if (processed > 0) {
            LOG.debug("心跳完成一轮，共处理 {} 台服务器", processed);
        }
    }

    /**
     * 采集一台服务器。
     *
     * @param server 服务器（**跨租户取出来的**，其 {@code tenantId} 是可信的）
     */
    private void collectOne(Server server) {
        if (!server.hasCredential()) {
            // 未配凭据的服务器**无法连接** —— 不产生失败噪声
            return;
        }
        try {
            HostMetrics metrics = transport.collectMetrics(connectionFactory.forServer(server));
            applySuccess(server, metrics);
        } catch (NexoraException ex) {
            // ⚠️ **只捕 NexoraException**（传输层把可预期的失败都归到它）。
            //    未预期的异常**不吞** —— 让它冒到调度器（会记 ERROR），
            //    因为那意味着有 bug，而「心跳静默跳过某些机器」是排查成本最高的形态。
            applyFailure(server, ex);
        }
    }

    /**
     * 采集成功：写指标与端口，再刷新服务器行。
     *
     * <p>⚠️ <strong>先写观测表</strong>：它们不参与乐观锁，
     * 而服务器行可能因用户正在编辑而更新失败 ——
     * 若顺序反过来，一次并发编辑会让<strong>这个 60 秒的样本白白丢掉</strong>。
     *
     * @param server  服务器
     * @param metrics 指标
     */
    private void applySuccess(Server server, HostMetrics metrics) {
        Long id = server.id();
        if (id == null) {
            return;
        }
        metricRepository.append(server.tenantId(), id, toSample(metrics));
        // ⚠️⚠️ **端口写入失败不能中断整轮采集**。
        //
        //    实测（2026-11-03）：端口协议解析出 `tcp6` ⇒ 违反库层
        //    `ck_server_port_protocol` ⇒ 抛 DataAccessException（**不是** NexoraException，
        //    所以 `collectOne` 的 catch 也拦不住）⇒ 冒到调度器 ⇒
        //    **本轮后面所有服务器都不再采集**，而且 `recordHeartbeat(true)` 也没执行
        //    ⇒ 该服务器永远停在 OFFLINE、指标表只有零星几行。
        //
        //    「端口清单」是**附加信息**：它的价值远低于「在线状态 + 指标」。
        //    一条脏端口不该让整台机器被判成离线，更不该让整轮心跳中断。
        try {
            portRepository.replaceForServer(server.tenantId(), id, toPorts(metrics));
        } catch (DataAccessException ex) {
            // ⚠️ 只捕**数据访问异常**（CHECK / 唯一键这类可预期的数据问题）。
            //    NPE 之类的编码缺陷**不吞** —— 让它冒出去，那是 bug。
            LOG.warn("端口清单写入失败（不影响在线状态与指标）：serverId={}，原因={}",
                    id, ex.getMessage());
        }

        List<Object> events = new ArrayList<>();
        OnlineStatus before = server.onlineStatus();
        server.recordHeartbeat(true, Instant.now());
        if (metrics.osInfo() != null) {
            server.updateOsInfo(toOsJson(metrics));
        }
        collectFlip(server, before, events);
        persistQuietly(server, events);
    }

    /**
     * 采集失败时是否该记 <strong>WARN</strong>（而不是 DEBUG）。
     *
     * <h2>为什么不一律 WARN</h2>
     *
     * <p>实测（2026-11-03）：e2e 库里积了 **106 台**带凭据但口令是假的夹具服务器，
     * 心跳每 60 秒对它们各试一次。若一律 WARN，就是 **106 条/分钟、15 万条/天**
     * 的噪声 —— 运维会把整个日志级别调高，于是**真正的告警也被淹掉**。
     *
     * <p>而「持续失败」本身没有新信息：它上一轮就失败了，状态已经是 OFFLINE。
     * 有价值的是<strong>翻转那一刻</strong>——「这台机器刚才还是好的，现在挂了」。
     *
     * <p>⚠️ {@code UNKNOWN} 也算翻转：新加的机器**第一次就失败**必须让人看见，
     * 否则「加了台服务器但一直连不上」会完全没有痕迹。
     *
     * @param before 采集前的在线状态
     * @return {@code true} 表示该记 WARN
     */
    static boolean shouldWarnOnFailure(OnlineStatus before) {
        return before != OnlineStatus.OFFLINE;
    }

    /**
     * 采集失败：只改在线状态（<strong>不写指标</strong> —— 采不到就是采不到）。
     *
     * <p>⚠️ <strong>采不到不写 0</strong>：写 0 会让「CPU 0%」与「没采到」
     * 在库里<strong>不可区分</strong>，而 M12 画出来的曲线会把
     * 「没采到」画成「<strong>CPU 空闲</strong>」。
     * <p>因此失败时<strong>连样本行都不写</strong> —— 曲线上的空白就是「没采到」。
     *
     * @param server 服务器
     * @param cause  失败原因，可为 {@code null}
     */
    private void applyFailure(Server server, NexoraException cause) {
        OnlineStatus before = server.onlineStatus();
        String reason = cause == null ? "UNKNOWN" : cause.getMessage();
        if (cause != null
                && cause.getErrorCode() == ServerErrorCode.SERVER_HOST_KEY_CHANGED) {
            // ⚠️ 安全事件 —— 必须让人看见，不能混在普通的「连不上」里
            LOG.warn("心跳检测到主机密钥变更，已拒绝连接：serverId={}，name={}",
                    server.id(), server.name().value());
        } else if (shouldWarnOnFailure(before)) {
            LOG.warn("心跳采集失败，服务器转为离线：serverId={}，name={}，原因={}",
                    server.id(), server.name().value(), reason);
        } else {
            LOG.debug("心跳采集失败：serverId={}，原因={}", server.id(), reason);
        }
        List<Object> events = new ArrayList<>();
        server.recordHeartbeat(false, Instant.now());
        collectFlip(server, before, events);
        persistQuietly(server, events);
    }

    /**
     * 落库并发事件（<strong>乐观锁冲突时放弃本轮</strong>）。
     *
     * <p>⚠️ 心跳<strong>不重试</strong>：用户的编辑优先，而下一轮 60 秒后就到。
     * 重试会让「用户正在填的表单」被心跳反复顶掉版本号。
     *
     * @param server 服务器
     * @param events 事件
     */
    private void persistQuietly(Server server, List<Object> events) {
        try {
            writeSupport.persist(server, server.version(), events);
        } catch (NexoraException ex) {
            if (ex.getErrorCode() == ServerErrorCode.SERVER_VERSION_CONFLICT) {
                LOG.debug("心跳与用户编辑冲突，本轮跳过：serverId={}", server.id());
                return;
            }
            throw ex;
        }
    }

    /**
     * 状态翻转时收集事件（<strong>不翻转则 0 个</strong>）。
     *
     * <p>⚠️ {@code 06-event-contract.md} §3.3：每次心跳都发会产生
     * 144,000 个事件/天（60s × 100 台），其中绝大多数是「还是 ONLINE」。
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
     * 指标 → 样本读模型。
     *
     * @param metrics 指标
     * @return 样本
     */
    private ServerMetricSampleRepository.MetricSampleView toSample(HostMetrics metrics) {
        return new ServerMetricSampleRepository.MetricSampleView(
                metrics.sampledAt(),
                metrics.cpuUsagePct(), metrics.load1(), metrics.load5(), metrics.load15(),
                metrics.memTotalKb(), metrics.memAvailableKb(),
                metrics.swapTotalKb(), metrics.swapFreeKb(),
                metrics.disks() == null ? null : jsonMapper.writeValueAsString(metrics.disks()),
                metrics.diskIo() == null
                        ? null
                        : jsonMapper.writeValueAsString(metrics.diskIo()),
                metrics.networks() == null ? null : jsonMapper.writeValueAsString(metrics.networks()),
                metrics.uptimeSeconds(),
                metrics.tcpEstablished(),
                metrics.procRunning(),
                metrics.procTotal());
    }

    /**
     * 指标 → 端口列表。
     *
     * <p>⚠️ {@code processName} 恒为 {@code null}：
     * 采集脚本用 {@code ss -H -ltn}，它<strong>不输出进程名</strong>
     * （那需要 {@code -p}，而要 root 权限）。给一个猜的名字比给 {@code null} 更坏。
     *
     * @param metrics 指标
     * @return 端口列表
     */
    private static List<ServerPortRepository.PortView> toPorts(HostMetrics metrics) {
        if (metrics.ports() == null) {
            return List.of();
        }
        return metrics.ports().stream()
                .map(port -> new ServerPortRepository.PortView(
                        port.port(), port.protocol(), port.bindAddress(), null))
                .toList();
    }

    /**
     * 把 OS 信息包装成<strong>合法 JSON</strong>（{@code os_info} 是 jsonb 列）。
     *
     * @param metrics 指标
     * @return JSON 字符串
     */
    private String toOsJson(HostMetrics metrics) {
        ObjectNode node = jsonMapper.createObjectNode();
        node.put("raw", metrics.osInfo());
        if (metrics.hostname() != null) {
            node.put("hostname", metrics.hostname());
        }
        if (metrics.uptimeSeconds() != null) {
            node.put("uptimeSeconds", metrics.uptimeSeconds());
        }
        ArrayNode ips = node.putArray("ips");
        if (metrics.ips() != null) {
            metrics.ips().forEach(ips::add);
        }
        return node.toString();
    }
}

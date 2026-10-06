package com.nexora.server.adapter.input.ws;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.server.adapter.output.transport.ServerTransport;
import com.nexora.server.adapter.output.transport.ShellSession;
import com.nexora.server.application.ServerConnectionFactory;
import com.nexora.server.application.ServerTerminalService;
import com.nexora.server.domain.model.Server;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.net.URI;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.AbstractWebSocketHandler;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * 在线终端的 WebSocket 处理器（{@code 04-api-contract.md} §四）。
 *
 * <h2>⚠️⚠️ 帧类型就是消息类型：binary = 终端数据，text = 控制消息</h2>
 * <p>WebSocket <strong>本来就区分</strong> {@code opcode 0x1}（text）与 {@code 0x2}（binary）。
 * 在 payload 里再加一层类型前缀等于<strong>把已有的能力重新实现一遍</strong>，
 * 且会让「终端输出恰好以某个字节开头」变成一个歧义。
 *
 * <p>⚠️ <strong>终端数据走 binary 而不是 JSON 字符串</strong>：
 * PTY 输出是<strong>字节流</strong>，一个 UTF-8 字符可能<strong>跨两个帧</strong>。
 * 若用 JSON 字符串承载，<strong>半个字符无法编码</strong>（JSON 字符串必须是合法 UTF-16）——
 * 那会导致<strong>中文输出偶发乱码</strong>，且只在特定分包下复现。
 *
 * <h2>⚠️ 不用 {@code @xterm/addon-attach}（读了它的源码）</h2>
 * <table border="1">
 *   <caption>它做不到的三件事</caption>
 *   <tr><th>事实</th><th>后果</th></tr>
 *   <tr><td>把收到的<strong>任何</strong>字符串直接写进终端</td><td>控制消息会被当成终端输出<strong>显示出来</strong></td></tr>
 *   <tr><td>{@code activate()} 里<strong>没有 {@code onResize}</strong></td><td>窗口变了远端 PTY 仍是旧列宽，{@code vim}/{@code top} 显示错乱</td></tr>
 *   <tr><td>它是<strong>纯字节管道</strong></td><td>没有地方放「消息类型」</td></tr>
 * </table>
 * <p>⚠️ <strong>这不是「自己写更好」，而是「那个库的能力边界不含我们要的功能」。</strong>
 *
 * <h2>⚠️ 三个必须处理的边界（都是「不做就会偶发」的那一类）</h2>
 * <ol>
 *   <li><strong>UTF-8 跨帧</strong>：因为走 binary 帧，这个问题<strong>不存在</strong>；</li>
 *   <li><strong>{@code resize} 在 PTY 就绪前到达</strong>：服务端<strong>缓存</strong>最后一次，
 *       {@code ready} 时应用。丢弃会让初始尺寸永远是默认值；</li>
 *   <li><strong>客户端断线时远端 shell 变孤儿</strong>：{@code onClose}
 *       <strong>先关 shell 再关 WS</strong>。反过来做会留下孤儿进程。</li>
 * </ol>
 *
 * <h2>⚠️ SSH 连接<u>不在</u>容器线程上做</h2>
 * <p>建立 SSH 会话要几秒。在 {@code afterConnectionEstablished} 里同步做会
 * <strong>占住 WS 容器线程</strong>，并发连接数一多就整体卡住。
 * 因此这里提交到独立线程池，连接期间到达的消息<strong>进缓冲</strong>，
 * {@code ready} 后一次性写入 —— 这也正好是「缓存 resize」的实现方式。
 */
@Component("serverTerminalWebSocketHandler")
public class ServerTerminalWebSocketHandler extends AbstractWebSocketHandler {

    private static final Logger LOG = LoggerFactory.getLogger(ServerTerminalWebSocketHandler.class);

    /** 路径前缀。 */
    private static final String PATH_PREFIX = "/ws/servers/";

    /** 路径后缀。 */
    private static final String PATH_SUFFIX = "/terminal";

    /** 连接建立阶段的缓冲上限（防「连接还没好就狂发数据」打满内存）。 */
    private static final int MAX_PENDING_BYTES = 64 * 1024;

    /** 空闲上限（{@code 00-scope} §2.4：30 分钟）。 */
    private static final Duration IDLE_LIMIT = ServerTransport.ShellOptions.DEFAULT_IDLE_LIMIT;

    private final ServerTerminalService terminalService;
    private final ServerConnectionFactory connectionFactory;
    private final ServerTransport transport;
    private final JsonMapper jsonMapper;

    /** 每个连接的状态。 */
    private final Map<String, TerminalContext> contexts = new ConcurrentHashMap<>();

    /** 建立 SSH 会话的线程池（**不能占用 WS 容器线程**）。 */
    private final ExecutorService opener = Executors.newCachedThreadPool(runnable -> {
        Thread thread = new Thread(runnable, "nexora-terminal-open");
        thread.setDaemon(true);
        // ⚠️ 用 execute() 而不是 submit()：submit() 会把异常吞进 Future，
        //    而**没人检查那个 Future** —— 那是一条静默的失败路径。
        //    execute() 让异常走到这里，至少留下一条日志。
        thread.setUncaughtExceptionHandler((failed, error) ->
                LOG.error("终端会话建立时出现未预期异常", error));
        return thread;
    });

    /** 空闲连接的回收器（{@code 00-scope} §2.4：30 分钟上限）。 */
    private final ScheduledExecutorService idleReaper = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "nexora-terminal-reaper");
        thread.setDaemon(true);
        return thread;
    });

    /**
     * 构造。
     *
     * @param terminalService   终端票据服务（校验票据）
     * @param connectionFactory 连接参数装配
     * @param transport         传输端口
     * @param jsonMapper        JSON 编解码器（控制消息）
     */
    public ServerTerminalWebSocketHandler(
            ServerTerminalService terminalService,
            ServerConnectionFactory connectionFactory,
            ServerTransport transport,
            JsonMapper jsonMapper) {
        this.terminalService = terminalService;
        this.connectionFactory = connectionFactory;
        this.transport = transport;
        this.jsonMapper = jsonMapper;
        // 每分钟扫一次；空闲上限是 30 分钟，扫描间隔远小于它即可
        idleReaper.scheduleWithFixedDelay(this::reapIdle, 1, 1, TimeUnit.MINUTES);
    }

    /**
     * 关闭线程池（应用停止时）。
     */
    @PreDestroy
    public void shutdown() {
        opener.shutdownNow();
        idleReaper.shutdownNow();
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        Long serverId = serverIdOf(session.getUri());
        String ticket = queryParam(session.getUri(), "ticket");
        if (serverId == null || ticket == null || ticket.isBlank()) {
            closeWithError(session, "SERVER_TERMINAL_TICKET_INVALID", "缺少服务器标识或票据");
            return;
        }
        TerminalContext context = new TerminalContext(serverId, ticket);
        contexts.put(session.getId(), context);
        opener.execute(() -> openShell(session, context));
    }

    @Override
    protected void handleBinaryMessage(WebSocketSession session, BinaryMessage message) {
        TerminalContext context = contexts.get(session.getId());
        if (context == null) {
            return;
        }
        context.write(toBytes(message.getPayload()));
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        TerminalContext context = contexts.get(session.getId());
        if (context == null) {
            return;
        }
        try {
            JsonNode node = jsonMapper.readTree(message.getPayload());
            String type = node.path("type").asString("");
            switch (type) {
                case "resize" -> context.resize(node.path("cols").asInt(0), node.path("rows").asInt(0));
                case "ping" -> sendText(session, "pong", null);
                default -> LOG.debug("忽略未知的终端控制消息：type={}", type);
            }
        } catch (JacksonException malformed) {
            // ⚠️ 只捕 JSON 解析失败（精确类型）—— 控制消息坏了不该断开终端
            LOG.debug("终端控制消息无法解析，已忽略：{}", malformed.getMessage());
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        TerminalContext context = contexts.remove(session.getId());
        if (context != null) {
            // ⚠️ 先关 shell —— 反过来会让远端留下孤儿进程
            context.close();
        }
    }

    // ────────────────────────────────────────────────────────────
    // 内部
    // ────────────────────────────────────────────────────────────

    /**
     * 校验票据并打开 shell（<strong>在独立线程上执行</strong>）。
     *
     * @param session WS 会话
     * @param context 连接状态
     */
    private void openShell(WebSocketSession session, TerminalContext context) {
        Server server;
        try {
            server = terminalService.consumeTicket(context.ticket, context.serverId);
        } catch (NexoraException ex) {
            closeWithError(session, "SERVER_TERMINAL_TICKET_INVALID", "票据无效、已过期或已使用");
            return;
        }
        ShellSession shell = null;
        try {
            shell = transport.openShell(
                    connectionFactory.forServer(server),
                    new ServerTransport.ShellOptions(
                            null, context.cols(), context.rows(), IDLE_LIMIT));
            context.attach(shell);
            shell.onOutput(bytes -> sendBinary(session, bytes));
            shell.onExit(code -> {
                sendText(session, "exit", Map.of("exitCode", code, "signal", ""));
                closeSessionQuietly(session);
            });
            sendText(session, "ready", Map.of(
                    "serverName", server.name().value(),
                    "cols", context.cols(),
                    "rows", context.rows(),
                    "shell", "/bin/bash"));
            // ⚠️ ready 之后把连接期间缓冲的输入与 resize 一次性应用
            context.flush();
        } catch (NexoraException ex) {
            closeShellQuietly(shell);
            closeWithError(session, "SERVER_UNREACHABLE", ex.getMessage());
        }
    }

    /**
     * 回收空闲连接。
     *
     * <p>⚠️ <strong>30 分钟是硬上限</strong>（{@code 00-scope} §2.4）——
     * 一个被遗忘的终端会一直占着一条已认证的 SSH 会话。
     */
    private void reapIdle() {
        Instant deadline = Instant.now().minus(IDLE_LIMIT);
        contexts.forEach((id, context) -> {
            if (context.lastActivity.isBefore(deadline)) {
                LOG.info("终端空闲超过上限，主动断开：sessionId={}", id);
                context.close();
                contexts.remove(id);
            }
        });
    }

    /**
     * 从 URI 路径里取服务器标识。
     *
     * @param uri 请求 URI
     * @return 服务器标识；路径不匹配时返回 {@code null}
     */
    private static Long serverIdOf(URI uri) {
        if (uri == null) {
            return null;
        }
        String path = uri.getPath();
        if (path == null || !path.startsWith(PATH_PREFIX) || !path.endsWith(PATH_SUFFIX)) {
            return null;
        }
        String middle = path.substring(PATH_PREFIX.length(), path.length() - PATH_SUFFIX.length());
        try {
            return Long.valueOf(middle);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /**
     * 取 query 参数（<strong>不用 {@code UriComponentsBuilder} 的模板展开</strong>，
     * 因为它会把 {@code +} 变成空格，而票据是 URL-safe Base64）。
     *
     * @param uri  URI
     * @param name 参数名
     * @return 值；不存在时返回 {@code null}
     */
    private static String queryParam(URI uri, String name) {
        if (uri == null || uri.getRawQuery() == null) {
            return null;
        }
        for (String pair : uri.getRawQuery().split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0 && name.equals(pair.substring(0, eq))) {
                return pair.substring(eq + 1);
            }
        }
        return null;
    }

    /**
     * 发一个 binary 帧。
     *
     * @param session WS 会话
     * @param bytes   字节
     */
    private static void sendBinary(WebSocketSession session, byte[] bytes) {
        try {
            if (session.isOpen()) {
                session.sendMessage(new BinaryMessage(bytes));
            }
        } catch (IOException ex) {
            LOG.debug("终端输出发送失败（连接可能已关闭）：{}", ex.getMessage());
        }
    }

    /**
     * 发一个控制消息（text 帧）。
     *
     * <p>⚠️ <strong>用注入的 {@code JsonMapper}</strong> 而不是每次
     * {@code JsonMapper.builder().build()} —— 后者会<strong>每次新建一个编解码器</strong>，
     * 而它内部持有缓存与工厂，重复构造是纯浪费。
     *
     * @param session WS 会话
     * @param type    类型
     * @param payload 载荷，可为 {@code null}
     */
    private void sendText(WebSocketSession session, String type, Map<String, Object> payload) {
        try {
            if (!session.isOpen()) {
                return;
            }
            ObjectNode node = jsonMapper.createObjectNode();
            node.put("type", type);
            if (payload != null) {
                payload.forEach((key, value) -> {
                    if (value instanceof Integer number) {
                        node.put(key, number.intValue());
                    } else {
                        node.put(key, String.valueOf(value));
                    }
                });
            }
            session.sendMessage(new TextMessage(node.toString()));
        } catch (IOException ex) {
            LOG.debug("终端控制消息发送失败（连接可能已关闭）：{}", ex.getMessage());
        }
    }

    /**
     * 发一个 {@code error} 帧并关闭。
     *
     * @param session WS 会话
     * @param code    错误码
     * @param message 说明
     */
    private void closeWithError(WebSocketSession session, String code, String message) {
        sendText(session, "error", Map.of("code", code, "message", message == null ? "" : message));
        closeSessionQuietly(session);
    }

    /**
     * 安静地关闭 shell。
     *
     * <p>⚠️ <strong>不需要 try/catch</strong>：{@link ShellSession#close()} 是
     * {@code AutoCloseable} 的<strong>收窄重写</strong>（声明不抛任何异常），
     * 因此这里直接调用即可 —— 而 {@code closeQuietly(AutoCloseable)} 那种写法
     * 必须捕 {@code Exception}，正好撞上仓库 Checkstyle 的 {@code IllegalCatch}
     * （{@code Exception} / {@code Throwable} / {@code RuntimeException} 一律禁止）。
     * <p><strong>「能不能不捕」是由类型决定的，不是由风格决定的。</strong>
     *
     * @param shell shell 会话，可为 {@code null}
     */
    private static void closeShellQuietly(ShellSession shell) {
        if (shell != null) {
            shell.close();
        }
    }

    /**
     * 安静地关闭 WS 会话（关闭一个已关闭的会话不是错误）。
     *
     * @param session WS 会话，可为 {@code null}
     */
    private static void closeSessionQuietly(WebSocketSession session) {
        if (session == null) {
            return;
        }
        try {
            session.close();
        } catch (IOException ignored) {
            LOG.debug("关闭 WS 会话失败（忽略）：{}", ignored.getMessage());
        }
    }

    /**
     * 把 {@link ByteBuffer} 转成字节数组。
     *
     * @param buffer 缓冲
     * @return 字节数组
     */
    private static byte[] toBytes(ByteBuffer buffer) {
        byte[] bytes = new byte[buffer.remaining()];
        buffer.get(bytes);
        return bytes;
    }

    /**
     * 一个终端连接的状态。
     *
     * <h2>⚠️ 所有可变状态都在这个对象里，并<b>统一加锁</b></h2>
     * <p>消息处理（容器线程）与 shell 建立（opener 线程）会<b>并发</b>访问它。
     * 把状态收进一个对象并让<b>每个方法都 synchronized</b>，
     * 比在处理器里零散地加锁更不容易漏。
     */
    private static final class TerminalContext {

        private final long serverId;
        private final String ticket;

        /** 连接期间的输入缓冲（{@code ready} 之前到达的）。 */
        private final List<byte[]> pending = new ArrayList<>();

        private int pendingBytes;
        private int cols = 120;
        private int rows = 30;
        private ShellSession shell;
        private boolean closed;
        private volatile Instant lastActivity = Instant.now();

        /**
         * 构造。
         *
         * @param serverId 服务器标识
         * @param ticket   票据
         */
        TerminalContext(long serverId, String ticket) {
            this.serverId = serverId;
            this.ticket = ticket;
        }

        /**
         * 取当前列数。
         *
         * @return 列数
         */
        synchronized int cols() {
            return cols;
        }

        /**
         * 取当前行数。
         *
         * @return 行数
         */
        synchronized int rows() {
            return rows;
        }

        /**
         * 记录 PTY 尺寸（{@code ready} 之前只缓存）。
         *
         * @param newCols 列数
         * @param newRows 行数
         */
        synchronized void resize(int newCols, int newRows) {
            if (newCols > 0) {
                cols = newCols;
            }
            if (newRows > 0) {
                rows = newRows;
            }
            if (shell != null && !closed) {
                shell.resize(cols, rows);
            }
            lastActivity = Instant.now();
        }

        /**
         * 绑定已建立的 shell 并应用缓存的尺寸。
         *
         * @param session shell 会话
         */
        synchronized void attach(ShellSession session) {
            this.shell = session;
            if (!closed) {
                session.resize(cols, rows);
            }
        }

        /**
         * 写入用户输入（{@code ready} 之前进缓冲）。
         *
         * @param data 字节
         */
        synchronized void write(byte[] data) {
            lastActivity = Instant.now();
            if (closed) {
                return;
            }
            if (shell == null) {
                // ⚠️ 缓冲而不是丢弃 —— 丢弃会让「连上后立刻敲的第一个字符」消失
                if (pendingBytes + data.length <= MAX_PENDING_BYTES) {
                    pending.add(data);
                    pendingBytes += data.length;
                }
                return;
            }
            shell.write(data);
        }

        /**
         * 把连接期间缓冲的输入一次性写入。
         */
        synchronized void flush() {
            if (shell == null || closed) {
                return;
            }
            for (byte[] buffered : pending) {
                shell.write(buffered);
            }
            pending.clear();
            pendingBytes = 0;
        }

        /**
         * 关闭（<strong>先关 shell</strong>）。
         */
        synchronized void close() {
            closed = true;
            pending.clear();
            pendingBytes = 0;
            if (shell != null) {
                shell.close();
                shell = null;
            }
        }
    }
}

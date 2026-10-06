package com.nexora.server.adapter.input.ws;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/**
 * 在线终端的 WebSocket 注册（{@code 04-api-contract.md} §1 的 W1）。
 *
 * <h2>⚠️ 路径里有 {@code {serverId}}，但处理器<u>不</u>用路径变量注入</h2>
 * <p>Spring 的 WS 注册支持 {@code {serverId}} 占位，但把值交给处理器需要
 * 自己解析 {@code session.getUri()}（{@code WebSocketHandler} 拿不到
 * {@code @PathVariable}）。因此这里保留占位<strong>只为让路径形状与契约一致</strong>，
 * 值的解析在 {@code ServerTerminalWebSocketHandler} 里做。
 *
 * <h2>⚠️ 刻意<u>不</u>设置 {@code setAllowedOrigins}</h2>
 * <p>不设置时 Spring 的默认是<strong>只允许同源</strong>。
 *
 * <p>这与前端的开发方式一致：{@code vite.config.ts} 把 {@code /api} 代理到后端
 * （注释原文：「开发期通过 proxy 把 /api 转发到后端，<strong>避免跨域与额外的 CORS 配置</strong>」），
 * 因此前端与后端在浏览器看来<strong>同源</strong>，{@code /ws} 走同一条代理即可。
 *
 * <p>⚠️ <strong>放开为 {@code *} 才是需要理由的那一方</strong>：
 * 那会让任意站点能发起 WS 握手。虽然本端点的鉴权是<strong>一次性票据</strong>
 * （不是 Cookie，因此不构成经典的 CSWSH），但「默认收紧、放宽要显式」
 * 是 {@code 00-scope.md} §2.3 的同一判据。
 *
 * <p>⚠️ 若将来前端改为独立域名部署，<strong>要加的是这个配置</strong>，
 * 而不是把票据校验去掉 —— 后者会让「一次性的窗口」变成「无限期」。
 */
@Configuration(value = "serverWebSocketConfiguration", proxyBeanMethods = false)
@EnableWebSocket
public class ServerWebSocketConfiguration implements WebSocketConfigurer {

    /** 终端路径（与 {@code 04-api-contract.md} §1 的 W1 逐字一致）。 */
    static final String TERMINAL_PATH = "/ws/servers/{serverId}/terminal";

    private final ServerTerminalWebSocketHandler terminalHandler;

    /**
     * 构造。
     *
     * @param terminalHandler 终端处理器
     */
    public ServerWebSocketConfiguration(ServerTerminalWebSocketHandler terminalHandler) {
        this.terminalHandler = terminalHandler;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(terminalHandler, TERMINAL_PATH);
    }
}

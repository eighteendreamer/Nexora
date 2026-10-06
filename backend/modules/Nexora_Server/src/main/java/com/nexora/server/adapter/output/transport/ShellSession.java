package com.nexora.server.adapter.output.transport;

import java.util.function.Consumer;

/**
 * 一个交互式 shell 会话（在线终端用）。
 *
 * <h2>⚠️ 终端数据是<u>字节流</u>，不是字符串</h2>
 * <p>PTY 的输出是<strong>字节</strong>，一个 UTF-8 字符可能<strong>跨两次回调</strong>。
 * 若本接口用 {@code String}，实现方就不得不<strong>自己拼半个字符</strong> ——
 * 而那是一个容易写错、且只在特定分包下复现的活。
 *
 * <p>因此：{@link #onOutput(Consumer)} 收 {@code byte[]}，
 * 而 WebSocket 层用<strong>二进制帧</strong>原样转发
 * （{@code 04-api-contract.md} §4.2：binary = 终端数据，text = 控制消息）。
 *
 * <h2>⚠️ 关闭顺序：<u>先关 shell，再关 WS</u></h2>
 * <p>反过来会让远端留下<strong>孤儿进程</strong>。
 *
 * <h2>⚠️ 它 <u>extends</u> {@link AutoCloseable}</h2>
 * <p>与 {@link SftpSession} 同源：持有 PTY 通道的对象必须能在
 * {@code try-with-resources} 里用，否则「漏写 finally」会留下孤儿 shell。
 */
public interface ShellSession extends AutoCloseable {

    /**
     * 注册输出回调（服务端 → 客户端）。
     *
     * <p>⚠️ 回调<strong>可能被多个线程调用</strong>，
     * 实现方需要保证顺序（否则终端输出会乱序）。
     *
     * @param consumer 消费字节数组的回调
     */
    void onOutput(Consumer<byte[]> consumer);

    /**
     * 注册退出回调。
     *
     * @param consumer 退出时收到退出码
     */
    void onExit(Consumer<Integer> consumer);

    /**
     * 写入用户输入。
     *
     * @param data 字节（**已由 WS 层从二进制帧取出**）
     */
    void write(byte[] data);

    /**
     * 改变 PTY 尺寸。
     *
     * <p>⚠️ 浏览器窗口变化时<strong>必须</strong>调用它 ——
     * 否则远端 PTY 仍是旧的列宽，而 {@code vim} / {@code top} 的显示会错乱。
     *
     * @param cols 列数
     * @param rows 行数
     */
    void resize(int cols, int rows);

    /**
     * 关闭会话（<strong>先于 WebSocket 关闭</strong>）。
     */
    void close();

    /**
     * 是否仍开着。
     *
     * @return {@code true} 表示会话仍可用
     */
    boolean isOpen();
}

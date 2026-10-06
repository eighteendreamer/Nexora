package com.nexora.server.adapter.output.transport;

import java.time.Duration;

/**
 * 一次命令执行的请求（{@code 01-module-design.md} D5 的五项约束）。
 *
 * <h2>⚠️ 超时与输出上限<u>必须有硬上限</u></h2>
 * <p>§40 明列「所有命令必须：权限验证 / 审计 / 超时 / 输出限制 / 危险命令拦截」。
 * <p>其中后两项<strong>不是可选优化</strong>：
 * 一条 {@code yes} 或 {@code cat /dev/urandom} 会在<strong>几秒内打满平台内存</strong>。
 *
 * <table border="1">
 *   <caption>默认值与硬上限（{@code 00-scope.md} §2.4）</caption>
 *   <tr><th>项</th><th>默认</th><th>硬上限</th></tr>
 *   <tr><td>超时</td><td>30s</td><td><strong>600s</strong></td></tr>
 *   <tr><td>输出字节</td><td>256 KiB</td><td><strong>4 MiB</strong></td></tr>
 * </table>
 *
 * <p>⚠️ <strong>「硬上限」的意义</strong>：配置项<strong>可以被调大</strong>，
 * 但<strong>不能被调成无限</strong> —— 上限不是技术限制，
 * 是「<strong>这种用法本身就不对</strong>」的表达。
 *
 * @param command        命令文本（**调用方已完成危险命令判定**）
 * @param timeout        超时
 * @param maxOutputBytes 输出上限
 */
public record CommandRequest(String command, Duration timeout, int maxOutputBytes) {

    /** 默认超时。 */
    public static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(30);

    /** 超时的硬上限。 */
    public static final Duration MAX_TIMEOUT = Duration.ofSeconds(600);

    /** 默认输出上限（256 KiB）。 */
    public static final int DEFAULT_MAX_OUTPUT = 256 * 1024;

    /** 输出上限的硬上限（4 MiB）。 */
    public static final int MAX_OUTPUT_LIMIT = 4 * 1024 * 1024;

    /**
     * 紧凑构造器：补默认值并<strong>夹紧到硬上限</strong>。
     *
     * <p>⚠️ <strong>夹紧而不是拒绝</strong>：配置项被写成一个过大的值时，
     * 夹紧让系统仍然可用（只是不如配置者预期），
     * 而拒绝会让<strong>整个功能不可用</strong>。
     * 两者都不理想，但夹紧的失败方向更安全。
     *
     * @param command        命令
     * @param timeout        超时
     * @param maxOutputBytes 输出上限
     */
    public CommandRequest {
        if (timeout == null || timeout.isZero() || timeout.isNegative()) {
            timeout = DEFAULT_TIMEOUT;
        } else if (timeout.compareTo(MAX_TIMEOUT) > 0) {
            timeout = MAX_TIMEOUT;
        }
        if (maxOutputBytes <= 0) {
            maxOutputBytes = DEFAULT_MAX_OUTPUT;
        } else if (maxOutputBytes > MAX_OUTPUT_LIMIT) {
            maxOutputBytes = MAX_OUTPUT_LIMIT;
        }
    }

    /**
     * 用默认超时与输出上限构造。
     *
     * @param command 命令
     * @return 请求
     */
    public static CommandRequest of(String command) {
        return new CommandRequest(command, DEFAULT_TIMEOUT, DEFAULT_MAX_OUTPUT);
    }
}

package com.nexora.server.api;

/**
 * 一次命令执行的结果（<strong>M10 的对外执行契约</strong>）。
 *
 * <h2>⚠️ 它是「执行结果」而不是「服务器的信息」</h2>
 * <p>与 {@link ServerSnapshot} 的取舍**同源**：
 * <strong>跨模块给「能做某件事的能力」，而不是给「做那件事的原料」</strong>。
 * <p>因此本记录<strong>不含</strong>：主机地址 / 端口 / 用户 / 凭据 / 命令原文。
 * 它只说「你让我执行的那条命令，结果是这个」。
 *
 * <h2>⚠️ {@code stdout} / {@code stderr} <u>原样返回，不脱敏</u></h2>
 * <p>与 M10 的 Web 层同一取舍（{@code 04-api-contract.md} §2.7）：
 * <strong>「日志里不留」与「不还给本人」是两件事</strong> ——
 * 审计与命令日志只存 SHA-256 + 脱敏摘要，而调用方拿到的输出是原样的。
 * <p>⚠️ 对 M11 而言这条尤其重要：**它要解析 `stdout`**
 * （`docker ps` 的输出就是资源清单）。脱敏会让解析失败。
 *
 * @param exitCode  退出码
 * @param stdout    标准输出（原样）
 * @param stderr    标准错误（原样）
 * @param truncated 输出是否被截断（超过调用方给的上限）
 */
public record CommandOutcome(int exitCode, String stdout, String stderr, boolean truncated) {

    /**
     * 命令是否成功。
     *
     * <p>⚠️ 与 {@code CommandResult.succeeded()} 同源（退出码为 0）——
     * <strong>只有一处实现</strong>。
     *
     * @return {@code true} 表示退出码为 0
     */
    public boolean succeeded() {
        return exitCode == 0;
    }
}

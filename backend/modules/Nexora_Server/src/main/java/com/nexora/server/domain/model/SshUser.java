package com.nexora.server.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.server.domain.ServerErrorCode;

/**
 * SSH 登录用户名。
 *
 * <p>依据 {@code 02-domain-model.md} §5.1 与 D4。
 *
 * <h2>⚠️ D4：「不以 {@code -} 开头」是<u>防参数注入</u></h2>
 * <p>SSH 的用户名会出现在命令行参数里（{@code ssh user@host}）。
 * 若用户名是 {@code -oProxyCommand=...}，某些实现会<strong>把它当成选项</strong>。
 *
 * <p><strong>两条防线</strong>：
 * <ol>
 *   <li><strong>本值对象</strong>（{@code -} 开头即拒）——
 *       <strong>不依赖实现</strong>的那一条；</li>
 *   <li>传输层（MINA SSHD 是<strong>编程式 API</strong>，不拼命令行）——
 *       即「当前实现恰好安全」。</li>
 * </ol>
 * <p>为什么要两条：第 2 条是<strong>当前实现的性质</strong>，
 * 而第 1 条<strong>若将来换成拼命令行的实现，仍然成立</strong>。
 *
 * <p>库层同源：{@code ck_server_ssh_user_no_dash_prefix}。
 * 与「凭据密文前缀」同一类 —— <strong>库层是唯一不依赖应用代码正确性的防线</strong>。
 *
 * @param value 用户名
 */
public record SshUser(String value) {

    /** 最长 64 字符。 */
    private static final int MAX_LENGTH = 64;

    /**
     * 构造并校验。
     *
     * @param value 用户名
     * @throws NexoraException 为空 / 过长 / 以 - 开头 / 含控制字符
     */
    public SshUser {
        if (value == null || value.isBlank()) {
            throw new NexoraException(ServerErrorCode.SERVER_SSH_USER_INVALID, "SSH 用户名不能为空");
        }
        String trimmed = value.trim();
        if (trimmed.length() > MAX_LENGTH) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_SSH_USER_INVALID,
                    "SSH 用户名不能超过 " + MAX_LENGTH + " 个字符");
        }
        if (trimmed.charAt(0) == '-') {
            // ⚠️ 见类注释 D4：这不是「风格问题」，是参数注入
            throw new NexoraException(
                    ServerErrorCode.SERVER_SSH_USER_INVALID,
                    "SSH 用户名不得以 - 开头（会被解析为命令选项）");
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            // 控制字符与空白：前者会截断日志，后者会拆开参数
            if (ch < 0x20 || ch == 0x7F || Character.isWhitespace(ch)) {
                throw new NexoraException(
                        ServerErrorCode.SERVER_SSH_USER_INVALID,
                        "SSH 用户名不得包含空白或控制字符");
            }
        }
        value = trimmed;
    }

    @Override
    public String toString() {
        return value;
    }
}

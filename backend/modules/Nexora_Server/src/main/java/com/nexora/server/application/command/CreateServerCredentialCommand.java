package com.nexora.server.application.command;

import com.nexora.server.domain.model.CredentialType;

/**
 * 新建服务器凭据的命令（对应 {@code POST /api/v1/server-credentials}）。
 *
 * <h2>⚠️ {@code plaintext} 是<u>用户输入</u>，不是存储形态</h2>
 * <p>它只在本命令对象里存在<strong>一次</strong>：
 * 服务拿到后<strong>立刻加密</strong>，之后<strong>丢弃</strong>。
 * <p>三条纪律（{@code 00-scope.md} §2.2）：
 * <ul>
 *   <li><strong>不写日志</strong>：命令对象的 {@code toString} 会带上它，
 *       因此<strong>绝不要把本对象拼进日志</strong>；</li>
 *   <li><strong>不进响应</strong>：响应 DTO 里没有承载明文的字段；</li>
 *   <li><strong>不进审计</strong>：审计载荷只有标识与类型。</li>
 * </ul>
 *
 * <h2>⚠️ {@code publicKey} 对 {@code SSH_KEY} <u>必填</u></h2>
 * <p>库层的 {@code ck_server_credential_fingerprint_by_type} 要求
 * {@code SSH_KEY} <strong>必须有</strong>指纹、{@code PASSWORD} <strong>必须没有</strong>。
 * <p>指纹从<strong>公钥</strong>算（不是从私钥）——
 * 因为 OpenSSH 的指纹定义就是「公钥 blob 的 SHA-256」。
 *
 * <p>⚠️ <strong>登记为待办</strong>：让用户只传私钥、由服务端推导公钥
 * （MINA SSHD 的 {@code KeyPairResourceParser} 能做），
 * 可以省掉用户粘贴公钥这一步。第一版<strong>不做</strong> ——
 * 它需要新增一个端口方法，而「要求用户同时提供公钥」是**可用但不便**的，
 * 不是**不可用**的。
 *
 * @param name       名称（租户内唯一）
 * @param type       类型
 * @param plaintext  明文（私钥 PEM 或密码）
 * @param publicKey  公钥行（{@code SSH_KEY} 必填；{@code PASSWORD} 必须为 {@code null}）
 */
public record CreateServerCredentialCommand(
        String name,
        CredentialType type,
        String plaintext,
        String publicKey) {
}

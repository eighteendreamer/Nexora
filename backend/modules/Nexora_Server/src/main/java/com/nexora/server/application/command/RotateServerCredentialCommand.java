package com.nexora.server.application.command;

/**
 * 轮换服务器凭据的命令（对应 {@code POST /api/v1/server-credentials/{id}/rotate}）。
 *
 * <h2>⚠️ 轮换后引用它的服务器会被打回 {@code UNKNOWN}</h2>
 * <p>见 {@code 02-domain-model.md} §3.4：
 * 「未知」与「否」是两个不同的答案 —— 换了密码之后<strong>还没试过</strong>，
 * 因此状态是未知，而不是「离线」。
 *
 * <h2>⚠️ 轮换必须<u>逐出连接池</u></h2>
 * <p>否则「改了密码之后一直认证失败，直到 5 分钟后空闲回收」——
 * 而<strong>用户会以为新密码错了</strong>。
 * 这是 {@code 01-module-design.md} D2「池的失效必须显式」的落点。
 *
 * @param credentialId 凭据标识
 * @param version      乐观锁版本
 * @param plaintext    新的明文（私钥 PEM 或密码）
 * @param publicKey    新的公钥行（{@code SSH_KEY} 必填）
 */
public record RotateServerCredentialCommand(
        long credentialId,
        Long version,
        String plaintext,
        String publicKey) {
}

package com.nexora.server.application.command;

/**
 * 退役服务器凭据的命令（对应 {@code POST /api/v1/server-credentials/{id}/retire}）。
 *
 * <h2>⚠️ 不可逆</h2>
 * <p>没有「取消退役」（{@code 02-domain-model.md} §3.3）：
 * 「重新启用一个退役凭据」的正确做法是<strong>新建一个凭据</strong>，
 * 因为退役通常伴随「这个密钥可能已泄漏」的判断。
 *
 * <h2>⚠️ 有引用时会被拒</h2>
 * <p>若允许「有引用时退役」，那些服务器会在<strong>下一次连接时失败</strong> ——
 * 而失败发生在<strong>心跳任务里</strong>（后台、无人看着），
 * 表现为「服务器莫名变成 {@code OFFLINE}」，
 * 用户<strong>不会联想到是自己退役了凭据</strong>。
 * <p>因此服务在退役前<strong>先查引用</strong>，
 * 有引用时抛 {@code SERVER_CREDENTIAL_IN_USE}，且<strong>列出服务器名</strong>。
 *
 * <h2>⚠️ 必须二次确认</h2>
 * <p>它是高危且不可逆的 —— 与 M08 / M09 同一形态（{@code 428}）。
 *
 * @param credentialId 凭据标识
 * @param version      乐观锁版本
 * @param confirmed    是否已二次确认（必须为 {@code true}）
 */
public record RetireServerCredentialCommand(
        long credentialId,
        Long version,
        Boolean confirmed) {
}

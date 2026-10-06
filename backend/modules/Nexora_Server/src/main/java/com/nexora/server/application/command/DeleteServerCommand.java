package com.nexora.server.application.command;

/**
 * 删除服务器的命令（对应 {@code DELETE /api/v1/servers/{serverId}?confirmed=}）。
 *
 * <h2>⚠️ 是软删除</h2>
 * <p>{@code deleted_at} 置位，行<strong>不物理删除</strong> ——
 * 审计里引用了它，而「审计指向一条不存在的服务器」会让追责断链。
 *
 * <h2>⚠️ {@code PROD} 环境必须二次确认</h2>
 * <p>{@code 02-domain-model.md} §2.2 的不变式 #5：
 * 「{@code PROD} 环境的服务器<strong>删除需要二次确认</strong>」。
 * <p>它比 M09 的删除更严：M09 是「归档用例」，
 * 而这里是从平台移除一台<strong>生产机</strong>。
 *
 * <h2>⚠️ 前端确认框<u>不是</u>安全边界</h2>
 * <p>{@code confirmed} 必须在<strong>服务端</strong>再判一次 ——
 * 前端可以绕过，而绕过之后**不会有任何报错**。
 *
 * @param serverId  服务器标识
 * @param version   乐观锁版本
 * @param confirmed 是否已二次确认
 */
public record DeleteServerCommand(
        long serverId,
        Long version,
        Boolean confirmed) {
}

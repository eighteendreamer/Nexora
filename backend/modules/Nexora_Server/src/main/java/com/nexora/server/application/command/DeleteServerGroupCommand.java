package com.nexora.server.application.command;

/**
 * 删除服务器分组的命令（对应 {@code DELETE /api/v1/server-groups/{id}?confirmed=}）。
 *
 * <h2>⚠️ 是<u>物理删除</u></h2>
 * <p>分组不是业务实体 —— 删了就是删了（与服务器 / 凭据的软删除不同）。
 * <p>但<strong>组内有服务器时会被拒</strong>（{@code SERVER_GROUP_NOT_EMPTY}）：
 * 若允许，那些服务器的 {@code group_id} 会变成悬空引用 ——
 * 而库层的外键（{@code ON DELETE NO ACTION}）**会拦住它**，
 * 只是报错是「外键约束冲突」，对用户不可读。
 * <p>因此服务<strong>先查组内服务器</strong>，有则抛出<strong>列出名字</strong>的可读错误。
 *
 * @param groupId   分组标识
 * @param version   乐观锁版本
 * @param confirmed 是否已二次确认
 */
public record DeleteServerGroupCommand(
        long groupId,
        Long version,
        Boolean confirmed) {
}

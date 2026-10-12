package com.nexora.monitor.application.command;

import com.nexora.monitor.domain.model.ProbeKind;

/**
 * 新建 / 修改探测项的命令。
 *
 * <h2>⚠️⚠️ {@code enabled} 用<u>装箱类型</u> —— {@code null} 是「不改」，不是「停用」</h2>
 * <p>{@code MEMORY.md} 2.14：<strong>「缺失」与「某个合法值」无法区分的类型必须用装箱类型</strong>。
 * 用 {@code boolean} 会让「PATCH 不带 {@code enabled}」被读成 {@code false}
 * → <strong>编辑一次探测项就把它停用了</strong>，而<strong>没有人动过那个开关</strong>。
 *
 * <h2>⚠️ {@code kind} 只在新建时有意义</h2>
 * <p>{@code Probe} 的 {@code kind} <strong>不可变</strong>（目标字符串的形状由它决定）——
 * 更新时传它会被忽略，而不是「改掉类型」（见 {@code Probe} 的类注释）。
 *
 * @param serverId         归属服务器（可为 {@code null}，仅 HTTP 允许）
 * @param kind             探测类型（<strong>仅新建</strong>）
 * @param target           目标字符串
 * @param intervalSeconds  探测间隔（秒）
 * @param timeoutMillis    单次超时（毫秒）
 * @param failureThreshold 连续失败阈值
 * @param enabled          是否启用；⚠️ <strong>{@code null} = 不改</strong>
 * @param version          乐观锁版本；⚠️ <strong>更新时必填</strong>（由 DTO 的 {@code @NotNull}
 *                         保证「没给」是 400，而不是让服务去猜一个版本）
 * @param confirmed        二次确认（⚠️ 它让平台出站请求用户给的地址）
 */
public record SaveProbeCommand(
        Long serverId,
        ProbeKind kind,
        String target,
        int intervalSeconds,
        int timeoutMillis,
        int failureThreshold,
        Boolean enabled,
        Long version,
        Boolean confirmed) {
}

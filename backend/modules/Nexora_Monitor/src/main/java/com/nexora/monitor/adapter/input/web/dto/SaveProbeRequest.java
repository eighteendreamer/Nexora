package com.nexora.monitor.adapter.input.web.dto;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.monitor.application.command.SaveProbeCommand;
import com.nexora.monitor.domain.MonitorErrorCode;
import com.nexora.monitor.domain.model.ProbeKind;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.Locale;

/**
 * 新建 / 修改探测项的请求（{@code 04-api-contract} §2.2 端点 6 / 7）。
 *
 * <h2>⚠️⚠️ {@code enabled} / {@code version} 用<u>装箱类型</u></h2>
 * <ul>
 *   <li>{@code enabled} —— {@code null} 是「<strong>不改</strong>」，不是「停用」
 *       （{@code MEMORY.md} 2.14：用 {@code boolean} 会让「PATCH 不带它」
 *       被读成 {@code false} → <strong>编辑一次就停用</strong>，而没人动过那个开关）；</li>
 *   <li>{@code version} —— {@code @NotNull} 保证「没给」是 <strong>400</strong>
 *       （由框架的参数校验给出），而不是让服务去猜一个版本。</li>
 * </ul>
 *
 * <h2>⚠️ {@code confirmed} <u>不</u>加 {@code @NotNull}</h2>
 * <p>缺它要的是 <strong>428 {@code CONFIRMATION_REQUIRED}</strong>（平台的二次确认语义），
 * 而不是 400 —— 两者对前端的含义不同（428 = 「你确定吗」，400 = 「你写错了」）。
 * 判定交给 {@code CommandSupport.requireConfirmed}。
 *
 * <h2>⚠️ 范围校验放在 DTO 上，<u>也</u>放在聚合的构造器里</h2>
 * <p>DTO 的 {@code @Min}/{@code @Max} 给出<strong>友好的 400</strong>；
 * 而聚合的构造器是<strong>唯一无法绕过</strong>的那一道
 * （{@code MEMORY.md} 1.9）。⚠️ 两处<strong>不是重复实现</strong>：
 * 前者是「请求校验」，后者是「不变式」。
 *
 * @param serverId         归属服务器（可为 {@code null}，仅 HTTP 允许）
 * @param kind             探测类型（{@code HTTP} / {@code TCP} / {@code PORT}）
 * @param target           目标字符串
 * @param intervalSeconds  探测间隔（秒）
 * @param timeoutMillis    单次超时（毫秒）
 * @param failureThreshold 连续失败阈值
 * @param enabled          是否启用；⚠️ <strong>{@code null} = 不改</strong>
 * @param version          乐观锁版本；⚠️ <strong>更新时必填</strong>
 * @param confirmed        二次确认
 */
public record SaveProbeRequest(
        Long serverId,
        @NotBlank String kind,
        @NotBlank String target,
        @NotNull @Min(10) @Max(3600) Integer intervalSeconds,
        @NotNull @Min(1) Integer timeoutMillis,
        @NotNull @Min(1) @Max(10) Integer failureThreshold,
        Boolean enabled,
        Long version,
        Boolean confirmed) {

    /**
     * 转成应用层命令。
     *
     * @return 命令
     * @throws NexoraException 未知探测类型（→ 400）
     */
    public SaveProbeCommand toCommand() {
        return new SaveProbeCommand(
                serverId,
                parseKind(kind),
                target,
                intervalSeconds,
                timeoutMillis,
                failureThreshold,
                enabled,
                version,
                confirmed);
    }

    /**
     * 解析探测类型。
     *
     * <p>⚠️ <strong>不用 {@code valueOf}</strong>：它抛 {@code IllegalArgumentException}，
     * 会被通用异常处理器变成 <strong>500</strong>（{@code MEMORY.md} 4.6）。
     *
     * <p>⚠️ 复用 {@code MONITOR_PROBE_TARGET_INVALID} 而不是新造一个码：
     * 调用方拿到它之后要去查的方向是「<strong>我发的类型/目标哪里写错了</strong>」——
     * 方向是<strong>对的</strong>（{@code MEMORY.md} 4.5）。
     *
     * @param raw 类型名
     * @return 类型
     * @throws NexoraException 未知类型（→ 400）
     */
    private static ProbeKind parseKind(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_PROBE_TARGET_INVALID, "探测类型不可为空");
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        for (ProbeKind candidate : ProbeKind.values()) {
            if (candidate.name().equals(normalized)) {
                return candidate;
            }
        }
        throw new NexoraException(
                MonitorErrorCode.MONITOR_PROBE_TARGET_INVALID, "未知探测类型：" + raw);
    }
}

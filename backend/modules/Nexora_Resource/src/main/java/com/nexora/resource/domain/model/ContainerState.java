package com.nexora.resource.domain.model;

import java.util.Locale;
import java.util.Optional;

/**
 * 容器的运行状态（{@code docker ps} 的 {@code {{.State}}}）。
 *
 * <h2>⚠️⚠️ 它是「机器可读的判定依据」—— 而 {@code Status} 是给人看的</h2>
 * <p><strong>实测</strong>（本机）：
 * <pre>
 * {{.State}}  → running
 * {{.Status}} → Up 2 days        ← 人读措辞，**会随版本与语言变**
 * </pre>
 * <p>因此本模块<strong>两个都存</strong>：
 * {@code state} 用于判定（「在不在跑」），{@code status_text} 只用于展示。
 *
 * <p><strong>判据：进判定的字段必须是「枚举」，不能是「人读措辞」。</strong>
 * 只存 {@code Status} 会让「容器是不是在跑」变成**解析自然语言**
 * （{@code Up 2 days} / {@code Exited (0) 3 weeks ago} —— 措辞会随 Docker 版本变）。
 *
 * <h2>⚠️ 不认识的取值<u>不丢弃</u></h2>
 * <p>{@link #fromCode(String)} 返回空 Optional 而不是抛错 ——
 * 因为「Docker 加了一个新状态」是**正常演进**，
 * 而抛错会让**整轮发现失败**（一条不认识的容器状态不该毁掉整次发现）。
 * <p>调用方（解析层）对空 Optional 的处理是：<strong>记为 `UNKNOWN` 并保留原文</strong>。
 */
public enum ContainerState {

    /** 正在运行。 */
    RUNNING("running"),
    /** 已退出。 */
    EXITED("exited"),
    /** 已创建但未启动。 */
    CREATED("created"),
    /** 已暂停。 */
    PAUSED("paused"),
    /** 正在重启。 */
    RESTARTING("restarting"),
    /** 已死（无法停止的异常态）。 */
    DEAD("dead"),
    /** 正在移除。 */
    REMOVING("removing"),
    /** **前端不认识的取值**（Docker 加了新状态）。 */
    UNKNOWN("unknown");

    private final String code;

    ContainerState(String code) {
        this.code = code;
    }

    /**
     * 库层存的小写取值。
     *
     * @return 小写取值
     */
    public String code() {
        return code;
    }

    /**
     * 是否「在跑」（**唯一的判定处**）。
     *
     * <p>⚠️ {@code RESTARTING} **不算**在跑 —— 它此刻没有在提供服务。
     * 而 {@code PAUSED} 也不算（进程被冻结）。
     *
     * @return {@code true} 仅当状态是 {@code RUNNING}
     */
    public boolean isRunning() {
        return this == RUNNING;
    }

    /**
     * 从 Docker 的取值解析（**不抛错**）。
     *
     * @param raw {@code {{.State}}} 的原始值
     * @return 状态；不认识时为空
     */
    public static Optional<ContainerState> fromCode(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        for (ContainerState state : values()) {
            if (state.code.equals(normalized)) {
                return Optional.of(state);
            }
        }
        return Optional.empty();
    }
}

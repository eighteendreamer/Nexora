package com.nexora.artifact.domain.model;

/**
 * 制品状态（**只有两态** —— {@code 02} §3.2）。
 *
 * <h2>⚠️⚠️ `EXPIRED` <strong>不是</strong>状态</h2>
 * <p>过期是**派生值**：`expiresAt = created_at + retention_days`，读取时与 `now` 比较。
 * <p>为什么不做成状态：状态需要**有人去写**它 —— 而本模块**没有定时任务**（`01` D209）。
 * 一个「永远没人设」的状态会让界面永远显示「未过期」
 * （{@code MEMORY.md} 1.3：状态类一律实测）。
 * <p>⚠️ 因此本枚举**恰好两个值** —— `09` 有一条守卫断言 `values().length == 2`
 * （防「顺手加一个 EXPIRED」）。
 */
public enum ArtifactStatus {

    /** 可用（⚠️ 含「已过期」的 —— 过期不影响可用性，只是「该清理了」）。 */
    AVAILABLE,

    /** 已删除（终态；`deletedAt` 必填）。 */
    DELETED;

    /**
     * 是否终态。
     *
     * @return {@code true} 表示已删除
     */
    public boolean isTerminal() {
        return this == DELETED;
    }

    /**
     * 解析查询参数里的状态（大小写不敏感；空 / 未知 → {@code null}）。
     *
     * <p>⚠️ <b>刻意不接受 {@code EXPIRED}</b> —— 它不是状态（类注释）。
     * 传 {@code status=EXPIRED} 在这里得到 {@code null}，而 {@code null} 在列表语义里
     * 是「不按状态过滤」—— 那会静默返回<b>全部</b>（{@code MEMORY.md} 1.9：错向静默失效侧）。
     * → 因此<b>拒绝的责任在调用方</b>：{@code ArtifactController} 对「给了值但解析不出来」
     * 显式 400，而不是把 {@code null} 传下去。本方法只负责「能不能解析」。
     *
     * @param raw 原始值（可空）
     * @return 枚举或 {@code null}
     */
    public static ArtifactStatus parseOrNull(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String normalized = raw.trim().toUpperCase(java.util.Locale.ROOT);
        for (ArtifactStatus status : values()) {
            if (status.name().equals(normalized)) {
                return status;
            }
        }
        return null;
    }
}

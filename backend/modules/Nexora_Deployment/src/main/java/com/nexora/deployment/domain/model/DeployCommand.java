package com.nexora.deployment.domain.model;

/**
 * 一段部署命令（值对象，{@code 02-domain-model.md} §六）。
 *
 * <h2>⚠️ 为什么是 final 类而不是 record</h2>
 * <p>命令的上限来自<strong>配置</strong>（`nexora.deployment.command.max-length`），
 * 而 record 的规范构造器签名固定 —— 要么把上限写死（配置就失效了），
 * 要么在 record 里塞一个「上限」分量（那会让「命令相等」变成「命令 + 上限相等」，
 * 是个没人想要的语义）。两个静态工厂把「必填 / 可空」与上限一起收下，
 * 调用点读起来也比 `new DeployCommand(...)` 清楚。
 *
 * <h2>⚠️ 上限是<strong>可收紧</strong>的，硬上限是常量</h2>
 * <p>库层 CHECK 兜底 4096；配置只能给出<strong>更小</strong>的值（{@code MEMORY.md} 4.16
 * 「上限类配置的读处夹取」）。因此本类同时接受配置值与库层常量两个上界，取小者。
 */
public final class DeployCommand {

    /** 库层硬上限（`ck_deploy_target_*_command` 的 4096）——配置**不能**突破它。 */
    public static final int HARD_MAX_LENGTH = 4096;

    private final String value;

    private DeployCommand(String value) {
        this.value = value;
    }

    /**
     * 必填命令（`deployCommand`）。
     *
     * @param raw       原始值
     * @param field     字段名（进消息）
     * @param maxLength 配置上限（与硬上限取小）
     * @return 值对象
     */
    public static DeployCommand required(String raw, String field, int maxLength) {
        return new DeployCommand(DeployShapes.requireCommand(raw, field, effectiveMax(maxLength)));
    }

    /**
     * 可空命令（`preCheck` / `backup` / `healthCheck` / `rollback`）。
     *
     * <p>⚠️ 返回 {@code null} 表示「没有这一段」，**不是**「空串」——
     * 库层用 `IS NULL` 表达「未配置」，空串会被 CHECK 拒绝。
     *
     * @param raw       原始值（可空 / 空白 → {@code null}）
     * @param field     字段名（进消息）
     * @param maxLength 配置上限（与硬上限取小）
     * @return 值对象或 {@code null}
     */
    public static DeployCommand optional(String raw, String field, int maxLength) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return new DeployCommand(DeployShapes.requireCommand(raw, field, effectiveMax(maxLength)));
    }

    /**
     * 从已知合法的值恢复（仓储读回时用 —— **不再校验**，库里的数据是库层 CHECK 的产物）。
     *
     * @param value 值（可空）
     * @return 值对象或 {@code null}
     */
    public static DeployCommand restore(String value) {
        return value == null ? null : new DeployCommand(value);
    }

    /**
     * 命令文本。
     *
     * @return 命令（{@code null} 不会出现在已构造的实例上）
     */
    public String value() {
        return value;
    }

    /**
     * 配置上限与硬上限取小。
     *
     * @param configured 配置值
     * @return 生效上限
     */
    private static int effectiveMax(int configured) {
        return configured <= 0 ? HARD_MAX_LENGTH : Math.min(configured, HARD_MAX_LENGTH);
    }

    @Override
    public String toString() {
        return value;
    }
}

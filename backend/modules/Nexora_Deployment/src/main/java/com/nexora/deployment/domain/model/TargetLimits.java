package com.nexora.deployment.domain.model;

/**
 * 保存部署目标时的**上限集合**（{@code 02-domain-model.md} §八 的 4 个配置键的读处夹取）。
 *
 * <h2>⚠️ 为什么打包成一个对象而不是 4 个参数</h2>
 * <p>{@link DeployTarget} 的工厂与 {@code update} 都要这几个上限；
 * 逐个传会让「哪个 int 是哪个」在调用点不可读（相邻 int 是经典的参数顺序事故）。
 * 这个 record 的<strong>唯一职责</strong>就是把配置值搬进领域层 ——
 * 它不做 IO、不读 Spring，因此领域层仍然是纯的（{@code 01} §一）。
 *
 * <h2>⚠️ 配置只能<strong>收紧</strong>，硬上限是常量</h2>
 * <p>{@code MEMORY.md} 4.16：`retries` 的 10、`interval` 的 60、命令的 4096 是
 * <strong>库层 CHECK 的常量</strong>；配置给得更大时<strong>取小</strong>，
 * 否则「配置说可以 100 次重试」会在落库时被 CHECK 拒绝，
 * 而用户看到的是 500 而不是 400。
 *
 * <h2>⚠️⚠️ 健康检查的总时长预算里<strong>不含</strong>「单段执行超时」</h2>
 * <p>设计稿最初写的是 `retries × (maxStepTimeoutSeconds + intervalSeconds) ≤ 总时长上限`，
 * 但<strong>代入默认值就自相矛盾</strong>：3 × (600 + 5) = 1815 &gt; 300 ——
 * 也就是说默认参数下**任何健康检查都保存不了**（实现期实测发现，已回写 {@code 02} §3.2）。
 * <p>修正：健康检查的<strong>单次尝试</strong>用固定常量
 * {@link DeployTarget#HEALTH_CHECK_ATTEMPT_TIMEOUT_SECONDS}（30 秒），
 * 不借用「单段部署命令」的 600 秒 —— 一个探活命令跑 10 分钟本身就是配置错误。
 * 于是预算 = `retries × (30 + interval)`：默认 3 × 35 = 105 ≤ 300 ✓；
 * 上限 10 次 × (30 + 60) = 900 &gt; 300 → 被拒（这正是这条不变式要挡的情形）。
 *
 * @param maxCommandLength              单段命令上限（键 `nexora.deployment.command.max-length`）
 * @param maxHealthCheckRetries         健康检查重试上限（键 `nexora.deployment.health.max-retries`）
 * @param maxHealthCheckIntervalSeconds 健康检查间隔上限（键 `nexora.deployment.health.max-interval-seconds`）
 * @param maxHealthCheckTotalSeconds    健康检查**总时长**上限（常量 —— 见 {@code 02} §八）
 */
public record TargetLimits(
        int maxCommandLength,
        int maxHealthCheckRetries,
        int maxHealthCheckIntervalSeconds,
        int maxHealthCheckTotalSeconds) {

    /** 命令硬上限（库层 CHECK 的 4096）。 */
    public static final int HARD_MAX_COMMAND_LENGTH = DeployCommand.HARD_MAX_LENGTH;

    /** 重试硬上限（库层 CHECK 的 `BETWEEN 1 AND 10`）。 */
    public static final int HARD_MAX_RETRIES = 10;

    /** 间隔硬上限（库层 CHECK 的 `BETWEEN 1 AND 60`）。 */
    public static final int HARD_MAX_INTERVAL_SECONDS = 60;

    /** 健康检查总时长硬上限（5 分钟 —— 超过它说明重试策略写错了）。 */
    public static final int HARD_MAX_TOTAL_SECONDS = 300;

    /**
     * 构造（把每个上限夹到硬上限以内 —— **只收紧不放大**）。
     *
     * @param maxCommandLength              命令上限
     * @param maxHealthCheckRetries         重试上限
     * @param maxHealthCheckIntervalSeconds 间隔上限
     * @param maxHealthCheckTotalSeconds    健康检查总时长上限
     */
    public TargetLimits {
        maxCommandLength = clamp(maxCommandLength, HARD_MAX_COMMAND_LENGTH);
        maxHealthCheckRetries = clamp(maxHealthCheckRetries, HARD_MAX_RETRIES);
        maxHealthCheckIntervalSeconds = clamp(maxHealthCheckIntervalSeconds, HARD_MAX_INTERVAL_SECONDS);
        maxHealthCheckTotalSeconds = clamp(maxHealthCheckTotalSeconds, HARD_MAX_TOTAL_SECONDS);
    }

    /**
     * 平台缺省（不依赖任何配置时的行为 —— 与 {@code 02} §八 的默认值一致）。
     *
     * @return 缺省上限
     */
    public static TargetLimits defaults() {
        return new TargetLimits(
                HARD_MAX_COMMAND_LENGTH,
                HARD_MAX_RETRIES,
                HARD_MAX_INTERVAL_SECONDS,
                HARD_MAX_TOTAL_SECONDS);
    }

    /**
     * 夹取（≤ 0 视为「没配」→ 用硬上限）。
     *
     * @param configured 配置值
     * @param hardMax    硬上限
     * @return 生效值
     */
    private static int clamp(int configured, int hardMax) {
        return configured <= 0 ? hardMax : Math.min(configured, hardMax);
    }
}

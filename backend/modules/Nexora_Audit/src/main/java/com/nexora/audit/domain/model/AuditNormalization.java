package com.nexora.audit.domain.model;

/**
 * 归一动作的种类。
 *
 * <p>{@code publish} 的契约是「不得抛异常影响主流程」，因此所有校验都必须
 * 「归一 + 告警」而不是「抛异常」（{@code 02-domain-model.md} §7.3）。
 *
 * <p><strong>为什么把归一动作枚举出来而不是静默处理</strong>：
 * 归一保证了不丢记录（正确），但如果没人知道发生了归一，
 * 上游的坏数据就会长期存在，最终审计质量整体下降。
 * <strong>每个归一动作都对应一个指标</strong>——这是「不丢」与「数据可用」之间的桥。
 *
 * <p>每一项的告警级别不同（见各类 {@code level}）：时钟错乱、敏感值漏网是高优先级信号，
 * 说明上游或运行环境有问题；而「说明被截断」只是正常的长文本处理。
 */
public enum AuditNormalization {

    /** {@code action} 形态非法 → 归一为 {@code unknown.invalid}（WARN）。 */
    ACTION_INVALID("动作标识形态非法，已归一为 unknown.invalid"),

    /** 租户标识无法解析 → 归一为平台级 {@code 0}（WARN）。 */
    TENANT_UNRESOLVED("租户标识无法解析，已归并为平台级"),

    /** 说明超长 → 截断并置 {@code truncated}（DEBUG，正常长文本）。 */
    DETAIL_TRUNCATED("审计说明超长，已截断"),

    /** 说明 / 资源标识 / 动作命中敏感值 → 替换并置 {@code redacted}（WARN）。 */
    DETAIL_REDACTED("审计内容命中敏感值形态，已脱敏"),

    /** User-Agent 超长 → 截断（DEBUG）。 */
    USER_AGENT_TRUNCATED("User-Agent 超长，已截断"),

    /** 事件未带发生时间 → 用当前时间（WARN）。 */
    OCCURRED_AT_MISSING("审计事件未带发生时间，已用当前时间"),

    /** 发生时间远晚于当前时间 → 纠正为当前时间（WARN，时钟错乱信号）。 */
    OCCURRED_AT_FUTURE("发生时间远晚于当前时间，已纠正（时钟错乱信号）"),

    /** 资源类型为空 → 归一为 {@code unknown}（DEBUG）。 */
    RESOURCE_TYPE_MISSING("资源类型为空，已归一为 unknown");

    private final String description;

    AuditNormalization(String description) {
        this.description = description;
    }

    /**
     * 归因说明，用于日志与指标标签。
     *
     * @return 说明文本
     */
    public String description() {
        return description;
    }

    /**
     * 指标标签名（小写下划线）。
     *
     * @return 标签名
     */
    public String tag() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }
}

package com.nexora.monitor.infrastructure;

/**
 * 本模块的配置键与默认值（{@code 03-database-design.md} §五 / {@code 00-scope} D9）。
 *
 * <h2>⚠️ 目前只有三档保留期 —— 不预定义「没人读」的键</h2>
 * <p>{@code D9} 的原话是「保留期<strong>与阈值</strong>走 M04 的租户配置」。
 * ✅ <strong>保留期</strong>已落地（本类）；⚠️ 而「阈值 / 探测频率」<strong>本身是
 * 逐条规则 / 逐条探测的数据</strong>（{@code alert_rule.threshold}、
 * {@code probe.interval_seconds}），并不存在「模块级默认值」这个配置位——
 * 若将来确实需要「新建规则的默认阈值」，<strong>那时再登记键</strong>，
 * 而不是现在写一个没人读的常量（{@code MEMORY.md} 1.8：先 grep 有没有第二份）。
 *
 * <h2>⚠️ 键名：{@code <平台>.<模块>.<域>.<项>}</h2>
 * <p>与 M04 的 {@code ConfigKey} 值对象兼容（小写字母开头、
 * 由小写字母数字与 {@code . -} 组成）——「租户覆盖 + 平台默认」的两级回落
 * 完全由 M04 承担，本类<strong>只</strong>声明键与缺省值。
 *
 * <h2>⚠️ 默认值写在这里，不散在调用点</h2>
 * <p>默认值是 {@code §59} 的产品决策（30 / 180 / 730 天）。
 * 散落会让「某一处忘了给默认值」变成 0，而 0 天保留期 =
 * <strong>把该租户的全部桶一次删空</strong>——它是本模块最危险的一个配置值，
 * 因此 {@link MonitorSettings} 对它做了<strong>夹取</strong>。
 *
 * <h2>⚠️ 为什么没有 raw 的键</h2>
 * <p>raw 样本（7 天）是 <strong>M10 的表</strong>，本模块<strong>不重复保留</strong>
 * （{@code 00-scope} D6 / {@code 03} §五）——为它声明键会让人以为本模块会去清。
 */
public final class MonitorConfigKeys {

    /** M5 档（5 分钟桶）的保留天数。 */
    public static final String RETENTION_M5_DAYS = "nexora.monitor.retention.m5-days";

    /** H1 档（1 小时桶）的保留天数。 */
    public static final String RETENTION_H1_DAYS = "nexora.monitor.retention.h1-days";

    /** D1 档（1 天桶）的保留天数。 */
    public static final String RETENTION_D1_DAYS = "nexora.monitor.retention.d1-days";

    /** cAdvisor 在目标服务器上的监听端口（{@code 00-scope} D5）。 */
    public static final String CADVISOR_PORT = "nexora.monitor.cadvisor.port";

    /** M5 默认保留天数（{@code §59}：30 天）。 */
    public static final int DEFAULT_RETENTION_M5_DAYS = 30;

    /** H1 默认保留天数（{@code §59}：180 天）。 */
    public static final int DEFAULT_RETENTION_H1_DAYS = 180;

    /** D1 默认保留天数（{@code §59}：2 年）。 */
    public static final int DEFAULT_RETENTION_D1_DAYS = 730;

    /** cAdvisor 默认端口（其官方文档与 Prometheus 官方指南均用 8080）。 */
    public static final int DEFAULT_CADVISOR_PORT = 8080;

    private MonitorConfigKeys() {
    }
}

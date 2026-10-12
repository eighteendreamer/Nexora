package com.nexora.database.domain.model;

/**
 * 查询历史的状态（**五态**，{@code 02} §5.2——恰好五个，{@code 09} 有守卫）。
 *
 * <p>⚠️ {@code TRUNCATED} 与 {@code REJECTED} **不是**「成功/失败的细分」：
 * 它们各自是**独立信号**——
 * <ul>
 *   <li>{@code TRUNCATED}：截断**不是错误**（§62 是限制不是禁令），但「哪些查询会爆结果」
 *       要能**单独筛出来**；</li>
 *   <li>{@code REJECTED}：**安全信号**（谁在试图执行什么被拦下了）——它比「成功过什么」
 *       更值得回看。</li>
 * </ul>
 *
 * <p>库层同源：{@code ck_database_query_history_status}。
 */
public enum QueryHistoryStatus {

    /** 成功（行数/耗时齐备）。 */
    SUCCEEDED,

    /** 成功但被截断（行数帽 / 字节帽——不是错误）。 */
    TRUNCATED,

    /** 超时中止（耗时可能有——「在第 N ms 被中止」是已知信息）。 */
    TIMEOUT,

    /** 被检查器拒绝（含规则号——{@code 09} §九 的规则号映射）。 */
    REJECTED,

    /** 执行失败（目标库报错 / 连接失败 / 认证失败）。 */
    FAILED
}

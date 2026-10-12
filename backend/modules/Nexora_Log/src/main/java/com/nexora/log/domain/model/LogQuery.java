package com.nexora.log.domain.model;

/**
 * 平台的检索参数（{@code 02-domain-model.md} §六）—— <strong>不是 LogQL</strong>。
 *
 * <p>它到 LogQL 的翻译是纯函数 {@code LogQueryTranslator}（{@code 01} D106）——
 * ⚠️ <strong>前端永远传不了 LogQL</strong>（「让租户在平台里执行查询语言」是越权面）。
 *
 * @param serverId      按服务器过滤（标签 {@code server_id}；可空）
 * @param sourceId      按单个源过滤（标签 {@code source_id}；可空）
 * @param keyword       行过滤关键字（可空 = 不过滤）
 * @param regex         {@code true} 时 {@code keyword} 按<strong>正则</strong>解释（{@code |~}）
 * @param caseSensitive 大小写是否敏感（⚠️ 默认<strong>不敏感</strong>——运维查日志的常态；
 *                      {@code (?i)} 由<strong>服务端</strong>加）
 * @param window        时间窗（**必填**，已在构造器完成夹紧/拒绝）
 * @param limit         条数上限（**已由服务端夹紧** ≤ {@code MAX_LIMIT}）
 * @param direction     方向（{@code BACKWARD} 浏览 / {@code FORWARD} 跟随）
 * @param boundarySkip  同纳秒边界**已展示**的行数（翻页的排他补偿 —— 见下）
 *
 * <h2>⚠️ {@code boundarySkip} 是什么（翻页的「同纳秒不丢」）</h2>
 * <p>游标分页的边界是<strong>时间戳</strong>（Loki 的 {@code start}/{@code end} 都<strong>含</strong>边界），
 * 而同一纳秒可能有多行。若下一轮简单地「丢掉 {@code ts == 边界} 的行」，
 * <strong>同纳秒的兄弟行会被误丢</strong>；若简单地「全保留」，上一轮展示过的行会<strong>重复</strong>。
 * <p>精确做法：{@code nextFrom} 里带上「边界行已展示几条」（{@code 时间戳|k} 后缀，
 * 由 {@code SearchCursorCodec} 编解码），下一轮<strong>跳过扫描序里前 k 条</strong>
 * 边界行、保留其余 —— 两轮合起来恰好覆盖该纳秒的全部行。
 * <p>⚠️ {@code BACKWARD} 时 {@code boundarySkip} 作用于 {@code window.to} 那一端；
 * {@code FORWARD} 时作用于 {@code window.from} 那一端（跟随的 {@code from} 是上一批最后一行）。
 */
public record LogQuery(
        Long serverId,
        Long sourceId,
        String keyword,
        boolean regex,
        boolean caseSensitive,
        QueryWindow window,
        int limit,
        SearchDirection direction,
        int boundarySkip) {

    /** 服务端条数上限（{@code 04} §3.1：`limit` 由服务端夹紧 ≤ 1000）。 */
    public static final int MAX_LIMIT = 1000;

    /** 默认条数。 */
    public static final int DEFAULT_LIMIT = 100;

    /**
     * 简化的紧凑构造：把 {@code limit} 夹到 [1, {@link #MAX_LIMIT}]。
     *
     * <p>⚠️ {@code limit} 是<strong>资源边界</strong>（不可控）→ <strong>夹紧</strong>；
     * 与「超跨度 → 400」构成同一判据的两面（{@code 09} §3.4）。
     *
     * @param serverId     服务器过滤
     * @param sourceId     源过滤
     * @param keyword      关键字
     * @param regex        是否正则
     * @param caseSensitive 是否大小写敏感
     * @param window       时间窗
     * @param limit        条数（越界夹紧）
     * @param direction    方向
     */
    public LogQuery {
        limit = Math.max(1, Math.min(MAX_LIMIT, limit));
        boundarySkip = Math.max(0, boundarySkip);
    }
}

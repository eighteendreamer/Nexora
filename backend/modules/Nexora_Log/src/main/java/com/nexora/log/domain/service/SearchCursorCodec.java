package com.nexora.log.domain.service;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.log.domain.LogErrorCode;
import java.time.Instant;
import java.time.format.DateTimeParseException;

/**
 * 检索游标的编解码（{@code 04} §3.1 的 {@code nextFrom}）—— <strong>纯函数</strong>。
 *
 * <h2>⚠️⚠️ 格式：{@code "<ISO-8601>"} 或 {@code "<ISO-8601>|<k>"}</h2>
 * <p>{@code k} = 该边界时间戳**已展示**的行数（默认 1，省略后缀即 1）。
 * 为什么要它：Loki 的 {@code start}/{@code end} <strong>含边界</strong>，而同一纳秒可能多行 ——
 * 「丢 {@code ts == 边界}」会误丢兄弟行，「全保留」会重复。
 * <p>精确语义：下一轮在**扫描序里跳过前 k 条边界行**、保留其余 ——
 * 两轮合起来恰好覆盖该纳秒的全部行（{@code 09} 用例 692）。
 *
 * <p>⚠️ 如实登记一处假设：两轮查询里**同一纳秒的行序稳定**（Loki 按写入序返回）——
 * 若不稳定的极端情况下，k 的定位可能错位；已归入「同纳秒边界」的既有登记
 * （{@code 02} §九 第 2 条同族）。
 *
 * <p>⚠️ 它是**平台内部的**游标格式：前端原样回传（不解析）；语义写在这里与
 * {@code LokiSearchAdapter}（未来若换存储，编解码要一起改）。
 */
public final class SearchCursorCodec {

    private SearchCursorCodec() {
    }

    /**
     * 边界（时间戳 + 已展示行数）。
     *
     * @param timestamp 边界时间戳
     * @param skip      该时间戳已被展示的行数（≥ 0）
     */
    public record Boundary(Instant timestamp, int skip) {
    }

    /**
     * 解码。
     *
     * <p>⚠️ <strong>「无后缀 = 全新请求 → skip 0」与「{@code |k} = 来自上一页 → skip k」
     * 必须分得开</strong>：若把无后缀默认成 1，首次请求就会把 {@code to} 边界上的第一行
     * <strong>误丢</strong>（那是「还没展示过」的行）。因此 {@link #encode} 恒带后缀。
     *
     * @param raw 游标原文（{@code from}/{@code to} 参数；无后缀的纯 ISO = 全新请求）
     * @return 边界
     * @throws NexoraException 格式非法（400 {@code LOG_QUERY_INVALID}）
     */
    public static Boundary decode(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new NexoraException(LogErrorCode.LOG_QUERY_INVALID, "时间参数不能为空");
        }
        String timestampPart = raw;
        int skip = 0;
        int separator = raw.lastIndexOf('|');
        if (separator > 0) {
            timestampPart = raw.substring(0, separator);
            try {
                skip = Math.max(0, Integer.parseInt(raw.substring(separator + 1)));
            } catch (NumberFormatException ex) {
                throw new NexoraException(LogErrorCode.LOG_QUERY_INVALID, "时间参数格式非法：" + raw);
            }
        }
        try {
            return new Boundary(Instant.parse(timestampPart), skip);
        } catch (DateTimeParseException ex) {
            throw new NexoraException(
                    LogErrorCode.LOG_QUERY_INVALID,
                    "时间参数必须是 ISO-8601 格式（如 2026-10-12T04:05:00+08:00）：" + raw);
        }
    }

    /**
     * 编码（<strong>恒带 {@code |k} 后缀</strong> —— 与 decode 的「无后缀 = 全新请求」配对）。
     *
     * @param timestamp    边界时间戳
     * @param sameNsCount  该时间戳在**本页**里出现的行数（≥ 1）
     * @return 游标字符串
     */
    public static String encode(Instant timestamp, int sameNsCount) {
        return timestamp + "|" + Math.max(1, sameNsCount);
    }
}

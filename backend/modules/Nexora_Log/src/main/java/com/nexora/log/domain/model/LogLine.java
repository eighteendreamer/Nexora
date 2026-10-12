package com.nexora.log.domain.model;

import java.time.Instant;

/**
 * 一条日志行（{@code 02-domain-model.md} §六）—— <strong>只读，不落库</strong>（数据在 Loki）。
 *
 * @param timestamp 时间戳（Loki 返回的纳秒精度）
 * @param line      正文（**原样**——不 trim、不解析；它是日志，不是结构化数据）
 * @param sourceId  来源源 id（来自标签）
 */
public record LogLine(Instant timestamp, String line, long sourceId) {
}

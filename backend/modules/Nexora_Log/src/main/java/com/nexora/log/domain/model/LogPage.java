package com.nexora.log.domain.model;

import java.util.List;

/**
 * 一页检索结果（{@code 02-domain-model.md} §六）—— <strong>游标分页</strong>（Loki 不提供 offset）。
 *
 * @param lines   本页的行（**按服务端顺序**，前端不重排）
 * @param hasMore 是否还有更多（后端按 limit+1 探测后推出）
 * @param nextFrom 下一轮的游标 = 本批<strong>最后一行</strong>的时间戳：
 *                 {@code BACKWARD} 翻页作 {@code to}；{@code FORWARD} 跟随作 {@code from}
 *                 （**同纳秒多行的排他由服务端处理** —— 查询侧对边界做严格化）
 */
public record LogPage(List<LogLine> lines, boolean hasMore, String nextFrom) {
}

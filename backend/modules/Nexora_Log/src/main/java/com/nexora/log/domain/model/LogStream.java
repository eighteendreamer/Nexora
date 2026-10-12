package com.nexora.log.domain.model;

import java.util.List;
import java.util.Map;

/**
 * 一条日志流（推送单元）：<strong>同一组标签</strong> + 一批行。
 *
 * <p>⚠️ 一次 push 尽量把一轮的多个源按 {@code (tenant, stream labels)} 分组装完
 * （{@code 01} D105）——「一个源一个流」是 v1 的常态（标签含 {@code source_id}）。
 *
 * @param labels 标签集（**白名单三个**，见 {@code LabelPolicy}）
 * @param lines  行
 */
public record LogStream(Map<String, String> labels, List<LogLine> lines) {
}

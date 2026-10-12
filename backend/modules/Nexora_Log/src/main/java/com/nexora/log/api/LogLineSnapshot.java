package com.nexora.log.api;

import java.time.Instant;

/**
 * 一行日志的对外快照（{@code LogQueryFacade} 的返回元素）。
 *
 * <h2>⚠️ 与 M10 的 {@code ServerSnapshot} 同一取舍</h2>
 * <p>只给「读到的这一行是什么」，不给「它从哪台机器的哪个文件来」的原料 ——
 * 后者要经过本模块的 Web 层（那里有租户与权限上下文）。
 * <p>⚠️ {@code sourceId} 是<strong>本模块的</strong>源标识：调用方要展示源名，
 * 应经本模块的 Web（或等本门面扩面时再加 —— 登记在 {@code 01} §3.2）。
 *
 * @param timestamp 时间戳（Loki 的纳秒精度）
 * @param line      正文（**原样** —— 不 trim、不解析）
 * @param sourceId  来源的日志源标识
 */
public record LogLineSnapshot(Instant timestamp, String line, long sourceId) {
}

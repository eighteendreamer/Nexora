package com.nexora.database.domain.model;

import java.util.List;

/**
 * 表列表结果（{@code 04} §3.4 —— 表层带 {@code truncated}，**不是错误**）。
 *
 * <p>⚠️ 表层**没有 total**：数总量本身就可能很贵（大库上万张表）——
 * {@code truncated=true} 即「还有，收窄关键词」（{@code 07} §四 的树提示）。
 *
 * @param tables    表/视图
 * @param truncated 是否被上限截断
 */
public record TableListing(List<TableRef> tables, boolean truncated) {
}

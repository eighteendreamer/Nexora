package com.nexora.database.adapter.input.web.dto;

import com.nexora.database.domain.model.TableListing;
import java.util.List;

/**
 * 表 / 视图列表响应（{@code 04} §3.4 第 3 层）。
 *
 * <p>⚠️ 没有 {@code total}（<strong>数总量本身就可能很贵</strong>）——
 * {@code truncated=true} 即「还有，收窄关键词」。
 *
 * @param tables    表节点列表
 * @param truncated 是否被上限截断（**不是错误** —— 列表状态位）
 */
public record TablesResponse(List<TableNode> tables, boolean truncated) {

    /**
     * 表节点。
     *
     * @param name 表 / 视图名
     * @param type 类型（{@code TABLE} / {@code VIEW}）
     */
    public record TableNode(String name, String type) {
    }

    /**
     * 由端口结果装配。
     *
     * @param listing 表列表 + 截断位
     * @return 响应
     */
    public static TablesResponse from(TableListing listing) {
        return new TablesResponse(
                listing.tables().stream().map(table -> new TableNode(table.name(), table.type())).toList(),
                listing.truncated());
    }
}

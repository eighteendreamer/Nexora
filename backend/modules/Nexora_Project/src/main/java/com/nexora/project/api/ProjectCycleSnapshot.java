package com.nexora.project.api;

import java.time.LocalDate;

/**
 * 项目迭代只读快照（跨模块契约）。
 *
 * <p>对应 {@code 04-api-contract.md} §10 的 {@code cyclesOf}，供 M08 的迭代看板使用。
 *
 * <p><strong>{@code goal} 不在快照里</strong>：它是最长 2000 字符的自由文本，
 * 且迭代看板要的是「时间盒与状态」，不是目标正文。需要正文的一方走 HTTP 接口
 * （那会经过权限与项目可见性判定）——跨模块 Facade 刻意<strong>不做可见性过滤</strong>
 * （见 {@link ProjectQueryFacade} 的类注释），因此快照里放长文本等于开一条无过滤的读路径。
 *
 * @param id        迭代标识
 * @param projectId 所属项目标识
 * @param name      迭代名
 * @param status    迭代状态（{@code PLANNED} / {@code ACTIVE} / {@code COMPLETED}）
 * @param startDate 起始日期（ISO-8601）
 * @param endDate   结束日期（ISO-8601）
 */
public record ProjectCycleSnapshot(
        long id,
        long projectId,
        String name,
        String status,
        String startDate,
        String endDate) {

    /**
     * 把可空日期转成 ISO-8601 字符串。
     *
     * @param date 日期，可为 {@code null}
     * @return ISO-8601 字符串，入参为 {@code null} 时返回 {@code null}
     */
    public static String iso(LocalDate date) {
        return date == null ? null : date.toString();
    }
}

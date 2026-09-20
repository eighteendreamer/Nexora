package com.nexora.project.api;

import java.time.Instant;
import java.time.LocalDate;

/**
 * 项目只读快照（跨模块契约）。
 *
 * <p>对应 {@code 04-api-contract.md} §10。供 M07 / M08 / M09 引用项目，
 * 是<strong>本模块唯一对外暴露的项目数据形态</strong>——领域聚合
 * {@code domain.model.Project} 不出模块。
 *
 * <p><strong>刻意不含的字段</strong>：
 *
 * <table border="1">
 *   <caption>为什么不带这些字段</caption>
 *   <tr><th>字段</th><th>理由</th></tr>
 *   <tr><td>{@code description}</td>
 *       <td>长文本会让快照变成实体搬运。调用方需要的是「标识 + 名称 + 状态」</td></tr>
 *   <tr><td>自定义字段取值</td>
 *       <td>权威在 M04，需要的一方走 M04 的 {@code CustomFieldFacade}。
 *           M06 代理会多一条<strong>无权限校验</strong>的读路径（与 M05 的
 *           {@code AuditLogSnapshot} 不含 IP 同一取舍）</td></tr>
 *   <tr><td>{@code organizationName}</td>
 *       <td>那是 M02 的数据，需要的一方自己调 M02</td></tr>
 *   <tr><td>成员 / 迭代 / 里程碑计数</td>
 *       <td>派生数据会随调用时机漂移，且会让快照的查询变重</td></tr>
 * </table>
 *
 * <p><strong>日期字段为什么用 {@code String}</strong>：跨模块快照的字段类型越简单越好。
 * 用 {@code LocalDate} 会迫使调用方引入同样的类型约定（与 M04 的
 * {@code ResolvedConfig<String>} 同理）。因此这里仍然用 ISO-8601 字符串，
 * 与 {@code 04-api-contract.md} §10 的声明一致。
 *
 * @param id             项目标识
 * @param tenantId       租户标识
 * @param organizationId 归属企业标识
 * @param code           项目编码（租户内唯一）
 * @param name           项目名称
 * @param status         生命周期状态（{@code ACTIVE} / {@code ARCHIVED}）
 * @param leadEmployeeId 负责人员工标识，可为 {@code null}
 * @param startDate      计划开始日期（ISO-8601），可为 {@code null}
 * @param targetDate     计划完成日期（ISO-8601），可为 {@code null}
 * @param archivedAt     归档时间（ISO-8601），未归档时为 {@code null}
 * @param createdAt      创建时间（ISO-8601）
 * @param updatedAt      更新时间（ISO-8601）
 */
public record ProjectSnapshot(
        long id,
        long tenantId,
        long organizationId,
        String code,
        String name,
        String status,
        Long leadEmployeeId,
        String startDate,
        String targetDate,
        String archivedAt,
        String createdAt,
        String updatedAt) {

    /**
     * 把可空日期转成 ISO-8601 字符串。
     *
     * <p>集中在这里而不是让每个调用点各写一次：{@code null} 与空字符串在
     * 跨模块契约里必须只有一种表达（{@code null}），否则调用方要判两种。
     *
     * @param date 日期，可为 {@code null}
     * @return ISO-8601 字符串，入参为 {@code null} 时返回 {@code null}
     */
    public static String iso(LocalDate date) {
        return date == null ? null : date.toString();
    }

    /**
     * 把可空时间转成 ISO-8601 字符串。
     *
     * @param instant 时间，可为 {@code null}
     * @return ISO-8601 字符串，入参为 {@code null} 时返回 {@code null}
     */
    public static String iso(Instant instant) {
        return instant == null ? null : instant.toString();
    }
}

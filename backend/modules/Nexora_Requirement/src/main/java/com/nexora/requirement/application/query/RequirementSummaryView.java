package com.nexora.requirement.application.query;

import java.time.Instant;
import java.time.LocalDate;

/**
 * 需求列表项读模型。
 *
 * <p>对应 {@code 04-api-contract.md} §3.2 的 {@code RequirementSummary}。
 *
 * <p><strong>刻意比详情少</strong>：
 *
 * <table border="1">
 *   <caption>字段取舍</caption>
 *   <tr><th>字段</th><th>取舍</th></tr>
 *   <tr><td>{@code description}</td><td><strong>没有</strong>：列表页不显示正文，
 *       带上它会让响应体积膨胀 10 倍以上（M06 的 {@code ProjectSnapshot} 同一理由）</td></tr>
 *   <tr><td>{@code projectName} / {@code ownerName}</td>
 *       <td><strong>有</strong>：列表页要显示它们。项目名由 M06 的
 *           {@code findAllByIds} <strong>批量</strong>补齐（一次调用，不是 N+1）；
 *           姓名由 M02 逐个解析（M02 未提供批量接口，代价记录在
 *           {@code RequirementQueryService} 的类注释里）</td></tr>
 *   <tr><td>{@code childCount} / {@code commentCount}</td>
 *       <td><strong>有</strong>：子查询派生。<strong>为什么不用冗余列</strong>——
 *           派生计数会漂移（{@code 03-database-design.md} §3.2）</td></tr>
 *   <tr><td>自定义字段</td><td><strong>没有</strong>：它是详情页的增强；
 *       列表页带它会让 M04 调用变成 N+1</td></tr>
 * </table>
 *
 * @param id              需求标识
 * @param code            需求编码
 * @param title           标题
 * @param status          状态
 * @param requirementType 类型
 * @param priority        优先级编码，可为 {@code null}
 * @param projectId       所属项目标识，可为 {@code null}
 * @param projectName     项目名，解析不到时为 {@code null}
 * @param ownerEmployeeId 负责人员工标识，可为 {@code null}
 * @param ownerName       负责人姓名，解析不到时为 {@code null}
 * @param dueDate         截止日期，可为 {@code null}
 * @param childCount      直接子需求数
 * @param commentCount    未删除的评论数
 * @param updatedAt       更新时间
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record RequirementSummaryView(
        Long id,
        String code,
        String title,
        String status,
        String requirementType,
        String priority,
        Long projectId,
        String projectName,
        Long ownerEmployeeId,
        String ownerName,
        LocalDate dueDate,
        long childCount,
        long commentCount,
        Instant updatedAt) {
}

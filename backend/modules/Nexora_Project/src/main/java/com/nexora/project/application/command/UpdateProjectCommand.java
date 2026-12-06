package com.nexora.project.application.command;

import java.time.LocalDate;

/**
 * 更新项目基本信息命令（局部更新）。
 *
 * <p>对应 {@code 04-api-contract.md} §2.4。每个字段为 {@code null} 表示「不修改」，
 * 因此<strong>无法用它清空</strong> {@code description} / {@code startDate} /
 * {@code targetDate}——清空需要「删除」与「未提供」两个不同的信号，而 JSON 表达不了。
 * 这与契约一致：§2.4 只列了「只传要改的字段」，没有承诺清空语义。
 *
 * <p><strong>{@code code} 不在命令里</strong>：编码会被外部系统引用（§2.2），
 * 请求里带 {@code code} 由控制器直接拒绝（返回 {@code PROJECT_CODE_INVALID}），
 * 而不是「静默忽略」——静默忽略会让调用方以为改成功了。
 *
 * @param name           新名称，{@code null} 表示不修改
 * @param description    新描述，{@code null} 表示不修改
 * @param leadEmployeeId 新负责人（等价于转移负责人，需要二次确认），{@code null} 表示不修改
 * @param startDate      新计划开始日期，{@code null} 表示不修改
 * @param targetDate     新计划完成日期，{@code null} 表示不修改
 * @param version        乐观锁版本（必填）
 * @param confirmed      二次确认位；<strong>仅当本次确实改动了负责人时</strong>才要求为
 *                       {@code true}（§2.4：「{@code leadEmployeeId} 变更等价于转移负责人」）。
 *                       刻意不要求「改名字也要确认」——那会把日常操作变成噪音
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record UpdateProjectCommand(
        String name,
        String description,
        Long leadEmployeeId,
        LocalDate startDate,
        LocalDate targetDate,
        Long version,
        Boolean confirmed,
        String projectType,
        String healthStatus,
        String repoUrl) {

    @SuppressWarnings("checkstyle:ParameterNumber")
    public UpdateProjectCommand(
            String name,
            String description,
            Long leadEmployeeId,
            LocalDate startDate,
            LocalDate targetDate,
            Long version,
            Boolean confirmed) {
        this(name, description, leadEmployeeId, startDate, targetDate, version, confirmed,
                null, null, null);
    }
}

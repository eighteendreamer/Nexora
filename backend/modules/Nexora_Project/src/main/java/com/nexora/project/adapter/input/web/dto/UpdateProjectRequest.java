package com.nexora.project.adapter.input.web.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/**
 * 更新项目请求（<strong>局部更新</strong>，只传要改的字段）。
 *
 * <p>对应 {@code 04-api-contract.md} §2.4。
 *
 * <p><strong>{@code version} 必填</strong>：乐观锁。不返回 / 不提交版本号会让
 * 「两个人同时编辑」变成后写覆盖前写，而双方都收到成功响应。
 *
 * <p><strong>{@code code} 声明在这里的唯一目的是「显式拒绝」</strong>：
 * 编码会被外部系统引用（{@code 02-domain-model.md} §2.2），因此不可修改。
 * 若不声明该字段，请求里带 {@code code} 会被 Jackson 静默忽略——
 * 调用方会以为改成功了。声明后控制器可以在它非空时返回
 * {@code PROJECT_CODE_INVALID}，让「我改了编码」这个误解立刻暴露。
 *
 * @param code           项目编码（<strong>不可修改</strong>，传了即报错），可为 {@code null}
 * @param name           新名称，可为 {@code null}（不修改）
 * @param description    新描述，可为 {@code null}（不修改）
 * @param leadEmployeeId 新负责人（等价于转移负责人，需 {@code confirmed}），可为 {@code null}
 * @param startDate      新计划开始日期，可为 {@code null}（不修改）
 * @param targetDate     新计划完成日期，可为 {@code null}（不修改）
 * @param version        乐观锁版本，必填
 * @param confirmed      二次确认位；仅在变更负责人时必需，可为 {@code null}
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record UpdateProjectRequest(
        String code,
        @Size(max = 128, message = "项目名称不能超过 128 个字符") String name,
        @Size(max = 2000, message = "项目描述不能超过 2000 个字符") String description,
        Long leadEmployeeId,
        LocalDate startDate,
        LocalDate targetDate,
        @NotNull(message = "更新项目必须提供 version（乐观锁）") Long version,
        Boolean confirmed,
        @Size(max = 32, message = "项目研发模式不能超过 32 个字符") String projectType,
        @Size(max = 32, message = "项目健康度不能超过 32 个字符") String healthStatus,
        @Size(max = 512, message = "代码仓库地址不能超过 512 个字符") String repoUrl) {

    @SuppressWarnings("checkstyle:ParameterNumber")
    public UpdateProjectRequest(
            String code,
            String name,
            String description,
            Long leadEmployeeId,
            LocalDate startDate,
            LocalDate targetDate,
            Long version,
            Boolean confirmed) {
        this(code, name, description, leadEmployeeId, startDate, targetDate, version, confirmed,
                null, null, null);
    }
}

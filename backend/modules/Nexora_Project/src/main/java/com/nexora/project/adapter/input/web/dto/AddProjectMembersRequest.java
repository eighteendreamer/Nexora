package com.nexora.project.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import java.util.List;

/**
 * 批量添加项目成员请求。
 *
 * <p>对应 {@code 04-api-contract.md} §3.2。<strong>支持批量</strong>：加成员几乎总是
 * 批量操作（拉一个小组进项目），逐个调用会让「部分成功」成为常态，
 * 而用户很难判断哪些成功了。
 *
 * <p><strong>整批失败（同一事务）</strong>（决策 D63）：任一条校验不过，
 * 整批不写。尽力而为会留下「加了 3 个、失败 2 个」的中间状态，
 * 需要人工核对——整批失败让人修正输入后重试，语义清晰。
 *
 * @param employeeIds 员工标识列表，不可为空
 * @param role        项目角色（{@code OWNER} / {@code MEMBER} / {@code VIEWER}），
 *                    应用到本批全部；逐个调角色用 {@code PATCH}。
 *                    <strong>必填</strong>：领域层要求成员角色非空，
 *                    让它在入口处报 400 比在领域层抛 {@code NullPointerException} 更可读
 */
public record AddProjectMembersRequest(
        @NotEmpty(message = "成员列表不能为空") List<Long> employeeIds,
        @NotBlank(message = "项目角色不能为空")
        @Pattern(
                regexp = "OWNER|MEMBER|VIEWER",
                message = "项目角色只能是 OWNER / MEMBER / VIEWER")
        String role) {
}

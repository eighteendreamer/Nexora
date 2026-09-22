package com.nexora.iam.adapter.input.web.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 平台级「在指定租户内建账号」请求（{@code docs/OPEN-DECISIONS.md} O-21 方案 A）。
 *
 * <p>租户标识走<strong>路径</strong>而不是请求体：它是这条接口的定位维度，
 * 放在路径上才能被权限拦截器与审计一眼看见，也避免「请求体里的租户」与
 * {@code X-Tenant-Id}（平台上下文）不一致时产生歧义。
 *
 * @param username    登录名
 * @param displayName 显示名
 * @param password    初始密码（明文，仅在本次请求中出现）
 * @param email       邮箱，可空
 * @param phone       手机号，可空
 * @param roleCodes   一并授予的角色编码，可空。授予租户级角色；
 *                    打通租户开通链路至少需要 {@code TENANT_OWNER}
 * @param confirmed   是否已二次确认（跨租户建账号为高危操作）
 */
public record CreatePlatformTenantUserRequest(
        @NotBlank(message = "登录名不能为空")
                @Pattern(
                        regexp = "^[a-zA-Z][a-zA-Z0-9_.-]{3,31}$",
                        message = "登录名格式不合法")
                String username,
        @NotBlank(message = "显示名不能为空") @Size(max = 32, message = "显示名不能超过 32 个字符")
                String displayName,
        @NotBlank(message = "密码不能为空") String password,
        @Email(message = "邮箱格式不合法") @Size(max = 128, message = "邮箱不能超过 128 个字符")
                String email,
        @Size(max = 32, message = "手机号不能超过 32 个字符") String phone,
        List<String> roleCodes,
        @NotNull(message = "必须显式声明是否已二次确认") Boolean confirmed) {
}

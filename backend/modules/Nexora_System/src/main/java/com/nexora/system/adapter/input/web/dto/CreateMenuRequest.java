package com.nexora.system.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 创建菜单请求。
 *
 * <p>对应 {@code 04-api-contract.md} §2。**不含 {@code code} 的修改入口**：
 * 编码是 M03 角色-菜单关联的引用键，改码会静默打断已有角色配置（决策 D29）。
 *
 * <p>{@code sortOrder} 与 {@code visible} 用装箱类型 + {@code @NotNull}：
 * 漏传时宁可报错，也不接受被静默当作 {@code 0} / {@code false}
 * ——后者表现为「新建的菜单一上来就看不见」（契约 §1.2）。
 *
 * @param parentId       上级菜单，可为 {@code null} 表示根节点
 * @param code           菜单编码，全局唯一且创建后不可变
 * @param name           菜单名称
 * @param type           类型：DIRECTORY / MENU / BUTTON
 * @param path           前端路由，目录类可为 {@code null}
 * @param icon           图标名，可为 {@code null}
 * @param i18nKey        国际化 key，可为 {@code null}
 * @param permissionCode 绑定权限点；MENU / BUTTON 必填，DIRECTORY 必须为空
 * @param sortOrder      同级排序
 * @param visible        是否在侧栏显示
 */
public record CreateMenuRequest(
        Long parentId,
        @NotBlank(message = "菜单编码不能为空")
        @Pattern(
                regexp = "^[a-z][a-z0-9-]*(:[a-z][a-z0-9-]*)*$",
                message = "菜单编码必须小写字母开头、以冒号分段")
        String code,
        @NotBlank(message = "菜单名称不能为空")
        @Size(max = 64, message = "菜单名称不能超过 64 个字符")
        String name,
        @NotBlank(message = "菜单类型不能为空")
        @Pattern(
                regexp = "DIRECTORY|MENU|BUTTON",
                message = "菜单类型只支持 DIRECTORY / MENU / BUTTON")
        String type,
        @Size(max = 255, message = "前端路由不能超过 255 个字符") String path,
        @Size(max = 64, message = "图标名不能超过 64 个字符") String icon,
        @Size(max = 128, message = "国际化 key 不能超过 128 个字符") String i18nKey,
        @Size(max = 128, message = "权限点不能超过 128 个字符") String permissionCode,
        @NotNull(message = "必须显式声明排序号") Integer sortOrder,
        @NotNull(message = "必须显式声明是否在侧栏显示") Boolean visible) {
}

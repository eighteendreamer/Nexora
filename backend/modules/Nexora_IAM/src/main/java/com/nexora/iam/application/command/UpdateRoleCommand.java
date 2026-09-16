package com.nexora.iam.application.command;

/**
 * 修改角色命令。
 *
 * <p>刻意<strong>不含</strong> {@code code} 与 {@code scope}：
 * 两者是角色被引用时的稳定标识，且内置角色本就不可修改
 * （{@code 02-domain-model.md} §3.3）。
 *
 * @param name        角色名称，为 {@code null} 表示不修改
 * @param description 描述，为 {@code null} 表示不修改
 */
public record UpdateRoleCommand(String name, String description) {
}

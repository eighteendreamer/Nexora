package com.nexora.server.application.command;

/**
 * 更新服务器分组的命令（对应 {@code PATCH /api/v1/server-groups/{id}}）。
 *
 * <h2>⚠️ {@code PATCH} 语义：{@code null} 是「不改」</h2>
 * <p>与 {@code UpdateServerCommand} 同形：用显式的 {@code clearDescription}
 * 表达「清空」，而不是靠 {@code description = null}（后者无法与「不改」区分）。
 *
 * <h2>⚠️ 改名不影响组内服务器</h2>
 * <p>分组是<strong>分类</strong>不是容器 —— 改名只是换一个标签，
 * 组内服务器**不受影响**（与 M09 的「删套件不级联删用例」同一取舍）。
 *
 * @param groupId          分组标识
 * @param version          乐观锁版本
 * @param name             新名称，{@code null} 表示不改
 * @param description      新描述，{@code null} 表示不改
 * @param clearDescription 是否清空描述
 * @param sortOrder        新排序值，{@code null} 表示不改
 */
public record UpdateServerGroupCommand(
        long groupId,
        long version,
        String name,
        String description,
        Boolean clearDescription,
        Integer sortOrder) {
}

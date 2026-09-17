package com.nexora.system.domain.event;

import java.time.Instant;

/**
 * 菜单目录变更事件。
 *
 * <p>订阅方：M03 IAM（校验角色菜单引用）、M05 Audit。
 *
 * <p><strong>这是 M03 与 M04 之间的关键协作</strong>（{@code 06-event-contract.md} §2.2）：
 * M04 删除或重建一个菜单后，M03 需要检查 {@code iam_role_menu} 是否仍引用该
 * {@code code}，有引用则<strong>告警而不自动清理</strong>——自动删会让「某个角色突然
 * 少了一个菜单」，而管理员并不知道是谁改的；让人来判断更安全。
 *
 * <p>载荷带 {@code code} 而不是只带 {@code menuId}：角色-菜单关联按 {@code code}
 * 建立，订阅方拿到 id 还得再查一次。
 *
 * @param menuId     菜单标识
 * @param code       菜单编码
 * @param action     动作：{@code CREATE} / {@code UPDATE} / {@code DELETE}
 * @param occurredAt 发生时间
 */
public record MenuCatalogChangedEvent(long menuId, String code, String action, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param menuId 菜单标识
     * @param code   菜单编码
     * @param action 动作
     * @return 菜单目录变更事件
     */
    public static MenuCatalogChangedEvent of(long menuId, String code, String action) {
        return new MenuCatalogChangedEvent(menuId, code, action, Instant.now());
    }
}

package com.nexora.system.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.system.application.command.CreateMenuCommand;
import com.nexora.system.application.command.DeleteMenuCommand;
import com.nexora.system.application.command.UpdateMenuCommand;
import com.nexora.system.domain.SystemErrorCode;
import com.nexora.system.domain.event.MenuCatalogChangedEvent;
import com.nexora.system.domain.model.Menu;
import com.nexora.system.domain.model.MenuCode;
import com.nexora.system.domain.model.MenuType;
import com.nexora.system.domain.repository.MenuRepository;
import java.util.Locale;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 菜单写用例。
 *
 * <p>对应 {@code 04-api-contract.md} §2。菜单是<strong>平台级元数据</strong>：
 * 所有租户共用一份目录，因此本服务的方法不带 {@code tenantId}。
 *
 * <p><strong>刻意不提供改码接口</strong>（决策 D29）：{@code code} 是 M03
 * {@code iam_role_menu} 的关联键，改码会静默打断已有角色配置——某个角色会凭空
 * 少一个菜单，而改的人完全不知道。要改只能删了重建。
 */
@Service
public class MenuCommandService {

    /** 菜单变更动作，与 {@code 06-event-contract.md} §2.2 的 {@code action} 对齐。 */
    private static final String ACTION_CREATE = "CREATE";

    private static final String ACTION_UPDATE = "UPDATE";
    private static final String ACTION_DELETE = "DELETE";

    private final MenuRepository menuRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final AuditEventPublisher auditPublisher;

    /**
     * 构造服务。
     *
     * @param menuRepository 菜单仓储
     * @param eventPublisher 领域事件发布器
     * @param auditPublisher 审计发布器
     */
    public MenuCommandService(
            MenuRepository menuRepository,
            ApplicationEventPublisher eventPublisher,
            AuditEventPublisher auditPublisher) {
        this.menuRepository = menuRepository;
        this.eventPublisher = eventPublisher;
        this.auditPublisher = auditPublisher;
    }

    /**
     * 创建菜单。
     *
     * <p>编码重复直接拒绝，而不是依赖仓储的「存在即更新」：仓储的 upsert 语义是为了
     * 让菜单随发布重建时不打断角色配置，若应用层不先拦一道，「创建」会静默变成
     * 「覆盖别人的菜单」——这是最难排查的一类问题。
     *
     * @param command 创建命令
     * @return 新建的菜单
     * @throws NexoraException 编码重复、上级菜单不存在或违反菜单不变式
     */
    @Transactional
    public Menu createMenu(CreateMenuCommand command) {
        MenuCode code = MenuCode.of(command.code());
        if (menuRepository.existsByCode(code)) {
            throw new NexoraException(
                    SystemErrorCode.MENU_CODE_DUPLICATED, "菜单编码已存在：" + code.value());
        }
        Long parentId = command.parentId();
        if (parentId != null && menuRepository.findById(parentId).isEmpty()) {
            throw new NexoraException(
                    SystemErrorCode.MENU_NOT_FOUND, "上级菜单不存在，id=" + parentId);
        }
        Menu menu = Menu.of(
                null,
                parentId,
                code,
                command.name(),
                parseType(command.type()),
                command.path(),
                command.icon(),
                command.i18nKey(),
                command.permissionCode(),
                command.sortOrder(),
                command.visible());
        Menu saved = menuRepository.save(menu);
        publish(saved, ACTION_CREATE);
        CommandSupport.audit(
                auditPublisher,
                "system",
                "system.menu.create",
                String.valueOf(saved.id()),
                false,
                "创建菜单 " + code.value() + "（类型 " + saved.type() + "）");
        return saved;
    }

    /**
     * 修改菜单的可变属性（部分更新）。
     *
     * <p>编码与类型不可改（见类注释）。权限点可以改：它归 M03 定义，菜单只是引用它。
     * 但把 {@code MENU} / {@code BUTTON} 的权限点清空会被领域构造器拒绝——
     * 那会造出「看得见却进不去」的入口。
     *
     * @param menuId  菜单标识
     * @param command 修改命令，字段为 {@code null} 表示不修改
     * @return 修改后的菜单
     * @throws NexoraException 菜单不存在或修改后不满足不变式
     */
    @Transactional
    public Menu updateMenu(long menuId, UpdateMenuCommand command) {
        Menu menu = requireMenu(menuId);
        Menu updated = menu.update(
                command.name(),
                command.path(),
                command.icon(),
                command.i18nKey(),
                command.permissionCode(),
                command.sortOrder() == null ? menu.sortOrder() : command.sortOrder(),
                command.visible() == null ? menu.visible() : command.visible());
        Menu saved = menuRepository.save(updated);
        publish(saved, ACTION_UPDATE);
        CommandSupport.audit(
                auditPublisher,
                "system",
                "system.menu.update",
                String.valueOf(menuId),
                false,
                "修改菜单 " + saved.code().value());
        return saved;
    }

    /**
     * 删除菜单（高危，需二次确认）。
     *
     * <p>有下级就拒绝（{@code MENU_IN_USE}），不做级联删除：级联会让管理员在不知情
     * 的情况下丢掉整棵子树，而这些菜单同时被 M03 的角色配置引用着。
     *
     * @param menuId  菜单标识
     * @param command 删除命令
     * @throws NexoraException 菜单不存在、仍有下级或未二次确认
     */
    @Transactional
    public void deleteMenu(long menuId, DeleteMenuCommand command) {
        CommandSupport.requireConfirmed(command.confirmed(), "删除菜单");
        Menu menu = requireMenu(menuId);
        if (menuRepository.hasChildren(menuId)) {
            throw new NexoraException(
                    SystemErrorCode.MENU_IN_USE,
                    "菜单 " + menu.code().value() + " 仍有下级菜单，不可删除");
        }
        menuRepository.delete(menuId);
        // 发事件而不是直接清理 M03 的角色引用：让 M03 去判断是否有引用并告警，
        // 自动清理会静默改变别人的权限（06-event-contract.md §2.2）
        eventPublisher.publishEvent(
                MenuCatalogChangedEvent.of(menuId, menu.code().value(), ACTION_DELETE));
        CommandSupport.audit(
                auditPublisher,
                "system",
                "system.menu.delete",
                String.valueOf(menuId),
                true,
                "删除菜单 " + menu.code().value());
    }

    private Menu requireMenu(long menuId) {
        return menuRepository
                .findById(menuId)
                .orElseThrow(() -> new NexoraException(
                        SystemErrorCode.MENU_NOT_FOUND, "菜单不存在，id=" + menuId));
    }

    private void publish(Menu menu, String action) {
        eventPublisher.publishEvent(
                MenuCatalogChangedEvent.of(menu.id(), menu.code().value(), action));
    }

    private static MenuType parseType(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new NexoraException(SystemErrorCode.CONFIG_VALUE_INVALID, "菜单类型不能为空");
        }
        try {
            return MenuType.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException invalid) {
            throw new NexoraException(
                    SystemErrorCode.CONFIG_VALUE_INVALID,
                    "菜单类型只支持 DIRECTORY / MENU / BUTTON，实际：" + raw);
        }
    }
}

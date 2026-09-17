package com.nexora.system.adapter.output.persistence;

import static com.nexora.system.adapter.output.persistence.entity.table.MenuEntityTableDef.MENU_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.system.adapter.output.persistence.entity.MenuEntity;
import com.nexora.system.adapter.output.persistence.mapper.MenuMapper;
import com.nexora.system.domain.model.Menu;
import com.nexora.system.domain.model.MenuCode;
import com.nexora.system.domain.model.MenuType;
import com.nexora.system.domain.repository.MenuRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 菜单仓储实现（MyBatis-Flex）。
 *
 * <p>菜单是平台级元数据，<strong>查询不带 {@code tenantId}</strong>——所有租户共用一份目录。
 *
 * <p>按 {@code code} 做「存在即更新、不存在即插入」：{@code code} 是跨模块引用的稳定标识，
 * 也是唯一键；这样菜单随发布重建（甚至换 id）不会打断 M03 已建立的角色-菜单关联。
 *
 * <p><strong>必须显式指定 bean 名</strong>：M03 也有一份同名的
 * {@code com.nexora.iam.adapter.output.persistence.MenuRepositoryImpl}（菜单迁到本模块前的
 * 旧实现），两个 {@code @Repository} 用默认 bean 名会得到同一个名字
 * {@code menuRepositoryImpl}，组件扫描直接抛 {@code ConflictingBeanDefinitionException}
 * ——应用根本起不来。这与 M02/M03 对 {@code ModuleConfiguration}、
 * {@code CurrentOperatorResolver} 的处理是同一类问题、同一套解法：
 * <strong>后加入的模块负责消歧</strong>。请勿把这个名字「清理」掉。
 */
@Repository("systemMenuRepositoryImpl")
public class MenuRepositoryImpl implements MenuRepository {

    private final MenuMapper menuMapper;

    /**
     * 构造仓储实现。
     *
     * @param menuMapper 菜单 Mapper
     */
    public MenuRepositoryImpl(MenuMapper menuMapper) {
        this.menuMapper = menuMapper;
    }

    @Override
    public Menu save(Menu menu) {
        Instant now = Instant.now();
        MenuEntity existing = menuMapper.selectOneByQuery(byCode(menu.code().value()));
        if (existing == null) {
            MenuEntity entity = new MenuEntity();
            applyTo(entity, menu);
            entity.setCreatedAt(now);
            entity.setUpdatedAt(now);
            menuMapper.insert(entity);
            return toDomain(entity);
        }
        applyTo(existing, menu);
        existing.setUpdatedAt(now);
        menuMapper.update(existing, false);
        return toDomain(existing);
    }

    @Override
    public Optional<Menu> findById(long menuId) {
        return Optional.ofNullable(menuMapper.selectOneById(menuId)).map(MenuRepositoryImpl::toDomain);
    }

    @Override
    public Optional<Menu> findByCode(MenuCode code) {
        return Optional.ofNullable(menuMapper.selectOneByQuery(byCode(code.value())))
                .map(MenuRepositoryImpl::toDomain);
    }

    @Override
    public List<Menu> findAll() {
        QueryWrapper wrapper = QueryWrapper.create()
                .orderBy(MENU_ENTITY.PARENT_ID.asc(), MENU_ENTITY.SORT_ORDER.asc());
        return menuMapper.selectListByQuery(wrapper).stream()
                .map(MenuRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public boolean existsByCode(MenuCode code) {
        return menuMapper.selectCountByQuery(byCode(code.value())) > 0L;
    }

    @Override
    public boolean hasChildren(long menuId) {
        QueryWrapper wrapper =
                QueryWrapper.create().where(MENU_ENTITY.PARENT_ID.eq(menuId));
        return menuMapper.selectCountByQuery(wrapper) > 0L;
    }

    @Override
    public void delete(long menuId) {
        menuMapper.deleteById(menuId);
    }

    private static QueryWrapper byCode(String code) {
        return QueryWrapper.create().where(MENU_ENTITY.CODE.eq(code));
    }

    private static void applyTo(MenuEntity entity, Menu menu) {
        entity.setParentId(menu.parentId());
        entity.setCode(menu.code().value());
        entity.setName(menu.name());
        entity.setType(menu.type().name());
        entity.setPath(menu.path());
        entity.setIcon(menu.icon());
        entity.setI18nKey(menu.i18nKey());
        entity.setPermissionCode(menu.permissionCode());
        entity.setSortOrder(menu.sortOrder());
        entity.setVisible(menu.visible());
    }

    private static Menu toDomain(MenuEntity entity) {
        return Menu.of(
                entity.getId(),
                entity.getParentId(),
                MenuCode.of(entity.getCode()),
                entity.getName(),
                MenuType.valueOf(entity.getType()),
                entity.getPath(),
                entity.getIcon(),
                entity.getI18nKey(),
                entity.getPermissionCode(),
                entity.getSortOrder() == null ? 0 : entity.getSortOrder(),
                Boolean.TRUE.equals(entity.getVisible()));
    }
}

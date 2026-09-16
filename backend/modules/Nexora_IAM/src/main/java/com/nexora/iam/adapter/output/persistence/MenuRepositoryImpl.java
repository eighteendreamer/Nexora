package com.nexora.iam.adapter.output.persistence;

import static com.nexora.iam.adapter.output.persistence.entity.table.MenuEntityTableDef.MENU_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.iam.adapter.output.persistence.entity.MenuEntity;
import com.nexora.iam.adapter.output.persistence.mapper.MenuMapper;
import com.nexora.iam.domain.model.Menu;
import com.nexora.iam.domain.model.MenuCode;
import com.nexora.iam.domain.model.MenuType;
import com.nexora.iam.domain.model.PermissionCode;
import com.nexora.iam.domain.repository.MenuRepository;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 菜单仓储实现（MyBatis-Flex）。
 *
 * <p>按编码 upsert：{@code iam_menu} 的 {@code code} 是唯一键，
 * 因此「存在即更新、不存在即插入」既能保证幂等，又能让名称与排序随发布生效。
 */
@Repository
public class MenuRepositoryImpl implements MenuRepository {

    private final MenuMapper menuMapper;

    public MenuRepositoryImpl(MenuMapper menuMapper) {
        this.menuMapper = menuMapper;
    }

    @Override
    public Optional<Menu> findById(long menuId) {
        return Optional.ofNullable(menuMapper.selectOneById(menuId)).map(MenuRepositoryImpl::toDomain);
    }

    @Override
    public Optional<Menu> findByCode(MenuCode code) {
        QueryWrapper wrapper = QueryWrapper.create().where(MENU_ENTITY.CODE.eq(code.value()));
        return Optional.ofNullable(menuMapper.selectOneByQuery(wrapper))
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
    public List<Menu> findByCodes(Collection<MenuCode> codes) {
        if (codes == null || codes.isEmpty()) {
            return List.of();
        }
        QueryWrapper wrapper = QueryWrapper.create()
                .where(MENU_ENTITY.CODE.in(codes.stream().map(MenuCode::value).toList()));
        return menuMapper.selectListByQuery(wrapper).stream()
                .map(MenuRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public Menu save(Menu menu) {
        Instant now = Instant.now();
        MenuEntity existing = menuMapper.selectOneByQuery(
                QueryWrapper.create().where(MENU_ENTITY.CODE.eq(menu.code().value())));
        if (existing == null) {
            MenuEntity entity = new MenuEntity();
            entity.setParentId(menu.parentId());
            entity.setCode(menu.code().value());
            entity.setName(menu.name());
            entity.setType(menu.type().name());
            entity.setPath(menu.path());
            entity.setPermissionCode(
                    menu.permissionCode() == null ? null : menu.permissionCode().value());
            entity.setSortOrder(menu.sortOrder());
            entity.setCreatedAt(now);
            entity.setUpdatedAt(now);
            menuMapper.insert(entity);
            return new Menu(
                    entity.getId(),
                    entity.getParentId(),
                    menu.code(),
                    entity.getName(),
                    menu.type(),
                    entity.getPath(),
                    menu.permissionCode(),
                    entity.getSortOrder() == null ? 0 : entity.getSortOrder());
        }
        existing.setParentId(menu.parentId());
        existing.setName(menu.name());
        existing.setType(menu.type().name());
        existing.setPath(menu.path());
        existing.setPermissionCode(
                menu.permissionCode() == null ? null : menu.permissionCode().value());
        existing.setSortOrder(menu.sortOrder());
        existing.setUpdatedAt(now);
        menuMapper.update(existing);
        return new Menu(
                existing.getId(),
                existing.getParentId(),
                menu.code(),
                existing.getName(),
                menu.type(),
                existing.getPath(),
                menu.permissionCode(),
                existing.getSortOrder() == null ? 0 : existing.getSortOrder());
    }

    private static Menu toDomain(MenuEntity entity) {
        return new Menu(
                entity.getId(),
                entity.getParentId(),
                MenuCode.of(entity.getCode()),
                entity.getName(),
                MenuType.valueOf(entity.getType()),
                entity.getPath(),
                entity.getPermissionCode() == null
                        ? null
                        : PermissionCode.of(entity.getPermissionCode()),
                entity.getSortOrder() == null ? 0 : entity.getSortOrder());
    }
}

package com.nexora.system.domain.repository;

import com.nexora.system.domain.model.Menu;
import com.nexora.system.domain.model.MenuCode;
import java.util.List;
import java.util.Optional;

/**
 * 菜单仓储。
 *
 * <p>菜单是平台级元数据，**方法不带 {@code tenantId}**——所有租户共用一份目录。
 */
public interface MenuRepository {

    /**
     * 保存（存在则更新）。
     *
     * @param menu 菜单
     * @return 保存后的菜单
     */
    Menu save(Menu menu);

    /**
     * 按标识查询。
     *
     * @param menuId 菜单标识
     * @return 菜单，不存在时为空
     */
    Optional<Menu> findById(long menuId);

    /**
     * 按编码查询（M03 的角色-菜单关联按编码建立）。
     *
     * @param code 编码
     * @return 菜单，不存在时为空
     */
    Optional<Menu> findByCode(MenuCode code);

    /**
     * 查全部菜单（按层级与排序）。
     *
     * @return 菜单列表
     */
    List<Menu> findAll();

    /**
     * 编码是否已存在。
     *
     * @param code 编码
     * @return 存在返回 true
     */
    boolean existsByCode(MenuCode code);

    /**
     * 是否有下级菜单。
     *
     * @param menuId 菜单标识
     * @return 有下级返回 true
     */
    boolean hasChildren(long menuId);

    /**
     * 删除。
     *
     * @param menuId 菜单标识
     */
    void delete(long menuId);
}

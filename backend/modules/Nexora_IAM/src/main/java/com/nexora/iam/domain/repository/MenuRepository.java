package com.nexora.iam.domain.repository;

import com.nexora.iam.domain.model.Menu;
import com.nexora.iam.domain.model.MenuCode;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 菜单仓储。
 *
 * <p><strong>不带 {@code tenantId}</strong>：{@code iam_menu} 是平台级元数据
 * （决策 D3）。本模块只管「谁能看见」，菜单的展示配置归 M04 System。
 *
 * <p>没有 {@code register(Collection)} 这类批量入口：{@code iam_menu} 有自关联外键
 * （{@code fk_iam_menu_parent}），父节点必须先落库拿到主键，子节点才能引用。
 * 因此由调用方按父子顺序逐个 {@link #save(Menu)}，并用返回值的 {@code id}
 * 回填下一层的 {@code parentId}。
 */
public interface MenuRepository {

    /**
     * 按主键查询菜单。
     *
     * @param menuId 菜单标识
     * @return 菜单，不存在时为空
     */
    Optional<Menu> findById(long menuId);

    /**
     * 按编码查询菜单。
     *
     * @param code 菜单编码
     * @return 菜单，不存在时为空
     */
    Optional<Menu> findByCode(MenuCode code);

    /**
     * 查询全部菜单。
     *
     * @return 菜单列表，按上级与排序值有序
     */
    List<Menu> findAll();

    /**
     * 按编码批量查询菜单。
     *
     * @param codes 菜单编码集合
     * @return 菜单列表
     */
    List<Menu> findByCodes(Collection<MenuCode> codes);

    /**
     * 按编码幂等保存菜单：不存在则插入，存在则更新展示字段。
     *
     * <p>用 upsert 而非 insert：应用每次启动都会同步内置菜单树，
     * 重复启动不应报错，名称与排序变更也应随发布生效。
     *
     * @param menu 菜单
     * @return 保存后的菜单，已回填主键
     */
    Menu save(Menu menu);
}

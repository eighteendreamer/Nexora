package com.nexora.system.api;

import java.util.List;
import java.util.Optional;

/**
 * 菜单目录读取门面。
 *
 * <p>菜单是<strong>平台级元数据</strong>（所有租户共用一份），因此本门面的方法
 * <strong>不带 {@code tenantId}</strong>：它没有租户维度，多一个参数只会让调用方
 * 以为自己能读到「本租户的菜单」——那是 M03 按角色裁剪后的可见性，不是菜单目录本身。
 *
 * <p>需要「某用户能看见哪些菜单」时应走 M03 的 {@code IamQueryFacade#visibleMenus}：
 * 那需要角色与授权信息，属于权限模块的职责。
 *
 * <p>{@code code} 是跨模块引用的稳定标识（M03 的角色-菜单关联按它建立），
 * 因此跨模块引用一律用 {@link #findByCode}，不要用菜单标识——后者会随菜单重建而变化。
 */
public interface MenuCatalogFacade {

    /**
     * 查完整菜单树。
     *
     * <p>树由本模块组装：让每个调用方各拼一次树，等于把「孤儿节点怎么处理」
     * 这条规则复制到各处，迟早不一致。
     *
     * @return 根节点列表
     */
    List<MenuSnapshot> tree();

    /**
     * 按编码查菜单（含其下级子树）。
     *
     * @param code 菜单编码
     * @return 菜单快照，编码不存在或格式非法时为空
     */
    Optional<MenuSnapshot> findByCode(String code);
}

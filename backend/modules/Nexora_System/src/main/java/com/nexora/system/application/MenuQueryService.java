package com.nexora.system.application;

import com.nexora.system.application.query.MenuTreeNode;
import com.nexora.system.domain.model.Menu;
import com.nexora.system.domain.repository.MenuRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 菜单读用例。
 *
 * <p>对应 {@code 04-api-contract.md} §2。菜单是平台级元数据，方法不带 {@code tenantId}。
 */
@Service
@Transactional(readOnly = true)
public class MenuQueryService {

    private final MenuRepository menuRepository;

    /**
     * 构造服务。
     *
     * @param menuRepository 菜单仓储
     */
    public MenuQueryService(MenuRepository menuRepository) {
        this.menuRepository = menuRepository;
    }

    /**
     * 查菜单扁平列表。
     *
     * <p>与 {@link #menuTree()} 并存而不是二选一：管理界面的表格视图要扁平列表
     * （便于搜索与批量操作），侧栏与树形编辑器要嵌套结构。让前端自己把扁平列表
     * 拼成树，等于把「孤儿节点怎么处理」这条规则复制到前端——两处实现迟早不一致。
     *
     * @return 菜单列表
     */
    public List<Menu> listMenus() {
        return menuRepository.findAll();
    }

    /**
     * 查菜单树。
     *
     * <p>树由后端组装，{@code parentId} 指向不存在的菜单时该节点<strong>当根处理</strong>
     * 而不是被丢弃（见 {@code MenuTreeAssembler}）：管理界面少显示几条菜单，
     * 管理员根本无从发现。
     *
     * @return 根节点列表
     */
    public List<MenuTreeNode> menuTree() {
        return MenuTreeAssembler.build(menuRepository.findAll());
    }
}

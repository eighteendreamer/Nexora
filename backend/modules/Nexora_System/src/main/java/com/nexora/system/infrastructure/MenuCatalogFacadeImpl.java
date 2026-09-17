package com.nexora.system.infrastructure;

import com.nexora.system.api.MenuCatalogFacade;
import com.nexora.system.api.MenuSnapshot;
import com.nexora.system.application.MenuTreeAssembler;
import com.nexora.system.application.query.MenuTreeNode;
import com.nexora.system.domain.repository.MenuRepository;
import com.nexora.system.infrastructure.SysRedisCache.Entry;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 菜单目录读取门面实现。
 *
 * <p>菜单是平台级元数据，全平台共用一份，因此缓存只有<strong>一个键</strong>
 * （{@code nexora:sys:menu:0:tree}）：任何菜单变化都会改变整棵树，
 * 失效逻辑不需要区分增 / 改 / 删，也就不存在「漏失效某一类变更」的可能。
 *
 * <p>树由 {@link MenuTreeAssembler} 组装，本类只做「菜单 → 快照」的转换：
 * 拼树规则（尤其是「孤儿节点当根处理」）只允许有一处实现。
 *
 * <p>实现放在 {@code infrastructure} 而非 {@code application}：它依赖 Redis 缓存，
 * 而各模块的 {@code application} 层都只依赖领域端口，不引用基础设施。
 */
@Service
@Transactional(readOnly = true)
public class MenuCatalogFacadeImpl implements MenuCatalogFacade {

    private final MenuRepository menuRepository;
    private final SysRedisCache cache;

    /**
     * 构造门面实现。
     *
     * @param menuRepository 菜单仓储
     * @param cache          配置读缓存
     */
    public MenuCatalogFacadeImpl(MenuRepository menuRepository, SysRedisCache cache) {
        this.menuRepository = menuRepository;
        this.cache = cache;
    }

    @Override
    public List<MenuSnapshot> tree() {
        String cacheKey = SysCacheKeys.menuTree();
        Optional<Entry<List<MenuSnapshot>>> cached =
                cache.getList(cacheKey, MenuSnapshot[].class);
        if (cached.isPresent()) {
            Entry<List<MenuSnapshot>> entry = cached.get();
            return entry.present() ? entry.value() : List.of();
        }
        List<MenuSnapshot> loaded = MenuTreeAssembler.build(menuRepository.findAll()).stream()
                .map(MenuCatalogFacadeImpl::toSnapshot)
                .toList();
        // 空列表也是有效结果（菜单还没初始化），直接缓存
        cache.put(cacheKey, loaded);
        return loaded;
    }

    @Override
    public Optional<MenuSnapshot> findByCode(String code) {
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        String normalized = code.trim();
        return flatten(tree()).stream()
                .filter(node -> normalized.equals(node.code()))
                .findFirst();
    }

    /**
     * 把树摊平成列表（深度优先）。
     *
     * <p>从树上找而不是再查一次库：菜单树是缓存过的，走它既省一次查询，
     * 也保证 {@code findByCode} 与 {@link #tree()} 看到的是<strong>同一份数据</strong>——
     * 两者若各查各的，在失效窗口内可能给出互相矛盾的答案。
     *
     * @param roots 根节点列表
     * @return 全部节点
     */
    private static List<MenuSnapshot> flatten(List<MenuSnapshot> roots) {
        List<MenuSnapshot> all = new ArrayList<>();
        for (MenuSnapshot root : roots) {
            collect(root, all);
        }
        return all;
    }

    private static void collect(MenuSnapshot node, List<MenuSnapshot> collected) {
        collected.add(node);
        for (MenuSnapshot child : node.children()) {
            collect(child, collected);
        }
    }

    private static MenuSnapshot toSnapshot(MenuTreeNode node) {
        return new MenuSnapshot(
                node.id(),
                node.parentId(),
                node.code(),
                node.name(),
                node.type(),
                node.path(),
                node.icon(),
                node.i18nKey(),
                node.permissionCode(),
                node.sortOrder(),
                node.visible(),
                node.children().stream().map(MenuCatalogFacadeImpl::toSnapshot).toList());
    }
}

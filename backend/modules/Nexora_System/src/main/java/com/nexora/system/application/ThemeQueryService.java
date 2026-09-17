package com.nexora.system.application;

import com.nexora.system.domain.model.Theme;
import com.nexora.system.domain.model.ThemeCode;
import com.nexora.system.domain.repository.ThemeRepository;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 主题读用例。
 *
 * <p>对应 {@code 04-api-contract.md} §9。
 *
 * <p><strong>主题是两级配置，合并逻辑只在本类实现一处</strong>（与
 * {@code SystemConfigQueryService} 同一形态）：平台默认主题
 * （{@code tenantId = 0}）对所有租户可见，租户同码主题覆盖它。若只返回租户自己的行，
 * 新租户打开主题页会看到空列表——而启动时明明写入了一套默认主题。
 *
 * <p>同码时<strong>租户优先</strong>，且不返回「来源」标记：与系统参数不同，
 * 主题页没有「恢复默认」操作（契约 §9 未提供删除主题的接口），
 * 因此管理员不需要区分「这套主题是我改过的还是平台默认的」。
 */
@Service
@Transactional(readOnly = true)
public class ThemeQueryService {

    private final ThemeRepository themeRepository;

    /**
     * 构造服务。
     *
     * @param themeRepository 主题仓储
     */
    public ThemeQueryService(ThemeRepository themeRepository) {
        this.themeRepository = themeRepository;
    }

    /**
     * 查某租户可见的全部主题（平台默认 ∪ 租户覆盖，同码租户优先，按编码排序）。
     *
     * @param tenantId 租户标识，{@code 0} 表示平台默认
     * @return 主题列表
     */
    public List<Theme> listThemes(long tenantId) {
        Map<String, Theme> merged = new TreeMap<>();
        themeRepository
                .findAll(Theme.PLATFORM_TENANT_ID)
                .forEach(theme -> merged.put(theme.code().value(), theme));
        if (tenantId != Theme.PLATFORM_TENANT_ID) {
            themeRepository.findAll(tenantId).forEach(theme -> merged.put(theme.code().value(), theme));
        }
        return List.copyOf(merged.values());
    }

    /**
     * 查某租户下生效的单个主题（租户覆盖优先，回落平台默认）。
     *
     * <p>写用例依赖它判断「这套主题是否已存在」：契约 §9 只提供 {@code PUT}，
     * 没有新建主题的接口，因此对不存在的编码必须返回
     * {@link com.nexora.system.domain.SystemErrorCode#THEME_NOT_FOUND}，
     * 而不是凭空造一套主题——那等于绕开「主题由平台定义」这条约束。
     *
     * @param tenantId 租户标识
     * @param code     主题编码
     * @return 生效的主题，两处都不存在时为空
     */
    public Optional<Theme> findTheme(long tenantId, ThemeCode code) {
        if (tenantId != Theme.PLATFORM_TENANT_ID) {
            Optional<Theme> tenantLevel = themeRepository.find(tenantId, code);
            if (tenantLevel.isPresent()) {
                return tenantLevel;
            }
        }
        return themeRepository.find(Theme.PLATFORM_TENANT_ID, code);
    }
}

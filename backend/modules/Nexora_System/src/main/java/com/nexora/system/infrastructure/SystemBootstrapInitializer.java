package com.nexora.system.infrastructure;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.feature.FeatureFlagProperties;
import com.nexora.core.module.ModuleRegistry;
import com.nexora.core.module.NexoraModule;
import com.nexora.system.domain.model.ConfigKey;
import com.nexora.system.domain.model.ConfigValueType;
import com.nexora.system.domain.model.DictionaryCode;
import com.nexora.system.domain.model.DictionaryItem;
import com.nexora.system.domain.model.DictionaryType;
import com.nexora.system.domain.model.FeatureFlag;
import com.nexora.system.domain.model.FlagCode;
import com.nexora.system.domain.model.Menu;
import com.nexora.system.domain.model.MenuCode;
import com.nexora.system.domain.model.MenuType;
import com.nexora.system.domain.model.ModuleRegistration;
import com.nexora.system.domain.model.SystemConfig;
import com.nexora.system.domain.repository.DictionaryRepository;
import com.nexora.system.domain.repository.FeatureFlagRepository;
import com.nexora.system.domain.repository.MenuRepository;
import com.nexora.system.domain.repository.ModuleRegistrationRepository;
import com.nexora.system.domain.repository.SystemConfigRepository;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Nexora_System 启动初始化器。
 *
 * <p>应用就绪后把<strong>平台默认值</strong>（{@code tenant_id = 0}）与平台级元数据
 * 幂等补齐：
 * <ol>
 *   <li>系统参数、功能开关的平台默认值；</li>
 *   <li>内置字典类型与字典项；</li>
 *   <li>默认主题；</li>
 *   <li>模块注册信息（同步 M00 的 {@code ModuleRegistry}）；</li>
 *   <li>菜单初始数据。</li>
 * </ol>
 *
 * <p><strong>幂等且不覆盖已有值</strong>：每一项都「先查、缺则补」，绝不 upsert 覆盖。
 * 平台默认值可以被运维改（如把上传上限从 10MB 调到 20MB），租户也可能已经覆盖了它；
 * 若每次启动都按代码里的常量重写一遍，这些调整会在下次重启时被静默抹掉——
 * 而改的人根本不会想到要去查「是不是重启复原了」。
 *
 * <p><strong>为什么默认值放在代码而不是迁移脚本</strong>：这些值要能被运维改，
 * 迁移脚本只在版本升级时跑一次，而默认值清单会随版本演进（新增一个开关、
 * 调整上传上限）。放在这里，升级后自动补齐新增项，已有项不动。
 *
 * <p><strong>为什么必须显式失效缓存</strong>：Redis 的存活周期长于应用进程。
 * 上一次运行留下的「该键不存在」空值缓存或旧的菜单树，会让本次注册的默认值看不见
 * ——表现为「代码里明明有默认值，界面就是查不到」，重启也修不好（重启又写了一遍缓存）。
 *
 * <p><strong>失败即中断启动</strong>：平台默认值缺失会让所有租户的行为不确定，
 * 这种状态比启动失败更难排查，因此不吞异常（AGENTS.md：禁止吞错、静默降级）。
 * 唯一的例外是功能开关清单里的<strong>单个</strong>非法编码（见
 * {@link #registerPlatformFlags()}）：一个配置项拼错不该让整个平台起不来。
 */
@Component
public class SystemBootstrapInitializer {

    private static final Logger log = LoggerFactory.getLogger(SystemBootstrapInitializer.class);

    /** 初始化操作人，便于在审计与数据里与人工操作区分。 */
    private static final String SYSTEM_OPERATOR = "system";

    /** 平台保留租户标识，承载平台默认值。 */
    private static final long PLATFORM_TENANT_ID = SystemConfig.PLATFORM_TENANT_ID;

    /** 默认主题编码与变量（变量取值遵循 {@code 07-ui-pages.md} §1 的设计基线）。 */
    private static final String DEFAULT_THEME_CODE = "default";

    private static final String DEFAULT_THEME_VARIABLES =
            "{\"primaryColor\":\"#111827\",\"textColorBase\":\"#1F2937\","
                    + "\"textColor2\":\"#6B7280\",\"borderColor\":\"#E5E7EB\","
                    + "\"borderRadius\":\"6px\"}";

    /**
     * 平台默认系统参数清单。
     *
     * <p><strong>清单只在这里维护一处</strong>：新增默认值只改这个列表，
     * 不需要动迁移脚本，也不会覆盖已有值。
     */
    private static final List<SystemConfig> PLATFORM_CONFIGS = List.of(
            SystemConfig.of(
                    PLATFORM_TENANT_ID,
                    ConfigKey.of("storage.upload.max-size"),
                    "10485760",
                    ConfigValueType.NUMBER,
                    "单文件上传上限（字节）",
                    false,
                    true),
            SystemConfig.of(
                    PLATFORM_TENANT_ID,
                    ConfigKey.of("storage.upload.allowed-extensions"),
                    "png,jpg,jpeg,gif,pdf,doc,docx,xls,xlsx,ppt,pptx,txt,zip",
                    ConfigValueType.STRING,
                    "允许上传的文件扩展名（逗号分隔）",
                    false,
                    true));

    /**
     * 内置字典清单。
     *
     * <p>内置类型不可删除（可增删自己的项）：平台代码与各业务模块可能按编码引用它，
     * 删掉会让别人的下拉框变空。清单同样只在这里维护一处。
     */
    private static final List<DictionarySeed> BUILT_IN_DICTIONARIES = List.of(
            new DictionarySeed(
                    "PRIORITY",
                    "优先级",
                    List.of(
                            new DictionaryItemSeed("LOW", "低", "low", 10),
                            new DictionaryItemSeed("MEDIUM", "中", "medium", 20),
                            new DictionaryItemSeed("HIGH", "高", "high", 30),
                            new DictionaryItemSeed("URGENT", "紧急", "urgent", 40))),
            new DictionarySeed(
                    "YES_NO",
                    "是否",
                    List.of(
                            new DictionaryItemSeed("YES", "是", "true", 10),
                            new DictionaryItemSeed("NO", "否", "false", 20))));

    /**
     * 菜单初始数据：本模块自己的页面入口。
     *
     * <p>只登记<strong>已有接口</strong>的页面。主题 / 国际化 / 文件配置的页面在
     * {@code 07-ui-pages.md} 里已设计，但接口尚未交付——先登记菜单会造出一个点进去
     * 必然报错的入口，比暂时不显示更糟。它们的接口落地时在这里补一行即可。
     */
    private static final List<MenuSeed> INITIAL_MENUS = List.of(
            new MenuSeed("system", null, "系统管理", MenuType.DIRECTORY,
                    null, "Settings", "menu.system", null, 40, true),
            new MenuSeed("system:menus", "system", "菜单目录", MenuType.MENU,
                    "/system/menus", "ListTree", "menu.system.menus", "system:menu:view", 10, true),
            new MenuSeed("system:modules", "system", "模块管理", MenuType.MENU,
                    "/system/modules", "Blocks", "menu.system.modules", "system:module:view", 20, true),
            new MenuSeed("system:configs", "system", "系统参数", MenuType.MENU,
                    "/system/configs", "SlidersHorizontal", "menu.system.configs",
                    "system:config:view", 30, true),
            new MenuSeed("system:feature-flags", "system", "功能开关", MenuType.MENU,
                    "/system/feature-flags", "ToggleRight", "menu.system.featureFlags",
                    "system:config:view", 40, true),
            new MenuSeed("system:dictionaries", "system", "字典", MenuType.MENU,
                    "/system/dictionaries", "BookMarked", "menu.system.dictionaries",
                    "system:dictionary:view", 50, true),
            new MenuSeed("system:custom-fields", "system", "自定义字段", MenuType.MENU,
                    "/system/custom-fields", "ListPlus", "menu.system.customFields",
                    "system:custom-field:view", 60, true));

    private final SystemConfigRepository systemConfigRepository;
    private final FeatureFlagRepository featureFlagRepository;
    private final DictionaryRepository dictionaryRepository;
    private final MenuRepository menuRepository;
    private final ModuleRegistrationRepository moduleRegistrationRepository;
    private final JdbcTemplate jdbcTemplate;
    private final ModuleRegistry moduleRegistry;
    private final FeatureFlagProperties featureFlagProperties;
    private final SysRedisCache cache;

    /**
     * 构造初始化器。
     *
     * @param systemConfigRepository        系统参数仓储
     * @param featureFlagRepository         功能开关仓储
     * @param dictionaryRepository          字典仓储
     * @param menuRepository                菜单仓储
     * @param moduleRegistrationRepository  模块注册仓储
     * @param jdbcTemplate                  JDBC 模板（仅用于写 jsonb 列，见 {@link #ensureDefaultTheme()}）
     * @param moduleRegistry                模块注册中心（M00）
     * @param featureFlagProperties         平台开关配置（M00）
     * @param cache                         配置读缓存
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public SystemBootstrapInitializer(
            SystemConfigRepository systemConfigRepository,
            FeatureFlagRepository featureFlagRepository,
            DictionaryRepository dictionaryRepository,
            MenuRepository menuRepository,
            ModuleRegistrationRepository moduleRegistrationRepository,
            JdbcTemplate jdbcTemplate,
            ModuleRegistry moduleRegistry,
            FeatureFlagProperties featureFlagProperties,
            SysRedisCache cache) {
        this.systemConfigRepository = systemConfigRepository;
        this.featureFlagRepository = featureFlagRepository;
        this.dictionaryRepository = dictionaryRepository;
        this.menuRepository = menuRepository;
        this.moduleRegistrationRepository = moduleRegistrationRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.moduleRegistry = moduleRegistry;
        this.featureFlagProperties = featureFlagProperties;
        this.cache = cache;
    }

    /** 应用就绪后执行初始化；失败将中断启动。 */
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void initialize() {
        int configs = registerPlatformConfigs();
        int flags = registerPlatformFlags();
        int dictionaries = registerBuiltInDictionaries();
        boolean theme = ensureDefaultTheme();
        int modules = syncModuleRegistrations();
        int menus = ensureInitialMenus();
        log.info(
                "System 初始化完成：系统参数 {} 项，功能开关 {} 项，内置字典 {} 个，"
                        + "默认主题 {}，模块注册 {} 个，菜单 {} 条",
                configs,
                flags,
                dictionaries,
                theme ? "已建立" : "已存在",
                modules,
                menus);
    }

    // ------------------------------------------------------------ 平台默认值

    /**
     * 补齐平台默认系统参数（不覆盖已有值）。
     *
     * @return 新增条数
     */
    private int registerPlatformConfigs() {
        int created = 0;
        for (SystemConfig config : PLATFORM_CONFIGS) {
            if (systemConfigRepository.find(config.tenantId(), config.key()).isPresent()) {
                continue;
            }
            systemConfigRepository.save(config);
            created++;
        }
        return created;
    }

    /**
     * 把 M00 的全局开关配置同步为平台默认功能开关。
     *
     * <p><strong>以 {@code nexora.features.global} 为唯一来源</strong>，不在代码里另写
     * 一份清单：平台开关的权威定义是配置文件，抄一份到这里就会出现
     * 「改了配置但开关列表没变」或反过来的两处不一致。
     *
     * <p>单个编码格式非法时只记 WARN 并跳过，不中断启动：那是配置项拼写问题，
     * 不该让整个平台起不来（其余异常照旧向上抛，见类注释）。
     *
     * @return 新增条数
     */
    private int registerPlatformFlags() {
        int created = 0;
        for (Map.Entry<String, Boolean> entry : featureFlagProperties.getGlobal().entrySet()) {
            FlagCode code;
            try {
                code = FlagCode.of(entry.getKey());
            } catch (NexoraException malformed) {
                log.warn("平台开关编码非法，已跳过：code={}，原因={}",
                        entry.getKey(), malformed.getMessage());
                continue;
            }
            if (featureFlagRepository.find(PLATFORM_TENANT_ID, code).isPresent()) {
                continue;
            }
            featureFlagRepository.save(FeatureFlag.of(
                    PLATFORM_TENANT_ID, code, entry.getValue(), "平台开关，来自 nexora.features.global"));
            created++;
        }
        return created;
    }

    /**
     * 补齐内置字典类型与字典项（不覆盖已有值）。
     *
     * <p>字典项按编码逐条判断「缺则补」而不是整体重建：租户或运维可能已经调整过
     * 内置字典的项（改文案、改排序、停用某一项），整体重建会把它们全部抹掉。
     *
     * @return 新增的字典类型个数
     */
    private int registerBuiltInDictionaries() {
        int created = 0;
        for (DictionarySeed seed : BUILT_IN_DICTIONARIES) {
            DictionaryCode code = DictionaryCode.of(seed.code());
            Optional<DictionaryType> existing =
                    dictionaryRepository.findType(PLATFORM_TENANT_ID, code);
            DictionaryType type;
            if (existing.isPresent()) {
                type = existing.get();
            } else {
                type = dictionaryRepository.saveType(DictionaryType.of(
                        null, PLATFORM_TENANT_ID, code, seed.name(), "平台内置字典", true));
                created++;
            }
            ensureDictionaryItems(type.id(), seed);
            // Redis 的存活周期长于应用进程：上一次运行留下的空值缓存会让新类型查不到
            cache.evict(SysCacheKeys.dictionary(PLATFORM_TENANT_ID, seed.code()));
        }
        return created;
    }

    private void ensureDictionaryItems(long typeId, DictionarySeed seed) {
        List<DictionaryItem> existing = dictionaryRepository.findItems(PLATFORM_TENANT_ID, typeId);
        for (DictionaryItemSeed itemSeed : seed.items()) {
            boolean present = existing.stream()
                    .anyMatch(item -> itemSeed.code().equals(item.code()));
            if (present) {
                continue;
            }
            dictionaryRepository.saveItem(DictionaryItem.of(
                    null,
                    PLATFORM_TENANT_ID,
                    typeId,
                    itemSeed.code(),
                    itemSeed.label(),
                    itemSeed.value(),
                    itemSeed.sortOrder(),
                    true));
        }
    }

    /**
     * 补齐默认主题（不覆盖已有值）。
     *
     * <p><strong>这里用 {@code JdbcTemplate} 写裸 SQL，而不是走 {@code ThemeMapper}</strong>，
     * 原因有两个：
     * <ol>
     *   <li>领域层还没有 {@code ThemeRepository}（主题的接口尚未交付），而本次交付不允许
     *       改动 {@code domain/}；</li>
     *   <li>{@code sys_theme.variables} 是 {@code jsonb}，实体把它映射为 {@code String}，
     *       MyBatis-Flex 会按 {@code varchar} 绑定参数，PostgreSQL 直接拒绝
     *       （{@code column "variables" is of type jsonb but expression is of type
     *       character varying}）。这里用 {@code ?::jsonb} 显式转型。</li>
     * </ol>
     * 待主题的领域模型与仓储补齐后，本方法应改回走仓储。
     *
     * @return 是否新建
     */
    private boolean ensureDefaultTheme() {
        Integer existing = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM core.sys_theme WHERE tenant_id = ? AND theme_code = ?",
                Integer.class,
                PLATFORM_TENANT_ID,
                DEFAULT_THEME_CODE);
        if (existing != null && existing > 0) {
            return false;
        }
        Timestamp now = Timestamp.from(Instant.now());
        jdbcTemplate.update(
                "INSERT INTO core.sys_theme"
                        + " (tenant_id, theme_code, name, variables, is_default,"
                        + "  created_at, created_by, updated_at, updated_by)"
                        + " VALUES (?, ?, ?, ?::jsonb, ?, ?, ?, ?, ?)",
                PLATFORM_TENANT_ID,
                DEFAULT_THEME_CODE,
                "默认主题",
                DEFAULT_THEME_VARIABLES,
                true,
                now,
                SYSTEM_OPERATOR,
                now,
                SYSTEM_OPERATOR);
        return true;
    }

    // ------------------------------------------------------------ 平台元数据

    /**
     * 把 M00 的模块注册表同步到 {@code core.sys_module}（不覆盖已有启停状态）。
     *
     * <p><strong>不覆盖</strong>：运维停用过的模块必须保持停用，否则一次重启就会
     * 把停用「悄悄恢复」，而停用往往是因为该模块正在出问题。
     *
     * <p>额外补一条 {@code core} 记录：它是 M00 的核心模块描述符，不在
     * {@code nexora.modules} 配置里，但契约 §3 要求「停用 core 返回
     * {@code SYS_MODULE_CORE_IMMUTABLE}」——库里没有这条记录，那条规则就永远不可达。
     *
     * @return 新增条数
     */
    private int syncModuleRegistrations() {
        int created = 0;
        if (moduleRegistrationRepository.find(ModuleRegistration.CORE_MODULE).isEmpty()) {
            moduleRegistrationRepository.save(ModuleRegistration.of(
                    ModuleRegistration.CORE_MODULE, "Nexora_Core", "平台核心", 0, true, true));
            created++;
        }
        for (NexoraModule module : moduleRegistry.all()) {
            if (moduleRegistrationRepository.find(module.name()).isPresent()) {
                continue;
            }
            moduleRegistrationRepository.save(ModuleRegistration.of(
                    module.name(),
                    module.artifact(),
                    module.displayName(),
                    module.order(),
                    module.enabled(),
                    true));
            created++;
        }
        return created;
    }

    /**
     * 补齐菜单初始数据（不覆盖已有值）。
     *
     * <p><strong>不覆盖</strong>：菜单的名称、图标、排序、可见性都是运维可调项，
     * 每次启动按代码常量重写会把界面上的调整全部抹掉。因此已存在的菜单只取其标识
     * （下级要用），不改任何属性。
     *
     * <p>上级未建成时跳过下级而不是把它挂到根上：清单是静态的，出现这种情况说明
     * 清单本身写错了，挂到根上只会让错误看起来像是「多了一个顶级菜单」。
     *
     * @return 新增条数
     */
    private int ensureInitialMenus() {
        Map<String, Long> idByCode = new LinkedHashMap<>();
        int created = 0;
        for (MenuSeed seed : INITIAL_MENUS) {
            Long parentId = null;
            if (seed.parentCode() != null) {
                parentId = idByCode.get(seed.parentCode());
                if (parentId == null) {
                    log.warn("菜单初始数据的上级未建立，已跳过：code={}，上级={}",
                            seed.code(), seed.parentCode());
                    continue;
                }
            }
            Optional<Menu> existing = menuRepository.findByCode(MenuCode.of(seed.code()));
            if (existing.isPresent()) {
                idByCode.put(seed.code(), existing.get().id());
                continue;
            }
            Menu saved = menuRepository.save(Menu.of(
                    null,
                    parentId,
                    MenuCode.of(seed.code()),
                    seed.name(),
                    seed.type(),
                    seed.path(),
                    seed.icon(),
                    seed.i18nKey(),
                    seed.permissionCode(),
                    seed.sortOrder(),
                    seed.visible()));
            idByCode.put(seed.code(), saved.id());
            created++;
        }
        if (created > 0) {
            cache.evict(SysCacheKeys.menuTree());
        }
        return created;
    }

    // ------------------------------------------------------------ 清单条目

    /**
     * 内置字典条目。
     *
     * @param code  字典类型编码
     * @param name  字典类型名称
     * @param items 字典项
     */
    private record DictionarySeed(String code, String name, List<DictionaryItemSeed> items) {
    }

    /**
     * 内置字典项条目。
     *
     * @param code      项编码
     * @param label     展示文案
     * @param value     实际值
     * @param sortOrder 排序
     */
    private record DictionaryItemSeed(String code, String label, String value, int sortOrder) {
    }

    /**
     * 菜单初始数据条目。
     *
     * @param code           菜单编码
     * @param parentCode     上级菜单编码，顶级为 {@code null}
     * @param name           菜单名称
     * @param type           菜单类型
     * @param path           前端路由
     * @param icon           图标名
     * @param i18nKey        国际化 key
     * @param permissionCode 绑定权限点，目录类为 {@code null}
     * @param sortOrder      同级排序
     * @param visible        是否在侧栏显示
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    private record MenuSeed(
            String code,
            String parentCode,
            String name,
            MenuType type,
            String path,
            String icon,
            String i18nKey,
            String permissionCode,
            int sortOrder,
            boolean visible) {
    }
}

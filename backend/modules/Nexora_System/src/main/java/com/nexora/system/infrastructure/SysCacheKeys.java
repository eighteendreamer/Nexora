package com.nexora.system.infrastructure;

/**
 * 缓存键的唯一构造入口。
 *
 * <p>键格式 {@code nexora:sys:{类型}:{tenantId}:{键}}（{@code 01-module-design.md} §8）。
 * 集中在一处而不是各写各的字符串拼接：失效端与写入端必须拼出<strong>完全相同</strong>
 * 的键，拼错不会报错，只会让缓存永远失效不掉——表现为「改了配置但界面不更新」，
 * 而且重启才能恢复，极难定位。
 *
 * <p><strong>平台级数据一律用 {@code tenantId = 0}</strong>：菜单是平台元数据，
 * 平台默认值也落在租户 {@code 0}。这样「平台默认变更只需失效平台那一个键」是
 * 键格式本身就保证的，不需要遍历租户（{@code 06-event-contract.md} §5）。
 */
final class SysCacheKeys {

    /** 键前缀，与 M03 的 {@code iam:*} 键空间区分。 */
    private static final String PREFIX = "nexora:sys:";

    /** 平台保留租户标识，承载平台默认值。 */
    static final long PLATFORM_TENANT_ID = 0L;

    private SysCacheKeys() {
    }

    /**
     * 系统参数键。
     *
     * @param tenantId 租户标识
     * @param key      配置键
     * @return 缓存键
     */
    static String config(long tenantId, String key) {
        return build("config", tenantId, key);
    }

    /**
     * 功能开关键。
     *
     * @param tenantId 租户标识
     * @param code     开关编码
     * @return 缓存键
     */
    static String flag(long tenantId, String code) {
        return build("flag", tenantId, code);
    }

    /**
     * 字典键（按类型编码，与 {@code DictionaryChangedEvent} 的载荷粒度一致）。
     *
     * @param tenantId 租户标识
     * @param typeCode 字典类型编码
     * @return 缓存键
     */
    static String dictionary(long tenantId, String typeCode) {
        return build("dict", tenantId, typeCode);
    }

    /**
     * 自定义字段定义键（按业务对象类型，与事件载荷粒度一致）。
     *
     * @param tenantId   租户标识
     * @param entityType 业务对象类型
     * @return 缓存键
     */
    static String customField(long tenantId, String entityType) {
        return build("field", tenantId, entityType);
    }

    /**
     * 菜单树键。菜单是平台级元数据，租户维度固定为 {@code 0}。
     *
     * @return 缓存键
     */
    static String menuTree() {
        return build("menu", PLATFORM_TENANT_ID, "tree");
    }

    /**
     * 模块注册列表键。模块是平台级运维数据，租户维度固定为 {@code 0}。
     *
     * @return 缓存键
     */
    static String moduleList() {
        return build("module", PLATFORM_TENANT_ID, "all");
    }

    /**
     * 主题键（按主题编码，与 {@code ThemeChangedEvent} 的载荷粒度一致）。
     *
     * <p>⚠️ **主题读路径此前完全没有缓存**（O-6）：{@code ThemeChangedEvent} 有发布方
     * 但**零订阅方**，读的仍是数据库。现按本模块既有的「读缓存 + 变更精确失效」模式补齐。
     *
     * @param tenantId 租户标识
     * @param code     主题编码
     * @return 缓存键
     */
    static String theme(long tenantId, String code) {
        return build("theme", tenantId, code);
    }

    private static String build(String type, long tenantId, String key) {
        return PREFIX + type + ":" + tenantId + ":" + key;
    }
}

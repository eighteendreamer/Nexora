package com.nexora.artifact.infrastructure;

import com.nexora.core.config.ResolvedConfig;
import com.nexora.system.api.SystemConfigFacade;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * 本模块的配置读取（带默认值）—— 照 M12/M13/M14/M15/M17 的手法。
 *
 * <p><b>M04 不可用 → 默认值 + WARN</b>（读配置失败不能变成「登记不了制品」）；
 * <b>不缓存</b>（M04 已有缓存与失效链路 —— 再缓存一层会让「配置改了不生效」）。
 * 非法值（越界）<b>夹回默认 + WARN</b>（配置错不能变成业务错）。
 *
 * <h2>⚠️ 三个值都夹在硬上限以内</h2>
 * <p>配置只能<b>收紧</b>（{@code ArtifactConfigKeys} 的类注释）：
 * 读到比硬上限大的值 → 取硬上限 + WARN，而不是照单全收。
 */
@Component("artifactSettings")
public class ArtifactSettings {

    private static final Logger log = LoggerFactory.getLogger(ArtifactSettings.class);

    private final ObjectProvider<SystemConfigFacade> configFacadeProvider;

    /**
     * 构造。
     *
     * @param configFacadeProvider M04 系统配置门面（可选依赖）
     */
    public ArtifactSettings(ObjectProvider<SystemConfigFacade> configFacadeProvider) {
        this.configFacadeProvider = configFacadeProvider;
    }

    /**
     * 单文件上限（字节）。
     *
     * <p>⚠️ 配置键的单位是 <b>MiB</b>（{@code ArtifactConfigKeys.FILE_MAX_SIZE_MIB}
     * 的类注释解释了为什么不能直接配字节：M04 只有 {@code findInt}，
     * 而 {@code Integer.MAX_VALUE} 比 2 GiB 小 1）。
     *
     * @param tenantId 租户
     * @return 上限（{@code [1 MiB, 2 GiB]}）
     */
    public long maxSizeBytes(long tenantId) {
        int mib = readInt(
                tenantId,
                ArtifactConfigKeys.FILE_MAX_SIZE_MIB,
                ArtifactConfigKeys.DEFAULT_MAX_SIZE_MIB,
                ArtifactConfigKeys.HARD_MAX_SIZE_MIB,
                "制品单文件上限（MiB）");
        int safeMib = Math.min(mib, ArtifactConfigKeys.HARD_MAX_SIZE_MIB);
        return safeMib * ArtifactConfigKeys.BYTES_PER_MIB;
    }

    /**
     * 保留期上限（天）。
     *
     * @param tenantId 租户
     * @return 上限（{@code [1, 3650]}）
     */
    public int maxRetentionDays(long tenantId) {
        int value = readInt(
                tenantId,
                ArtifactConfigKeys.RETENTION_MAX_DAYS,
                ArtifactConfigKeys.DEFAULT_MAX_RETENTION_DAYS,
                ArtifactConfigKeys.HARD_MAX_RETENTION_DAYS,
                "制品保留期上限");
        return Math.min(value, ArtifactConfigKeys.HARD_MAX_RETENTION_DAYS);
    }

    /**
     * 分页上限（每页条数）。
     *
     * <p>⚠️ 它是<b>夹取</b>而不是 400 的右端：{@code pageSize} 不是业务形状
     * （{@code MEMORY.md} 4.16），传大了就少给几行，不该报错。
     *
     * @param tenantId 租户
     * @return 上限（{@code [1, 500]}）
     */
    public int pageMaxSize(long tenantId) {
        int value = readInt(
                tenantId,
                ArtifactConfigKeys.PAGE_MAX_SIZE,
                ArtifactConfigKeys.DEFAULT_PAGE_MAX_SIZE,
                ArtifactConfigKeys.HARD_PAGE_MAX_SIZE,
                "制品分页上限");
        return Math.min(value, ArtifactConfigKeys.HARD_PAGE_MAX_SIZE);
    }

    private int readInt(long tenantId, String key, int fallback, int max, String label) {
        SystemConfigFacade facade = configFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("系统配置模块不可用，{}回落默认值 {}（租户 {}）", label, fallback, tenantId);
            return fallback;
        }
        int value = facade.findInt(tenantId, key).map(ResolvedConfig::value).orElse(fallback);
        if (value < 1) {
            log.warn(
                    "{}配置非法（{}，必须 ≥1），已回落默认值 {}（租户 {}，键 {}）",
                    label, value, fallback, tenantId, key);
            return fallback;
        }
        return value;
    }
}

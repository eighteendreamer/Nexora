package com.nexora.monitor.infrastructure;

import com.nexora.core.config.ResolvedConfig;
import com.nexora.monitor.domain.model.Granularity;
import com.nexora.system.api.SystemConfigFacade;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * 本模块的配置读取（带默认值）—— {@code 00-scope} D9 的落点。
 *
 * <p>唯一的配置入口：保留期只从这里取，避免出现「有的地方会回落默认值、
 * 有的不会」——后者会让某个调用点在配置缺失时拿到 0，而
 * <strong>0 天保留期 = 把该租户的全部桶一次删空</strong>。
 *
 * <p><strong>M04 不可用时降级为默认值</strong>（{@code 01-module-design.md} §4.6.3
 * 的类别 ②）：配置是<strong>增强</strong>而非核心约束，拿不到就用产品默认值
 * （{@code §59} 的 30 / 180 / 730 天），并记 WARN。
 * ⚠️ 清理任务绝不因为「配置读不到」而停止——否则表会无限增长，
 * 而症状要到磁盘满了才出现。
 *
 * <p><strong>为什么不缓存</strong>：M04 的配置读取本身有缓存与失效链路
 * （{@code SysCacheInvalidationListener}），本模块再缓存一层会让「配置改了不生效」，
 * 而保留期变更必须尽快生效（与 M06 {@code ProjectSettings} / M07
 * {@code RequirementSettings} 同一理由）。
 */
@Component("monitorSettings")
public class MonitorSettings {

    private static final Logger log = LoggerFactory.getLogger(MonitorSettings.class);

    private final ObjectProvider<SystemConfigFacade> configFacadeProvider;

    /**
     * 构造配置读取器。
     *
     * @param configFacadeProvider M04 系统配置门面（可选依赖）
     */
    public MonitorSettings(ObjectProvider<SystemConfigFacade> configFacadeProvider) {
        this.configFacadeProvider = configFacadeProvider;
    }

    /**
     * 某档位的保留天数（租户级，未配置时回落到平台默认 / 产品默认）。
     *
     * <p>⚠️ 用 {@code switch} <strong>穷举</strong>三个档位而不是查一张映射表：
     * 将来 {@link Granularity} 若新增档位，这里会<strong>编译失败</strong>，
     * 逼着人明确它的保留期；而映射表漏一项只会静默返回 0——
     * 而 0 会走「全删」那条路（见 {@link #readRetentionDays} 的夹取）。
     *
     * @param tenantId    租户标识
     * @param granularity 档位
     * @return 保留天数（<strong>≥ 1</strong>）
     */
    public int retentionDays(long tenantId, Granularity granularity) {
        return switch (granularity) {
            case M5 -> readRetentionDays(
                    tenantId,
                    MonitorConfigKeys.RETENTION_M5_DAYS,
                    MonitorConfigKeys.DEFAULT_RETENTION_M5_DAYS);
            case H1 -> readRetentionDays(
                    tenantId,
                    MonitorConfigKeys.RETENTION_H1_DAYS,
                    MonitorConfigKeys.DEFAULT_RETENTION_H1_DAYS);
            case D1 -> readRetentionDays(
                    tenantId,
                    MonitorConfigKeys.RETENTION_D1_DAYS,
                    MonitorConfigKeys.DEFAULT_RETENTION_D1_DAYS);
        };
    }

    /**
     * cAdvisor 的监听端口（租户级；非法值回落默认 8080）。
     *
     * <p>⚠️ 它是<strong>租户级</strong>而不是「每台服务器可不同」：M10 的服务器记录
     * 没有「cAdvisor 端口」这个字段 —— 加它要改一个已交付模块的模型
     * （{@code 00-scope} §9.5 已登记为「将来若确有需要」的改动）。
     *
     * @param tenantId 租户标识
     * @return 端口（1–65535）
     */
    public int cadvisorPort(long tenantId) {
        SystemConfigFacade facade = configFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("系统配置模块不可用，cAdvisor 端口回落默认值 {}（租户 {}）",
                    MonitorConfigKeys.DEFAULT_CADVISOR_PORT, tenantId);
            return MonitorConfigKeys.DEFAULT_CADVISOR_PORT;
        }
        int port = facade.findInt(tenantId, MonitorConfigKeys.CADVISOR_PORT)
                .map(ResolvedConfig::value)
                .orElse(MonitorConfigKeys.DEFAULT_CADVISOR_PORT);
        if (port < 1 || port > 65535) {
            // ⚠️ 非法端口会让每次抓取都失败，而症状只是「容器页永远采不到」——
            //    留一行 WARN 指出真正的原因（配置写错了）。
            log.warn("cAdvisor 端口配置非法（{}，必须 1–65535），已回落默认值 {}（租户 {}）",
                    port, MonitorConfigKeys.DEFAULT_CADVISOR_PORT, tenantId);
            return MonitorConfigKeys.DEFAULT_CADVISOR_PORT;
        }
        return port;
    }

    /**
     * 读一个保留期天数并<strong>夹取到安全侧</strong>。
     *
     * <h2>⚠️⚠️ 为什么必须夹：{@code ≤ 0} 是「全删」</h2>
     * <p>清理的 cutoff 是 {@code now - days}。{@code days = 0} 时 cutoff 就是
     * <strong>此刻</strong> → {@code bucket_start < now} 对该租户该档位的
     * <strong>全部行</strong>成立 → <strong>一次删空</strong>。
     * 而这是<strong>不可逆</strong>的（没有备份链路）。
     * 因此非法值一律<strong>回落默认值并记 WARN</strong>——
     * 与「缺省值选安全的一侧」同一条判据（{@code MEMORY.md} 4.16）。
     *
     * <p>⚠️ <strong>只夹低侧</strong>：偏大（保留更久）是<strong>安全</strong>方向——
     * 代价只是磁盘占用更多，而那是租户自己的选择。
     *
     * @param tenantId    租户标识
     * @param key         配置键
     * @param defaultDays 默认天数（{@code §59} 的产品决策）
     * @return 安全的天数（<strong>≥ 1</strong>）
     */
    private int readRetentionDays(long tenantId, String key, int defaultDays) {
        SystemConfigFacade facade = configFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("系统配置模块不可用，保留期 {} 回落默认值 {} 天（租户 {}）", key, defaultDays, tenantId);
            return defaultDays;
        }
        int days = facade.findInt(tenantId, key)
                .map(ResolvedConfig::value)
                .orElse(defaultDays);
        if (days <= 0) {
            // ⚠️ 这行 WARN 是「配置错了」的唯一信号 —— 不夹取的话，症状是
            //    「某个租户的历史曲线突然全没了」，而那看起来像数据被误删。
            log.warn("保留期 {} 的值非法（{} 天，必须 ≥ 1），已回落默认值 {} 天（租户 {}）",
                    key, days, defaultDays, tenantId);
            return defaultDays;
        }
        return days;
    }
}

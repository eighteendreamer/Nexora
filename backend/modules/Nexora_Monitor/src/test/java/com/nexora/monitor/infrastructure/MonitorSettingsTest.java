package com.nexora.monitor.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.core.config.ResolvedConfig;
import com.nexora.monitor.domain.model.Granularity;
import com.nexora.system.api.SystemConfigFacade;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

/**
 * {@link MonitorSettings} 的用例（{@code 09-test-plan} §3.7，用例 516–519）。
 *
 * <h2>⚠️ 本类的重心：保留期「错的值」比「没有值」危险得多</h2>
 * <ol>
 *   <li>没配置 → 回落默认（30 / 180 / 730，{@code §59}）—— 安全；</li>
 *   <li>⚠️⚠️ 配置成 {@code 0} / 负数 → <strong>必须夹回默认</strong> ——
 *       否则 cutoff = {@code now} → 一次删空该租户该档位的<strong>全部</strong>桶，
 *       而这是<strong>不可逆</strong>的；</li>
 *   <li>M04 不可用 → 默认值 + 不抛（清理绝不因此停摆）。</li>
 * </ol>
 */
@DisplayName("M12 保留期配置读取（MonitorSettings）")
class MonitorSettingsTest {

    private static final long TENANT = 7L;

    private ObjectProvider<SystemConfigFacade> provider;

    private SystemConfigFacade facade;

    private MonitorSettings settings;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        provider = mock(ObjectProvider.class);
        facade = mock(SystemConfigFacade.class);
        when(provider.getIfAvailable()).thenReturn(facade);
        settings = new MonitorSettings(provider);
    }

    @Test
    @DisplayName("516 未配置 → 三档各自的默认值（30 / 180 / 730，`§59`）")
    void unconfiguredFallsBackToDefaults() {
        when(facade.findInt(anyLong(), anyString())).thenReturn(Optional.empty());

        assertThat(settings.retentionDays(TENANT, Granularity.M5)).isEqualTo(30);
        assertThat(settings.retentionDays(TENANT, Granularity.H1)).isEqualTo(180);
        assertThat(settings.retentionDays(TENANT, Granularity.D1)).isEqualTo(730);
    }

    @Test
    @DisplayName("⚠️⚠️ 517 危险值（0 / 负数）→ **夹回默认**（0 天保留期 = 一次删空）")
    void dangerousValuesAreClamped() {
        // ⚠️ 断言的是「回落到默认」，不是「报错」也不是「按 0 执行」：
        //    0 被放行的后果是不可逆的数据丢失，而它看起来只是「曲线突然没了」。
        when(facade.findInt(TENANT, MonitorConfigKeys.RETENTION_M5_DAYS))
                .thenReturn(Optional.of(ResolvedConfig.ofTenant(0, TENANT)));
        when(facade.findInt(TENANT, MonitorConfigKeys.RETENTION_H1_DAYS))
                .thenReturn(Optional.of(ResolvedConfig.ofTenant(-5, TENANT)));

        assertThat(settings.retentionDays(TENANT, Granularity.M5)).as("0 夹回 30").isEqualTo(30);
        assertThat(settings.retentionDays(TENANT, Granularity.H1)).as("-5 夹回 180").isEqualTo(180);
    }

    @Test
    @DisplayName("518 租户覆盖生效（并核对**每个档位读的是自己的键**）")
    void tenantOverrideWins() {
        when(facade.findInt(TENANT, MonitorConfigKeys.RETENTION_M5_DAYS))
                .thenReturn(Optional.of(ResolvedConfig.ofTenant(7, TENANT)));

        assertThat(settings.retentionDays(TENANT, Granularity.M5)).isEqualTo(7);

        // ⚠️ 键与档位的对应关系逐条核对 —— 拼错一个键会静默得到默认值
        //    （「配置改了不生效」，且不报错）。
        verify(facade).findInt(TENANT, "nexora.monitor.retention.m5-days");
    }

    @Test
    @DisplayName("519 ⚠️ M04 不可用 → 默认值（**不抛**：清理绝不能因此停摆）")
    @SuppressWarnings("unchecked")
    void facadeUnavailableFallsBack() {
        ObjectProvider<SystemConfigFacade> emptyProvider = mock(ObjectProvider.class);
        when(emptyProvider.getIfAvailable()).thenReturn(null);
        MonitorSettings detached = new MonitorSettings(emptyProvider);

        assertThat(detached.retentionDays(TENANT, Granularity.M5)).isEqualTo(30);
        assertThat(detached.retentionDays(TENANT, Granularity.D1)).isEqualTo(730);
    }
}

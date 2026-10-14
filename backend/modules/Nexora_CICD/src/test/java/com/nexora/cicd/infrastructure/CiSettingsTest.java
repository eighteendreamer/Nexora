package com.nexora.cicd.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.nexora.core.config.ResolvedConfig;
import com.nexora.system.api.SystemConfigFacade;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

/**
 * {@link CiSettings} 的用例（{@code 09-test-plan.md} §3.6，用例 1146–1155）。
 *
 * <h2>⚠️ 本类的重心：「错的值」比「没有值」危险</h2>
 * <ol>
 *   <li>没配置 → 回落默认（30 / 600 / 3 / 256）——安全；</li>
 *   <li>⚠️ 非法值（0 / 负数 / 超上界）→ <strong>夹回默认</strong>——
 *       {@code retention-days=0} 会被清理任务理解成「保留 0 天」= <strong>一次删空全部 run</strong>
 *       （不可逆）；{@code step.timeout-seconds>600} 会撞 M10 门面的硬约束（D1）；</li>
 *   <li>M04 不可用 → 默认值 + 不抛（<strong>触发与执行绝不因「配置读不到」而失败</strong>）。</li>
 * </ol>
 */
@DisplayName("M14 配置读取（CiSettings）")
class CiSettingsTest {

    private static final long TENANT = 7L;

    private ObjectProvider<SystemConfigFacade> provider;

    private SystemConfigFacade facade;

    private CiSettings settings;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        provider = mock(ObjectProvider.class);
        facade = mock(SystemConfigFacade.class);
        when(provider.getIfAvailable()).thenReturn(facade);
        settings = new CiSettings(provider);
    }

    /** 让指定键返回指定值（其余键未配置）。 */
    private void 配置(String key, int value) {
        when(facade.findInt(TENANT, key)).thenReturn(Optional.of(ResolvedConfig.ofTenant(value, TENANT)));
    }

    @Test
    @DisplayName("1146 未配置 → 四个键各自的缺省值（30 / 600 / 3 / 256）")
    void 未配置回落缺省() {
        when(facade.findInt(anyLong(), anyString())).thenReturn(Optional.empty());

        assertThat(settings.runRetentionDays(TENANT)).isEqualTo(30);
        assertThat(settings.stepTimeoutSeconds(TENANT)).isEqualTo(600);
        assertThat(settings.maxConcurrentRuns(TENANT)).isEqualTo(3);
        assertThat(settings.logSegmentMaxKb(TENANT)).isEqualTo(256);
    }

    @Test
    @DisplayName("1147 合法配置 → 原样采用（键名逐一对上——读错键会回落到缺省而断言失败）")
    void 合法配置原样采用() {
        配置(CiConfigKeys.RUN_RETENTION_DAYS, 7);
        配置(CiConfigKeys.STEP_TIMEOUT_SECONDS, 120);
        配置(CiConfigKeys.RUN_MAX_CONCURRENT, 8);
        配置(CiConfigKeys.LOG_SEGMENT_MAX_KB, 64);

        assertThat(settings.runRetentionDays(TENANT)).isEqualTo(7);
        assertThat(settings.stepTimeoutSeconds(TENANT)).isEqualTo(120);
        assertThat(settings.maxConcurrentRuns(TENANT)).isEqualTo(8);
        assertThat(settings.logSegmentMaxKb(TENANT)).isEqualTo(64);
    }

    @Test
    @DisplayName("1148–1150 ⚠️ 危险值（0 / 负数 / 超上界）→ 夹回缺省（不是报错、不是按错值执行）")
    void 危险值夹回缺省() {
        配置(CiConfigKeys.RUN_RETENTION_DAYS, 0);
        配置(CiConfigKeys.STEP_TIMEOUT_SECONDS, -5);
        配置(CiConfigKeys.RUN_MAX_CONCURRENT, 999);
        配置(CiConfigKeys.LOG_SEGMENT_MAX_KB, 0);

        assertThat(settings.runRetentionDays(TENANT)).isEqualTo(30);
        assertThat(settings.stepTimeoutSeconds(TENANT)).isEqualTo(600);
        assertThat(settings.maxConcurrentRuns(TENANT)).isEqualTo(3);
        assertThat(settings.logSegmentMaxKb(TENANT)).isEqualTo(256);
    }

    @Test
    @DisplayName("1151–1152 上界是闭区间：600 / 365 / 32 / 4096 合法，+1 即夹回")
    void 上界含端点() {
        配置(CiConfigKeys.STEP_TIMEOUT_SECONDS, CiConfigKeys.MAX_STEP_TIMEOUT_SECONDS);
        配置(CiConfigKeys.RUN_RETENTION_DAYS, CiConfigKeys.MAX_RUN_RETENTION_DAYS);
        配置(CiConfigKeys.RUN_MAX_CONCURRENT, CiConfigKeys.MAX_RUN_MAX_CONCURRENT);
        配置(CiConfigKeys.LOG_SEGMENT_MAX_KB, CiConfigKeys.MAX_LOG_SEGMENT_MAX_KB);

        assertThat(settings.stepTimeoutSeconds(TENANT)).isEqualTo(600);
        assertThat(settings.runRetentionDays(TENANT)).isEqualTo(365);
        assertThat(settings.maxConcurrentRuns(TENANT)).isEqualTo(32);
        assertThat(settings.logSegmentMaxKb(TENANT)).isEqualTo(4096);

        配置(CiConfigKeys.STEP_TIMEOUT_SECONDS, CiConfigKeys.MAX_STEP_TIMEOUT_SECONDS + 1);
        配置(CiConfigKeys.RUN_RETENTION_DAYS, CiConfigKeys.MAX_RUN_RETENTION_DAYS + 1);
        配置(CiConfigKeys.RUN_MAX_CONCURRENT, CiConfigKeys.MAX_RUN_MAX_CONCURRENT + 1);
        配置(CiConfigKeys.LOG_SEGMENT_MAX_KB, CiConfigKeys.MAX_LOG_SEGMENT_MAX_KB + 1);

        assertThat(settings.stepTimeoutSeconds(TENANT)).isEqualTo(600);
        assertThat(settings.runRetentionDays(TENANT)).isEqualTo(30);
        assertThat(settings.maxConcurrentRuns(TENANT)).isEqualTo(3);
        assertThat(settings.logSegmentMaxKb(TENANT)).isEqualTo(256);
    }

    @Test
    @DisplayName("1153–1155 M04 不可用（ObjectProvider 空）→ 缺省 + **不抛**（执行绝不因此失败）")
    void m04不可用回落缺省不抛() {
        when(provider.getIfAvailable()).thenReturn(null);

        assertThat(settings.runRetentionDays(TENANT)).isEqualTo(30);
        assertThat(settings.stepTimeoutSeconds(TENANT)).isEqualTo(600);
        assertThat(settings.maxConcurrentRuns(TENANT)).isEqualTo(3);
        assertThat(settings.logSegmentMaxKb(TENANT)).isEqualTo(256);
    }

    @Test
    @DisplayName("1155 缺省值本身满足自己的约束（缺省不会撞上界——常量自洽）")
    void 缺省常量自洽() {
        assertThat(CiConfigKeys.DEFAULT_RUN_RETENTION_DAYS)
                .isBetween(1, CiConfigKeys.MAX_RUN_RETENTION_DAYS);
        assertThat(CiConfigKeys.DEFAULT_STEP_TIMEOUT_SECONDS)
                .isBetween(1, CiConfigKeys.MAX_STEP_TIMEOUT_SECONDS);
        assertThat(CiConfigKeys.DEFAULT_RUN_MAX_CONCURRENT)
                .isBetween(1, CiConfigKeys.MAX_RUN_MAX_CONCURRENT);
        assertThat(CiConfigKeys.DEFAULT_LOG_SEGMENT_MAX_KB)
                .isBetween(1, CiConfigKeys.MAX_LOG_SEGMENT_MAX_KB);
    }
}

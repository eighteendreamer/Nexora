package com.nexora.monitor.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.monitor.domain.model.Granularity;
import com.nexora.monitor.domain.port.MetricQueryPort;
import com.nexora.monitor.domain.port.TenantDirectoryPort;
import com.nexora.monitor.domain.repository.MetricRollupRepository;
import com.nexora.monitor.infrastructure.MonitorSettings;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * 保留期清理循环的用例（{@code 09-test-plan} §3.7，用例 520–521）。
 *
 * <h2>⚠️ 这里钉的是「<u>每个租户用自己的保留期</u>」—— 它就长在 cutoff 里</h2>
 * <p>「逐租户」这件事在结果上只有一个可观察差异：<strong>两个租户的 cutoff 不同</strong>。
 * 因此本类逐一断言 {@code deleteOlderThan(租户, 档位, 期望的 cutoff)} ——
 * 而不是只看「调了 6 次」。⚠️ 后者在「两个租户共用同一份保留期」的实现下
 * <strong>同样会绿</strong>，而那正是 D9 落地前的老行为（{@code MEMORY.md} 5.10：
 * 让两条路径产生不同结果再看观测）。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("M12 保留期清理循环（MetricRollupService.purgeExpired）")
class MetricRollupServiceTest {

    private static final Instant NOW = Instant.parse("2026-10-12T12:00:00Z");

    private static final long TENANT_A = 1L;

    private static final long TENANT_B = 2L;

    @Mock
    private MetricQueryPort queryPort;

    @Mock
    private MetricRollupRepository rollupRepository;

    @Mock
    private TenantDirectoryPort tenantDirectory;

    @Mock
    private MonitorSettings settings;

    private MetricRollupService service;

    @BeforeEach
    void setUp() {
        service = new MetricRollupService(queryPort, rollupRepository, tenantDirectory, settings);
    }

    @Test
    @DisplayName("520 ⭐ 逐租户 × 逐档清理，cutoff 用**各租户自己的**保留期")
    void purgeUsesPerTenantRetention() {
        when(rollupRepository.findTenantIds()).thenReturn(List.of(TENANT_A, TENANT_B));
        // A：平台默认（30 / 180 / 730）；B：租户自定义（5 / 10 / 20）
        when(settings.retentionDays(TENANT_A, Granularity.M5)).thenReturn(30);
        when(settings.retentionDays(TENANT_A, Granularity.H1)).thenReturn(180);
        when(settings.retentionDays(TENANT_A, Granularity.D1)).thenReturn(730);
        when(settings.retentionDays(TENANT_B, Granularity.M5)).thenReturn(5);
        when(settings.retentionDays(TENANT_B, Granularity.H1)).thenReturn(10);
        when(settings.retentionDays(TENANT_B, Granularity.D1)).thenReturn(20);
        when(rollupRepository.deleteOlderThan(anyLong(), any(), any())).thenReturn(3);

        int deleted = service.purgeExpired(NOW);

        assertThat(deleted).as("2 租户 × 3 档 × 每次 3 行").isEqualTo(18);
        // ⚠️ 两个租户的 M5 cutoff **不同**（30 天 vs 5 天）——
        //    这正是「不能用一个全局 cutoff 一次删完」的证据。
        verify(rollupRepository)
                .deleteOlderThan(TENANT_A, Granularity.M5, NOW.minus(30, ChronoUnit.DAYS));
        verify(rollupRepository)
                .deleteOlderThan(TENANT_A, Granularity.D1, NOW.minus(730, ChronoUnit.DAYS));
        verify(rollupRepository)
                .deleteOlderThan(TENANT_B, Granularity.M5, NOW.minus(5, ChronoUnit.DAYS));
        verify(rollupRepository)
                .deleteOlderThan(TENANT_B, Granularity.D1, NOW.minus(20, ChronoUnit.DAYS));
    }

    @Test
    @DisplayName("521 没有任何租户的数据 → 0 次删除（空转不是错误）")
    void noTenantsMeansNoop() {
        when(rollupRepository.findTenantIds()).thenReturn(List.of());

        assertThat(service.purgeExpired(NOW)).isZero();
        verify(rollupRepository, never()).deleteOlderThan(anyLong(), any(), any());
    }
}

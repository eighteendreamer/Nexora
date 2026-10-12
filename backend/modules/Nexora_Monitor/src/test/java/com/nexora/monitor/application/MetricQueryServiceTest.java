package com.nexora.monitor.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.monitor.domain.model.AlertState;
import com.nexora.monitor.domain.model.Granularity;
import com.nexora.monitor.domain.model.MetricBucket;
import com.nexora.monitor.domain.model.MetricKind;
import com.nexora.monitor.domain.model.MetricValue;
import com.nexora.monitor.domain.port.MetricQueryPort;
import com.nexora.monitor.domain.port.ServerDirectoryPort;
import com.nexora.monitor.domain.repository.AlertRepository;
import com.nexora.monitor.domain.repository.MetricRollupRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * {@link MetricQueryService} 的用例（{@code 09-test-plan.md} 用例 364–368）。
 *
 * <h2>⚠️ 本类的重心：**「请求的问题」与「世界的状态」要分得开**</h2>
 * <p>参数不合法 → 400（{@link NexoraException}）；
 * <strong>窗口内没有数据 → 空序列，不是异常</strong>
 * （{@code 04} §4.1 逐字：报 404 会让前端把它当异常）。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("M12 指标查询（09-test-plan 用例 364–368）")
class MetricQueryServiceTest {

    private static final Instant TO = Instant.parse("2026-10-12T04:00:00Z");
    private static final Instant FROM = TO.minusSeconds(86_400);

    @Mock
    private MetricRollupRepository rollupRepository;

    @Mock
    private MetricQueryPort queryPort;

    @Mock
    private ServerDirectoryPort serverDirectory;

    @Mock
    private AlertRepository alertRepository;

    private MetricQueryService service;

    @BeforeEach
    void setUp() {
        service = new MetricQueryService(rollupRepository, queryPort, serverDirectory, alertRepository);
    }

    @Test
    @DisplayName("364 `maxPoints` 与 `granularity` 同时给 → 拒绝（否则「按哪个选档」没有唯一答案）")
    void rejectsBothMaxPointsAndGranularity() {
        assertThatThrownBy(() -> service.series(
                        1L, 7L, MetricKind.CPU_USAGE, null, FROM, TO, 500, Granularity.M5))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("365 `maxPoints` 越界 → 拒绝（经选档器）")
    void rejectsMaxPointsOutOfRange() {
        assertThatThrownBy(() -> service.series(
                        1L, 7L, MetricKind.CPU_USAGE, null, FROM, TO, 2001, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("366 `from >= to` → 拒绝（相等也不行）")
    void rejectsInvalidRange() {
        assertThatThrownBy(() -> service.series(
                        1L, 7L, MetricKind.CPU_USAGE, null, TO, TO, 500, null))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> service.series(
                        1L, 7L, MetricKind.CPU_USAGE, null, TO, FROM, 500, null))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("⚠️ 需要维度的指标**必须**给 dimension（不给会得到一条混了所有挂载点的曲线，且不报错）")
    void requiresDimensionWhenKindNeedsIt() {
        assertThatThrownBy(() -> service.series(
                        1L, 7L, MetricKind.DISK_USED, null, FROM, TO, 500, null))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> service.series(
                        1L, 7L, MetricKind.DISK_USED, "  ", FROM, TO, 500, null))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("⚠️ 不需要维度的指标**不接受** dimension（两个方向都查）")
    void rejectsDimensionWhenKindDoesNotNeedIt() {
        assertThatThrownBy(() -> service.series(
                        1L, 7L, MetricKind.CPU_USAGE, "/data", FROM, TO, 500, null))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("367/368 响应里**回显** `granularity` 与 `aggregation`")
    void echoesGranularityAndAggregation() {
        when(rollupRepository.findSeries(
                        anyLong(), anyLong(), any(), any(), any(), any(), any()))
                .thenReturn(List.of());

        MetricQueryService.MetricSeries counter = service.series(
                1L, 7L, MetricKind.NETWORK_RX, "eth0", FROM, TO, 500, null);

        assertThat(counter.granularity())
                .as("服务端按 maxPoints 选档 —— 客户端必须知道拿到的是哪一档")
                .isEqualTo(Granularity.M5);
        assertThat(counter.aggregation())
                .as("计数器的值是**速率**（已差分），前端不能再做累计类处理")
                .isEqualTo("COUNTER");
        assertThat(counter.unit()).isEqualTo("B/s");

        MetricQueryService.MetricSeries gauge = service.series(
                1L, 7L, MetricKind.CPU_USAGE, null, FROM, TO, 500, null);
        assertThat(gauge.aggregation()).isEqualTo("GAUGE");
    }

    @Test
    @DisplayName("⚠️⚠️ 窗口内**没有数据** → 返回空序列，**不抛异常**（「世界的状态」不是「请求的问题」）")
    void emptyWindowIsNotAnError() {
        when(rollupRepository.findSeries(
                        anyLong(), anyLong(), any(), any(), any(), any(), any()))
                .thenReturn(List.of());

        MetricQueryService.MetricSeries series = service.series(
                1L, 7L, MetricKind.CPU_USAGE, null, FROM, TO, 500, null);

        assertThat(series.points()).isEmpty();
    }

    @Test
    @DisplayName("显式档位被原样采用（不回退到选档器）")
    void explicitGranularityIsHonoured() {
        when(rollupRepository.findSeries(
                        anyLong(), anyLong(), any(), any(), any(), any(), any()))
                .thenReturn(List.of(MetricBucket.emptyOf(0L)));

        MetricQueryService.MetricSeries series = service.series(
                1L, 7L, MetricKind.CPU_USAGE, null, FROM, TO, null, Granularity.D1);

        assertThat(series.granularity()).isEqualTo(Granularity.D1);
        assertThat(series.points()).hasSize(1);
    }

    @Test
    @DisplayName("总览：告警计数**四个键都在**（仓储只返回有数据的状态，补零在这一处）")
    void overviewPadsAlertCounts() {
        when(serverDirectory.page(anyLong(), any(Integer.class), any(Integer.class)))
                .thenReturn(List.of());
        when(alertRepository.countByState(anyLong())).thenReturn(Map.of(AlertState.FIRING, 2L));

        MetricQueryService.Overview overview = service.overview(1L);

        assertThat(overview.alertCounts()).containsKeys(
                AlertState.OK, AlertState.PENDING, AlertState.FIRING, AlertState.RESOLVED);
        assertThat(overview.alertCounts()).containsEntry(AlertState.FIRING, 2L);
        assertThat(overview.alertCounts()).containsEntry(AlertState.OK, 0L);
    }

    @Test
    @DisplayName("总览：**离线**服务器也要在列表里（用「有样本的服务器」做清单会让它消失）")
    void overviewIncludesOfflineServers() {
        when(serverDirectory.page(anyLong(), any(Integer.class), any(Integer.class)))
                .thenReturn(List.of(new ServerDirectoryPort.ServerCard(7L, "prod-web-01", false)));
        when(queryPort.latest(anyLong(), anyLong(), any())).thenReturn(Optional.empty());
        when(alertRepository.countByState(anyLong())).thenReturn(Map.of());

        MetricQueryService.Overview overview = service.overview(1L);

        assertThat(overview.servers()).hasSize(1);
        assertThat(overview.servers().get(0).online()).isFalse();
        // ⚠️ 从未采过 → sampledAt 为 null、metrics 为空 —— 而**不是**抛异常。
        assertThat(overview.servers().get(0).sampledAt()).isNull();
        assertThat(overview.servers().get(0).metrics()).isEmpty();
    }

    @Test
    @DisplayName("总览：有样本时带上 sampledAt（「这份数据有多新」的唯一依据）")
    void overviewCarriesSampledAt() {
        when(serverDirectory.page(anyLong(), any(Integer.class), any(Integer.class)))
                .thenReturn(List.of(new ServerDirectoryPort.ServerCard(7L, "prod-web-01", true)));
        when(queryPort.latest(anyLong(), anyLong(), any()))
                .thenReturn(Optional.of(new MetricQueryPort.LatestSample(
                        TO, Map.of(MetricKind.CPU_USAGE, MetricValue.of(new BigDecimal("12.34"))))));
        when(alertRepository.countByState(anyLong())).thenReturn(Map.of());

        MetricQueryService.Overview overview = service.overview(1L);

        assertThat(overview.servers().get(0).sampledAt()).isEqualTo(TO);
        assertThat(overview.servers().get(0).metrics()).containsKey(MetricKind.CPU_USAGE);
    }

    @Test
    @DisplayName("端点 4：指标清单**恰好覆盖全部 MetricKind**（前端不硬编码）")
    void metricKindsCoverAllKinds() {
        assertThat(service.metricKinds()).hasSize(MetricKind.values().length);
        assertThat(service.metricKinds().stream().map(MetricQueryService.MetricKindInfo::code))
                .containsExactlyElementsOf(
                        List.of(MetricKind.values()).stream().map(MetricKind::code).toList());
    }
}

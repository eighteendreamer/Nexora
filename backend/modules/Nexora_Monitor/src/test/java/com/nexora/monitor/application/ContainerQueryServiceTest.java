package com.nexora.monitor.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import com.nexora.monitor.domain.model.ContainerMetric;
import com.nexora.monitor.domain.port.ContainerMetricPort;
import com.nexora.monitor.domain.port.ServerDirectoryPort;
import com.nexora.monitor.infrastructure.MonitorSettings;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * {@link ContainerQueryService} 的用例（{@code 09-test-plan} §3.8，用例 539–541）。
 *
 * <h2>⚠️ 本类钉住三条「分得开」</h2>
 * <ol>
 *   <li><strong>服务器不存在 = 404</strong>（请求的问题）—— 不是降级、不是空列表；</li>
 *   <li><strong>cAdvisor 不可达 = 200 降级</strong>（世界的状态）——
 *       用<strong>稳定标识</strong>（{@code impact}）而不是文案；</li>
 *   <li><strong>端点地址 = 服务器的 host + 租户配置的端口</strong> ——
 *       逐字段核对（端口来自配置而不是硬编码 8080，是本用例唯一能钉住的差异）。</li>
 * </ol>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("M12 容器查询服务（ContainerQueryService）")
class ContainerQueryServiceTest {

    private static final long TENANT = 1L;

    private static final long SERVER = 7L;

    @Mock
    private ServerDirectoryPort serverDirectory;

    @Mock
    private ContainerMetricPort containerMetricPort;

    @Mock
    private MonitorSettings settings;

    private ContainerQueryService service;

    @BeforeEach
    void setUp() {
        TenantContext.set(String.valueOf(TENANT));
        service = new ContainerQueryService(serverDirectory, containerMetricPort, settings);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("539 服务器不存在 → 404 `MONITOR_SERVER_NOT_FOUND`（**不是**降级、不是空列表）")
    void missingServerIsNotFound() {
        when(serverDirectory.find(TENANT, SERVER)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.query(SERVER))
                .isInstanceOf(NexoraException.class)
                .satisfies(ex -> assertThat(((NexoraException) ex).getErrorCode().code())
                        .isEqualTo("MONITOR_SERVER_NOT_FOUND"));
    }

    @Test
    @DisplayName("540 cAdvisor 不可达 → 200 降级：空列表 + 一条稳定标识的降级记录")
    void unavailableCadvisorDegrades() {
        when(serverDirectory.find(TENANT, SERVER))
                .thenReturn(Optional.of(new ServerDirectoryPort.ServerAddress(SERVER, "web-01", "10.0.0.5")));
        when(settings.cadvisorPort(TENANT)).thenReturn(8080);
        when(containerMetricPort.fetch(new ContainerMetricPort.Endpoint("10.0.0.5", 8080)))
                .thenReturn(ContainerMetricPort.Snapshot.unavailable("CONNECT_REFUSED"));

        ContainerQueryService.ContainerView view = service.query(SERVER);

        assertThat(view.containers()).isEmpty();
        assertThat(view.degradations()).as("恰好一条降级").hasSize(1);
        assertThat(view.degradations().get(0).dependency()).isEqualTo("cadvisor");
        // ⚠️ 断言 impact（稳定标识）而不是文案 —— 前端按它决定提示形态。
        assertThat(view.degradations().get(0).impact()).isEqualTo("MONITOR_CADVISOR_UNAVAILABLE");
        assertThat(view.degradations().get(0).hint()).as("提示里点出服务器与原因").contains("web-01", "CONNECT_REFUSED");
    }

    @Test
    @DisplayName("541 可达 → 容器原样返回、无降级；⚠️ 端点 = 服务器 host + **租户配置**的端口")
    void availableReturnsContainers() {
        ContainerMetric metric = new ContainerMetric(
                null, "web-1", "nginx:1.27", 12.5, 1024L, null, null, null, null, null, 0);
        when(serverDirectory.find(TENANT, SERVER))
                .thenReturn(Optional.of(new ServerDirectoryPort.ServerAddress(SERVER, "web-01", "10.0.0.5")));
        // ⚠️ 端口用非缺省值 —— 硬编码 8080 的实现会在这里红。
        when(settings.cadvisorPort(TENANT)).thenReturn(9999);
        when(containerMetricPort.fetch(new ContainerMetricPort.Endpoint("10.0.0.5", 9999)))
                .thenReturn(ContainerMetricPort.Snapshot.available(List.of(metric)));

        ContainerQueryService.ContainerView view = service.query(SERVER);

        assertThat(view.containers()).containsExactly(metric);
        assertThat(view.degradations()).isEmpty();
        verify(settings).cadvisorPort(TENANT);
    }
}

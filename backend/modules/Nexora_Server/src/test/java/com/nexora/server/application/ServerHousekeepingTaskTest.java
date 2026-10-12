package com.nexora.server.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.server.domain.repository.ServerCommandLogRepository;
import com.nexora.server.domain.repository.ServerMetricSampleRepository;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.QueryTimeoutException;

/**
 * {@link ServerHousekeepingTask} 单测（M13 {@code 09-test-plan.md} §3.9 的落点）。
 *
 * <h2>⚠️ 它钉住的是「清理真的被执行、且两个数字各归各的」</h2>
 * <p>两个 {@code deleteOlderThan} 此前<strong>从未被调用</strong>（M12 发现的缺口）——
 * 因此本测试的第一断言就是「调用发生了」，且**指标 7 天 / 命令日志 90 天互不串用**
 * （只看「调了几次」在「两个都传 7 天」的实现下同样会绿）。
 */
class ServerHousekeepingTaskTest {

    private final ServerMetricSampleRepository metricRepository =
            mock(ServerMetricSampleRepository.class);
    private final ServerCommandLogRepository commandLogRepository =
            mock(ServerCommandLogRepository.class);

    /**
     * 构造任务。
     *
     * @param metricDays    指标保留期
     * @param commandDays   命令日志保留期
     * @return 任务
     */
    private ServerHousekeepingTask task(int metricDays, int commandDays) {
        return new ServerHousekeepingTask(
                metricRepository, commandLogRepository, metricDays, commandDays);
    }

    @Test
    @DisplayName("两表各用<u>各自</u>的保留期：指标 7 天 / 命令日志 90 天（差 ≈ 83 天）")
    void 两表各自的保留期() {
        task(7, 90).purgeExpired();

        ArgumentCaptor<Instant> metricCutoff = ArgumentCaptor.forClass(Instant.class);
        ArgumentCaptor<Instant> commandCutoff = ArgumentCaptor.forClass(Instant.class);
        verify(metricRepository).deleteOlderThan(metricCutoff.capture());
        verify(commandLogRepository).deleteOlderThan(commandCutoff.capture());

        Instant now = Instant.now();
        // 指标 cutoff ≈ now - 7 天（容差 ±5 分钟：跑测试花不了那么久，但别卡秒的死值）
        assertThat(Math.abs(Duration.between(now.minus(Duration.ofDays(7)), metricCutoff.getValue())
                .toMinutes())).isLessThan(5);
        // 命令日志 cutoff ≈ now - 90 天
        assertThat(Math.abs(Duration.between(now.minus(Duration.ofDays(90)), commandCutoff.getValue())
                .toMinutes())).isLessThan(5);
        // ⚠️ 两者相差 ≈ 83 天 —— 「两个都传同一个值」的实现会在这里红
        assertThat(Math.abs(Duration.between(commandCutoff.getValue(), metricCutoff.getValue())
                .toDays())).isEqualTo(83);
    }

    @Test
    @DisplayName("⚠️ 危险值（0 / 负数）夹回默认 —— 0 天保留期会把全表一次删空且不可逆")
    void 危险值夹回默认() {
        task(0, -3).purgeExpired();

        ArgumentCaptor<Instant> metricCutoff = ArgumentCaptor.forClass(Instant.class);
        ArgumentCaptor<Instant> commandCutoff = ArgumentCaptor.forClass(Instant.class);
        verify(metricRepository).deleteOlderThan(metricCutoff.capture());
        verify(commandLogRepository).deleteOlderThan(commandCutoff.capture());

        Instant now = Instant.now();
        // 夹回之后 = 默认值（7 / 90），而不是「now」（那会把全表删空）
        assertThat(Math.abs(Duration.between(now.minus(Duration.ofDays(7)), metricCutoff.getValue())
                .toMinutes())).isLessThan(5);
        assertThat(Math.abs(Duration.between(now.minus(Duration.ofDays(90)), commandCutoff.getValue())
                .toMinutes())).isLessThan(5);
    }

    @Test
    @DisplayName("⚠️ 指标清理失败<u>不阻塞</u>命令日志清理（两表互不依赖）")
    void 一个失败不阻塞另一个() {
        DataAccessException failure = new QueryTimeoutException("锁等待超时");
        when(metricRepository.deleteOlderThan(any())).thenThrow(failure);

        assertThatCode(() -> task(7, 90).purgeExpired()).doesNotThrowAnyException();

        verify(metricRepository).deleteOlderThan(any());
        verify(commandLogRepository).deleteOlderThan(any());
    }

    @Test
    @DisplayName("空转（没有可删的行）不是错误：两个删除各跑一次、不抛")
    void 空转不报错() {
        when(metricRepository.deleteOlderThan(any())).thenReturn(0);
        when(commandLogRepository.deleteOlderThan(any())).thenReturn(0);

        assertThatCode(() -> task(7, 90).purgeExpired()).doesNotThrowAnyException();

        verify(metricRepository).deleteOlderThan(any());
        verify(commandLogRepository).deleteOlderThan(any());
    }
}

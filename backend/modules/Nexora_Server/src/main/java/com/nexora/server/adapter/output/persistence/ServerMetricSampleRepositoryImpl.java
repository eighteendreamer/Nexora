package com.nexora.server.adapter.output.persistence;

import static com.nexora.server.adapter.output.persistence.entity.table.ServerMetricSampleEntityTableDef.SERVER_METRIC_SAMPLE_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.server.adapter.output.persistence.entity.ServerMetricSampleEntity;
import com.nexora.server.adapter.output.persistence.mapper.ServerMetricSampleMapper;
import com.nexora.server.domain.repository.ServerMetricSampleRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 服务器指标样本仓储实现（只追加 + 滚动清理）。
 *
 * <p>⚠️ <strong>没有 update / deleteById</strong> —— 样本是观测事实，
 * 改历史样本等于<strong>篡改观测记录</strong>。唯一删除入口是 {@code deleteOlderThan}。
 *
 * <p>⚠️ <strong>所有数值字段可为 {@code null}</strong> ——
 * 不做「null → 0」的转换，否则「没采到」会被画成「CPU 空闲」。
 */
@Repository
public class ServerMetricSampleRepositoryImpl implements ServerMetricSampleRepository {

    private final ServerMetricSampleMapper serverMetricSampleMapper;

    /**
     * 构造。
     *
     * @param serverMetricSampleMapper 指标 Mapper
     */
    public ServerMetricSampleRepositoryImpl(ServerMetricSampleMapper serverMetricSampleMapper) {
        this.serverMetricSampleMapper = serverMetricSampleMapper;
    }

    @Override
    public void append(long tenantId, long serverId, MetricSampleView sample) {
        ServerMetricSampleEntity entity = new ServerMetricSampleEntity();
        entity.setTenantId(tenantId);
        entity.setServerId(serverId);
        entity.setSampledAt(sample.sampledAt());
        entity.setCpuUsagePct(sample.cpuUsagePct());
        entity.setLoad1(sample.load1());
        entity.setLoad5(sample.load5());
        entity.setLoad15(sample.load15());
        entity.setMemTotalKb(sample.memTotalKb());
        entity.setMemAvailableKb(sample.memAvailableKb());
        entity.setSwapTotalKb(sample.swapTotalKb());
        entity.setSwapFreeKb(sample.swapFreeKb());
        entity.setDiskJson(sample.diskJson());
        entity.setDiskIoJson(sample.diskIoJson());
        entity.setNetJson(sample.netJson());
        entity.setTcpEstablished(sample.tcpEstablished());
        entity.setProcRunning(sample.procRunning());
        entity.setProcTotal(sample.procTotal());
        entity.setUptimeSeconds(sample.uptimeSeconds());
        serverMetricSampleMapper.insert(entity);
    }

    @Override
    public List<MetricSampleView> findRange(
            long tenantId, long serverId, Instant from, Instant to, int limit) {
        return serverMetricSampleMapper.selectListByQuery(QueryWrapper.create()
                        .where(SERVER_METRIC_SAMPLE_ENTITY.TENANT_ID.eq(tenantId))
                        .and(SERVER_METRIC_SAMPLE_ENTITY.SERVER_ID.eq(serverId))
                        .and(SERVER_METRIC_SAMPLE_ENTITY.SAMPLED_AT.ge(from))
                        .and(SERVER_METRIC_SAMPLE_ENTITY.SAMPLED_AT.le(to))
                        // 曲线按时间升序
                        .orderBy(SERVER_METRIC_SAMPLE_ENTITY.SAMPLED_AT.asc())
                        .limit(limit))
                .stream()
                .map(ServerMetricSampleRepositoryImpl::toView)
                .toList();
    }

    @Override
    public Optional<MetricSampleView> findLatest(long tenantId, long serverId) {
        List<ServerMetricSampleEntity> rows =
                serverMetricSampleMapper.selectListByQuery(QueryWrapper.create()
                        .where(SERVER_METRIC_SAMPLE_ENTITY.TENANT_ID.eq(tenantId))
                        .and(SERVER_METRIC_SAMPLE_ENTITY.SERVER_ID.eq(serverId))
                        .orderBy(SERVER_METRIC_SAMPLE_ENTITY.SAMPLED_AT.desc())
                        .limit(1));
        return rows.isEmpty() ? Optional.empty() : Optional.of(toView(rows.get(0)));
    }

    @Override
    public List<Long> findServerIdsWithSamples(long tenantId, Instant from, Instant to) {
        // ⚠️ 只 `select(server_id)` 并 `groupBy(server_id)` ——
        //    它等价于 `SELECT DISTINCT server_id`，**不把样本本身读回来**：
        //    100 台 × 7 天的样本是**百万行**，而「有哪些服务器」只有 100 行。
        //    ⚠️ 不用 `distinct()`：MyBatis-Flex 的 `QueryWrapper` **没有这个方法**（实测）。
        return serverMetricSampleMapper
                .selectListByQuery(QueryWrapper.create()
                        .select(SERVER_METRIC_SAMPLE_ENTITY.SERVER_ID)
                        .from(SERVER_METRIC_SAMPLE_ENTITY)
                        .where(SERVER_METRIC_SAMPLE_ENTITY.TENANT_ID.eq(tenantId))
                        .and(SERVER_METRIC_SAMPLE_ENTITY.SAMPLED_AT.ge(from))
                        .and(SERVER_METRIC_SAMPLE_ENTITY.SAMPLED_AT.le(to))
                        .groupBy(SERVER_METRIC_SAMPLE_ENTITY.SERVER_ID))
                .stream()
                .map(ServerMetricSampleEntity::getServerId)
                .toList();
    }

    @Override
    public int deleteOlderThan(Instant before) {
        return serverMetricSampleMapper.deleteByQuery(QueryWrapper.create()
                .where(SERVER_METRIC_SAMPLE_ENTITY.SAMPLED_AT.lt(before)));
    }

    /**
     * 实体 → 读模型。
     *
     * @param entity 实体
     * @return 读模型
     */
    private static MetricSampleView toView(ServerMetricSampleEntity entity) {
        return new MetricSampleView(
                entity.getSampledAt(), entity.getCpuUsagePct(),
                entity.getLoad1(), entity.getLoad5(), entity.getLoad15(),
                entity.getMemTotalKb(), entity.getMemAvailableKb(),
                entity.getSwapTotalKb(), entity.getSwapFreeKb(),
                entity.getDiskJson(),
                entity.getDiskIoJson(),
                entity.getNetJson(),
                entity.getUptimeSeconds(),
                entity.getTcpEstablished(),
                entity.getProcRunning(),
                entity.getProcTotal());
    }
}

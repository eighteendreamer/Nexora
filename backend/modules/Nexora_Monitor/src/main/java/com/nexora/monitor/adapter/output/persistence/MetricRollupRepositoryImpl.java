package com.nexora.monitor.adapter.output.persistence;

import static com.nexora.monitor.adapter.output.persistence.entity.table.MetricRollupEntityTableDef.METRIC_ROLLUP_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.monitor.adapter.output.persistence.entity.MetricRollupEntity;
import com.nexora.monitor.adapter.output.persistence.mapper.MetricRollupMapper;
import com.nexora.monitor.domain.model.Granularity;
import com.nexora.monitor.domain.model.MetricBucket;
import com.nexora.monitor.domain.model.MetricKind;
import com.nexora.monitor.domain.model.MetricRollup;
import com.nexora.monitor.domain.repository.MetricRollupRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import org.springframework.stereotype.Repository;

/**
 * 聚合桶仓储实现（{@code observability.metric_rollup}）。
 *
 * <h2>⚠️ 写入只有 upsert 一个入口</h2>
 * <p>没有 {@code insert} / {@code update} 的区分 —— 聚合任务<strong>分不清</strong>
 * 「这个桶是新的还是要覆盖的」，而它<strong>也不该</strong>去分：
 * 唯一约束 + {@code ON CONFLICT} 已经把这件事做完了
 * （{@code MEMORY.md} 4.15：幂等靠约束，不靠「只跑一次」）。
 */
@Repository
public class MetricRollupRepositoryImpl implements MetricRollupRepository {

    private final MetricRollupMapper mapper;

    /**
     * 构造。
     *
     * @param mapper 聚合桶 Mapper
     */
    public MetricRollupRepositoryImpl(MetricRollupMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public void upsertAll(Collection<MetricRollup> rollups) {
        Objects.requireNonNull(rollups, "桶集合不可为空");
        if (rollups.isEmpty()) {
            // ⚠️ 空列表必须在这里拦掉：{@code <foreach>} 展开成空串会让 SQL
            //    变成 `... VALUES  ON CONFLICT ...` —— 一个**语法错误**。
            return;
        }
        Instant now = Instant.now();
        List<MetricRollupEntity> entities = new ArrayList<>(rollups.size());
        for (MetricRollup rollup : rollups) {
            MetricRollupEntity entity = new MetricRollupEntity();
            entity.setTenantId(rollup.tenantId());
            entity.setServerId(rollup.serverId());
            entity.setMetricKind(rollup.kind().name());
            entity.setGranularity(rollup.granularity().name());
            entity.setDimension(rollup.dimension());
            entity.setBucketStart(Instant.ofEpochSecond(rollup.bucket().bucketStart()));
            entity.setValueAvg(rollup.bucket().avg());
            entity.setValueMin(rollup.bucket().min());
            entity.setValueMax(rollup.bucket().max());
            entity.setSampleCount(rollup.bucket().sampleCount());
            entity.setCreatedAt(now);
            entity.setUpdatedAt(now);
            entities.add(entity);
        }
        mapper.upsertBatch(entities);
    }

    @Override
    public List<MetricBucket> findSeries(
            long tenantId,
            long serverId,
            MetricKind kind,
            String dimension,
            Granularity granularity,
            Instant from,
            Instant to) {
        QueryWrapper query = QueryWrapper.create()
                .from(METRIC_ROLLUP_ENTITY)
                .where(METRIC_ROLLUP_ENTITY.TENANT_ID.eq(tenantId))
                .and(METRIC_ROLLUP_ENTITY.SERVER_ID.eq(serverId))
                .and(METRIC_ROLLUP_ENTITY.METRIC_KIND.eq(kind.name()))
                .and(METRIC_ROLLUP_ENTITY.GRANULARITY.eq(granularity.name()))
                // ⚠️ dimension 用 '' 表示「无维度」—— 传 null 会变成 `dimension = NULL`
                //    （在 SQL 里恒为 UNKNOWN，**一行都查不到**，而不报错）。
                .and(METRIC_ROLLUP_ENTITY.DIMENSION.eq(dimension == null ? "" : dimension))
                .and(METRIC_ROLLUP_ENTITY.BUCKET_START.ge(from))
                .and(METRIC_ROLLUP_ENTITY.BUCKET_START.lt(to))
                .orderBy(METRIC_ROLLUP_ENTITY.BUCKET_START.asc());
        return mapper.selectListByQuery(query).stream().map(MetricRollupRepositoryImpl::toBucket).toList();
    }

    @Override
    public Optional<MetricBucket> findLatest(
            long tenantId, long serverId, MetricKind kind, Granularity granularity, Instant since) {
        QueryWrapper query = QueryWrapper.create()
                .from(METRIC_ROLLUP_ENTITY)
                .where(METRIC_ROLLUP_ENTITY.TENANT_ID.eq(tenantId))
                .and(METRIC_ROLLUP_ENTITY.SERVER_ID.eq(serverId))
                .and(METRIC_ROLLUP_ENTITY.METRIC_KIND.eq(kind.name()))
                .and(METRIC_ROLLUP_ENTITY.GRANULARITY.eq(granularity.name()))
                .and(METRIC_ROLLUP_ENTITY.BUCKET_START.ge(since))
                // ⚠️ 只要**有值**的桶 —— 「采不到」的桶（值全 null）不是「当前值」。
                .and(METRIC_ROLLUP_ENTITY.VALUE_AVG.isNotNull())
                .orderBy(METRIC_ROLLUP_ENTITY.BUCKET_START.desc())
                .limit(1);
        List<MetricRollupEntity> rows = mapper.selectListByQuery(query);
        return rows.isEmpty() ? Optional.empty() : Optional.of(toBucket(rows.get(0)));
    }

    @Override
    public Map<String, MetricBucket> findLatestByDimension(
            long tenantId, long serverId, MetricKind kind, Granularity granularity, Instant since) {
        QueryWrapper query = QueryWrapper.create()
                .from(METRIC_ROLLUP_ENTITY)
                .where(METRIC_ROLLUP_ENTITY.TENANT_ID.eq(tenantId))
                .and(METRIC_ROLLUP_ENTITY.SERVER_ID.eq(serverId))
                .and(METRIC_ROLLUP_ENTITY.METRIC_KIND.eq(kind.name()))
                .and(METRIC_ROLLUP_ENTITY.GRANULARITY.eq(granularity.name()))
                .and(METRIC_ROLLUP_ENTITY.BUCKET_START.ge(since))
                .and(METRIC_ROLLUP_ENTITY.VALUE_AVG.isNotNull())
                .orderBy(METRIC_ROLLUP_ENTITY.BUCKET_START.desc(), METRIC_ROLLUP_ENTITY.DIMENSION.asc())
                .limit(500);
        Map<String, MetricBucket> latest = new TreeMap<>();
        for (MetricRollupEntity row : mapper.selectListByQuery(query)) {
            String dim = row.getDimension() == null ? "" : row.getDimension().trim();
            if (!dim.isEmpty()) {
                latest.putIfAbsent(dim, toBucket(row));
            }
        }
        return new LinkedHashMap<>(latest);
    }

    @Override
    public List<String> findDimensions(long tenantId, long serverId, MetricKind kind) {
        QueryWrapper query = QueryWrapper.create()
                .select(METRIC_ROLLUP_ENTITY.DIMENSION)
                .from(METRIC_ROLLUP_ENTITY)
                .where(METRIC_ROLLUP_ENTITY.TENANT_ID.eq(tenantId))
                .and(METRIC_ROLLUP_ENTITY.SERVER_ID.eq(serverId))
                .and(METRIC_ROLLUP_ENTITY.METRIC_KIND.eq(kind.name()))
                .groupBy(METRIC_ROLLUP_ENTITY.DIMENSION)
                .orderBy(METRIC_ROLLUP_ENTITY.DIMENSION.asc());
        return mapper.selectListByQuery(query).stream()
                .map(MetricRollupEntity::getDimension)
                .filter(dimension -> dimension != null && !dimension.isEmpty())
                .toList();
    }

    @Override
    public List<RollupKey> findKeysInWindow(
            long tenantId, Granularity granularity, Instant from, Instant to, int limit) {
        QueryWrapper query = QueryWrapper.create()
                .select(
                        METRIC_ROLLUP_ENTITY.SERVER_ID,
                        METRIC_ROLLUP_ENTITY.METRIC_KIND,
                        METRIC_ROLLUP_ENTITY.DIMENSION)
                .from(METRIC_ROLLUP_ENTITY)
                .where(METRIC_ROLLUP_ENTITY.TENANT_ID.eq(tenantId))
                .and(METRIC_ROLLUP_ENTITY.GRANULARITY.eq(granularity.name()))
                .and(METRIC_ROLLUP_ENTITY.BUCKET_START.ge(from))
                .and(METRIC_ROLLUP_ENTITY.BUCKET_START.lt(to))
                .groupBy(
                        METRIC_ROLLUP_ENTITY.SERVER_ID,
                        METRIC_ROLLUP_ENTITY.METRIC_KIND,
                        METRIC_ROLLUP_ENTITY.DIMENSION)
                .orderBy(
                        METRIC_ROLLUP_ENTITY.SERVER_ID.asc(),
                        METRIC_ROLLUP_ENTITY.METRIC_KIND.asc(),
                        METRIC_ROLLUP_ENTITY.DIMENSION.asc())
                .limit(limit);
        List<RollupKey> keys = new ArrayList<>();
        for (MetricRollupEntity row : mapper.selectListByQuery(query)) {
            keys.add(new RollupKey(
                    row.getServerId(),
                    MetricKind.valueOf(row.getMetricKind()),
                    row.getDimension() == null ? "" : row.getDimension()));
        }
        return keys;
    }

    @Override
    public List<Long> findTenantIds() {
        // ⚠️ groupBy 而不是 distinct：与本文件其它「取一列」的查询同一写法
        //    （findDimensions 也是 groupBy），避免同一意图两种 SQL 形状。
        QueryWrapper query = QueryWrapper.create()
                .select(METRIC_ROLLUP_ENTITY.TENANT_ID)
                .from(METRIC_ROLLUP_ENTITY)
                .groupBy(METRIC_ROLLUP_ENTITY.TENANT_ID)
                .orderBy(METRIC_ROLLUP_ENTITY.TENANT_ID.asc());
        return mapper.selectListByQuery(query).stream()
                .map(MetricRollupEntity::getTenantId)
                .filter(Objects::nonNull)
                .toList();
    }

    @Override
    public int deleteOlderThan(long tenantId, Granularity granularity, Instant cutoff) {
        QueryWrapper query = QueryWrapper.create()
                .from(METRIC_ROLLUP_ENTITY)
                .where(METRIC_ROLLUP_ENTITY.TENANT_ID.eq(tenantId))
                .and(METRIC_ROLLUP_ENTITY.GRANULARITY.eq(granularity.name()))
                .and(METRIC_ROLLUP_ENTITY.BUCKET_START.lt(cutoff));
        return mapper.deleteByQuery(query);
    }

    /**
     * 实体 → 领域桶。
     *
     * @param entity 实体
     * @return 桶
     */
    private static MetricBucket toBucket(MetricRollupEntity entity) {
        return new MetricBucket(
                entity.getBucketStart().getEpochSecond(),
                entity.getValueAvg(),
                entity.getValueMin(),
                entity.getValueMax(),
                entity.getSampleCount() == null ? 0 : entity.getSampleCount());
    }
}

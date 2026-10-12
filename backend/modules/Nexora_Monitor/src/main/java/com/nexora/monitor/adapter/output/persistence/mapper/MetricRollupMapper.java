package com.nexora.monitor.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.monitor.adapter.output.persistence.entity.MetricRollupEntity;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 聚合桶 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 *
 * <p>⚠️ <strong>本 Mapper 不得被其它模块 import</strong>（{@code AGENTS.md} 模块边界规则：
 * 禁止跨模块的 Mapper 调用）。
 *
 * <h2>⚠️⚠️ 为什么是 {@code ON CONFLICT ... DO UPDATE} 而不是 {@code insertBatch}</h2>
 * <p>聚合任务的写入<strong>必须幂等</strong>（{@code 01} D103 / D109）——
 * 它每次都会<strong>重算最近 N 个桶</strong>（补算漏跑的那一段），
 * 因此同一个桶会被反复写入。
 * <ul>
 *   <li>{@code insertBatch} → 第二次就撞 {@code uk_rollup} → <strong>整个任务失败</strong>；</li>
 *   <li>先删后插 → 有一个<strong>中间窗口</strong>曲线是空的，且多一次往返；</li>
 *   <li>{@code ON CONFLICT ... DO UPDATE} → <strong>原子</strong>，且冲突时<u>覆盖</u>为新值
 *       （聚合是纯函数 ⇒ 同一个桶重算得到同一个值）。</li>
 * </ul>
 *
 * <p>⚠️ <strong>冲突目标必须与唯一索引<u>逐列</u>一致</strong>：
 * {@code uk_rollup (server_id, metric_kind, granularity, dimension, bucket_start)}。
 * 写错一列会让 PG 报 {@code there is no unique or exclusion constraint matching the ON CONFLICT specification}
 * —— 那是个<strong>启动/运行期</strong>才暴露的错误，不是编译期。
 *
 * <p>⚠️ <strong>不更新 {@code created_at} 与 {@code tenant_id}</strong>：
 * 前者是「这一行什么时候第一次出现」，后者由 {@code server_id} 决定（{@code server_id} 全局唯一）。
 */
@Mapper
public interface MetricRollupMapper extends BaseMapper<MetricRollupEntity> {

    /**
     * 批量幂等 upsert。
     *
     * @param rollups 桶（<strong>非空</strong> —— 空列表会让 SQL 变成语法错误）
     * @return 影响行数
     */
    @Insert(
            "<script>"
                    + "INSERT INTO observability.metric_rollup "
                    + "(tenant_id, server_id, metric_kind, granularity, dimension, bucket_start,"
                    + " value_avg, value_min, value_max, sample_count, created_at, updated_at) VALUES "
                    + "<foreach collection='rollups' item='r' separator=','>"
                    + "(#{r.tenantId}, #{r.serverId}, #{r.metricKind}, #{r.granularity},"
                    + " #{r.dimension}, #{r.bucketStart}, #{r.valueAvg}, #{r.valueMin},"
                    + " #{r.valueMax}, #{r.sampleCount}, #{r.createdAt}, #{r.updatedAt})"
                    + "</foreach>"
                    + " ON CONFLICT (server_id, metric_kind, granularity, dimension, bucket_start)"
                    + " DO UPDATE SET"
                    + " value_avg = EXCLUDED.value_avg,"
                    + " value_min = EXCLUDED.value_min,"
                    + " value_max = EXCLUDED.value_max,"
                    + " sample_count = EXCLUDED.sample_count,"
                    + " updated_at = EXCLUDED.updated_at"
                    + "</script>")
    int upsertBatch(@Param("rollups") List<MetricRollupEntity> rollups);
}

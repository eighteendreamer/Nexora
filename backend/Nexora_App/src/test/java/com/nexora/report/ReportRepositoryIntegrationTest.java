package com.nexora.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.AbstractIntegrationTest;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.report.domain.ReportErrorCode;
import com.nexora.report.domain.model.AggregateType;
import com.nexora.report.domain.model.Chart;
import com.nexora.report.domain.model.ChartOptions;
import com.nexora.report.domain.model.ChartType;
import com.nexora.report.domain.model.ColumnMeta;
import com.nexora.report.domain.model.Dashboard;
import com.nexora.report.domain.model.DashboardItem;
import com.nexora.report.domain.model.Dataset;
import com.nexora.report.domain.model.DatasetParameter;
import com.nexora.report.domain.model.MetricSpec;
import com.nexora.report.domain.model.ParameterType;
import com.nexora.report.domain.repository.ChartStore;
import com.nexora.report.domain.repository.DashboardStore;
import com.nexora.report.domain.repository.DatasetStore;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/**
 * M18 持久化集成测试（{@code 09} §二 —— 真库往返）。
 *
 * <h2>⚠️ 这组用例验的是「只有真库才暴露」的五件事</h2>
 * <ol>
 *   <li><b>jsonb 往返</b>（参数 / 度量 / 布局）；</li>
 *   <li><b>部分唯一索引</b>：软删后同名可重发；</li>
 *   <li><b>乐观锁</b> 0 行语义；</li>
 *   <li><b>条件删除</b>第二次命中 0 行；</li>
 *   <li>⚠️ <b>改 SQL 后列快照真的被清空</b>（落库验证 —— 不是看内存对象）。</li>
 * </ol>
 *
 * ⚠️ 每个用例**最多一次数据库级失败**（PG 唯一冲突会让事务进入 25P02，
 * 之后同事务任何语句都失败 —— {@code MEMORY.md} 2.24⑥）。
 *
 * <h2>⚠️⚠️ 为什么<b>不用</b> {@code JdbcTemplate} 断言</h2>
 * <p>本项目的 {@code @Transactional} 测试由 {@code FlexTransactionManager} 管，
 * <b>MyBatis 与 jdbc 不共享连接</b>（{@code MEMORY.md} 2.23）→ jdbc 看不到仓储未提交的写入。
 * → 断言一律走<b>仓储读回</b>；「jsonb 由数据库自己比」那条留给 HTTP 冒烟（写入已提交）。
 */
@Transactional
class ReportRepositoryIntegrationTest extends AbstractIntegrationTest {

    private static final long TENANT = 9_180_001L;

    private static final Instant NOW = Instant.parse("2026-10-20T03:00:00Z");

    @Autowired
    private DatasetStore datasetStore;

    @Autowired
    private ChartStore chartStore;

    @Autowired
    private DashboardStore dashboardStore;

    private Dataset newDataset(String name) {
        return datasetStore.insert(Dataset.create(
                TENANT,
                name,
                "冒烟",
                7L,
                "select region, amount from orders where region = :region",
                List.of(new DatasetParameter("region", ParameterType.TEXT, "区域", true, "华东")),
                NOW));
    }

    private Chart newChart(long datasetId, String name) {
        return chartStore.insert(Chart.create(
                TENANT,
                name,
                null,
                datasetId,
                ChartType.BAR,
                List.of("region"),
                List.of(new MetricSpec("amount", AggregateType.SUM, "销售额")),
                ChartOptions.of(20, null),
                NOW));
    }

    @Test
    @DisplayName("数据集往返（含参数 jsonb）+ 列快照初始为空")
    void 数据集往返() {
        Dataset created = newDataset("ds-" + System.nanoTime());
        assertThat(created.id()).isNotNull();

        Dataset loaded = datasetStore.findById(TENANT, created.id()).orElseThrow();
        assertThat(loaded.name().value()).isEqualTo(created.name().value());
        assertThat(loaded.connectionId()).isEqualTo(7L);
        assertThat(loaded.parameters()).hasSize(1);
        assertThat(loaded.parameters().get(0).type()).isEqualTo(ParameterType.TEXT);
        assertThat(loaded.parameters().get(0).defaultValue()).isEqualTo("华东");
        assertThat(loaded.validatedAt()).isNull();
        assertThat(loaded.columns()).isNull();
    }

    @Test
    @DisplayName("⚠️ 校验后列快照落库（仓储读回逐字段核对）")
    void 列快照落库() {
        Dataset created = newDataset("ds-snap-" + System.nanoTime());
        List<ColumnMeta> columns = List.of(
                new ColumnMeta("region", "text", "TEXT"),
                new ColumnMeta("amount", "numeric", "NUMBER"));
        Dataset validated = created.applyValidation(columns, NOW.plusSeconds(10));
        datasetStore.updateWithVersion(validated).orElseThrow();

        // ⚠️ 断言走**仓储读回**（见类注释：jdbc 与 MyBatis 不共享连接，看不到未提交写入）。
        //    record 逐字段比较 —— 足以证明 jsonb 往返没有丢字段 / 没有串列。
        Dataset reloaded = datasetStore.findById(TENANT, created.id()).orElseThrow();
        assertThat(reloaded.validatedAt()).isNotNull();
        assertThat(reloaded.columns()).hasSize(2);
        assertThat(reloaded.columns().get(0).name()).isEqualTo("region");
        assertThat(reloaded.columns().get(0).kind()).isEqualTo("TEXT");
        assertThat(reloaded.columns().get(1).name()).isEqualTo("amount");
        assertThat(reloaded.columns().get(1).numeric()).isTrue();
    }

    @Test
    @DisplayName("⚠️⚠️ 改 SQL → 列快照与 validatedAt 都被清空（落库验证）")
    void 改Sql清空列快照() {
        Dataset created = newDataset("ds-reset-" + System.nanoTime());
        Dataset validated = created.applyValidation(
                List.of(new ColumnMeta("region", "text", "TEXT")), NOW.plusSeconds(10));
        Dataset persisted = datasetStore.updateWithVersion(validated).orElseThrow();
        assertThat(persisted.validatedAt()).isNotNull();

        Dataset changed = persisted.changeSql(
                "select 1 as one", null, NOW.plusSeconds(20));
        Dataset after = datasetStore.updateWithVersion(changed).orElseThrow();
        assertThat(after.validatedAt()).as("⚠️ 旧列快照对新 SQL 是假的").isNull();
        assertThat(after.columns()).isNull();

        // ⚠️ 落库验证：从仓储**重新读**（不是只看内存对象）
        Dataset reloaded = datasetStore.findById(TENANT, after.id()).orElseThrow();
        assertThat(reloaded.validatedAt()).isNull();
        assertThat(reloaded.columns()).isNull();
    }

    @Test
    @DisplayName("⚠️ 软删后同名可重发（部分唯一索引）")
    void 软删后名字释放() {
        String name = "ds-del-" + System.nanoTime();
        Dataset created = newDataset(name);
        assertThat(datasetStore.markDeleted(TENANT, created.id(), NOW.plusSeconds(30))).isTrue();
        assertThat(datasetStore.findById(TENANT, created.id())).isEmpty();

        Dataset again = newDataset(name);
        assertThat(again.id()).isNotEqualTo(created.id());
    }

    @Test
    @DisplayName("⚠️ 条件删除：第二次命中 0 行")
    void 条件删除只生效一次() {
        Dataset created = newDataset("ds-cond-" + System.nanoTime());
        assertThat(datasetStore.markDeleted(TENANT, created.id(), NOW.plusSeconds(1))).isTrue();
        assertThat(datasetStore.markDeleted(TENANT, created.id(), NOW.plusSeconds(2))).isFalse();
    }

    @Test
    @DisplayName("⚠️ 乐观锁：过期 version → 0 行（空 Optional）")
    void 乐观锁() {
        Dataset created = newDataset("ds-lock-" + System.nanoTime());
        Dataset renamed = created.rename(created.name().value() + "-v2", NOW);
        Dataset first = datasetStore.updateWithVersion(renamed).orElseThrow();
        assertThat(first.version()).isEqualTo(1L);
        assertThat(datasetStore.updateWithVersion(renamed)).isEmpty();
    }

    @Test
    @DisplayName("图表往返（度量 / 选项 jsonb）+ 数据集引用计数")
    void 图表往返() {
        Dataset dataset = newDataset("ds-chart-" + System.nanoTime());
        Chart chart = newChart(dataset.id(), "chart-" + System.nanoTime());
        assertThat(chart.id()).isNotNull();
        assertThat(chartStore.countByDataset(TENANT, dataset.id())).isEqualTo(1L);

        Chart loaded = chartStore.findById(TENANT, chart.id()).orElseThrow();
        assertThat(loaded.type()).isEqualTo(ChartType.BAR);
        assertThat(loaded.groupBy()).containsExactly("region");
        assertThat(loaded.metrics()).hasSize(1);
        assertThat(loaded.metrics().get(0).aggregate()).isEqualTo(AggregateType.SUM);
        assertThat(loaded.metrics().get(0).label()).isEqualTo("销售额");
        assertThat(loaded.options().limit()).isEqualTo(20);

        assertThat(chartStore.findByIds(TENANT, List.of(chart.id()))).hasSize(1);
    }

    @Test
    @DisplayName("看板往返（布局 jsonb 顺序保持）+ 整体替换布局")
    void 看板往返与整体替换() {
        Dashboard created = dashboardStore.insert(Dashboard.create(
                TENANT,
                "db-" + System.nanoTime(),
                null,
                List.of(new DashboardItem(1L, 0, 0, 6, 4), new DashboardItem(2L, 6, 0, 6, 4)),
                NOW));
        Dashboard loaded = dashboardStore.findById(TENANT, created.id()).orElseThrow();
        assertThat(loaded.items()).hasSize(2);
        assertThat(loaded.items().get(0).chartId()).isEqualTo(1L);
        assertThat(loaded.items().get(1).x()).isEqualTo(6);

        // ⚠️ 整体替换：只剩一项 → 另一项必须真的没了（不是「合并」）
        Dashboard replaced = dashboardStore
                .updateWithVersion(loaded.relayout(List.of(new DashboardItem(1L, 0, 0, 12, 4)), NOW))
                .orElseThrow();
        assertThat(replaced.items()).hasSize(1);
        assertThat(dashboardStore.findById(TENANT, created.id()).orElseThrow().items()).hasSize(1);
    }

    @Test
    @DisplayName("⚠️ 跨租户读不到（三表各一）")
    void 跨租户隔离() {
        Dataset dataset = newDataset("ds-iso-" + System.nanoTime());
        Chart chart = newChart(dataset.id(), "chart-iso-" + System.nanoTime());
        Dashboard dashboard = dashboardStore.insert(Dashboard.create(
                TENANT, "db-iso-" + System.nanoTime(), null, List.of(), NOW));

        assertThat(datasetStore.findById(TENANT + 1, dataset.id())).isEmpty();
        assertThat(chartStore.findById(TENANT + 1, chart.id())).isEmpty();
        assertThat(dashboardStore.findById(TENANT + 1, dashboard.id())).isEmpty();
    }

    @Test
    @DisplayName("⚠️ 数据集重名 → 409（库层唯一索引，不是「先查再插」）")
    void 数据集重名() {
        String name = "ds-dup-" + System.nanoTime();
        newDataset(name);
        // ⚠️ 本用例**唯一**一次数据库级失败（之后事务已 aborted，不能再查库）
        assertThatThrownBy(() -> newDataset(name))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(ReportErrorCode.REPORT_DATASET_NAME_DUPLICATE));
    }
}

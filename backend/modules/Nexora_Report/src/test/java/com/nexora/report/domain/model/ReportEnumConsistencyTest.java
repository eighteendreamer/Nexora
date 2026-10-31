package com.nexora.report.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 枚举 / 值对象与库层 {@code CHECK} 约束的一致性（M18 的枚举守卫）。
 *
 * <h2>★★★ 本模块最值钱的一条：{@code ck_report_chart_type_payload} 是<u>类型 × 载荷矩阵</u></h2>
 * <p>它是 4 个 {@code OR} 分支覆盖 8 种图表类型 × 维度数 × 度量数的**搭配表**。
 * 两个方向的错都会静默：
 * <ul>
 *   <li><strong>漏一种类型</strong> ⇒ 那种类型的图表**永远插不进去**（合法配置报 500）；</li>
 *   <li><strong>放宽一格</strong> ⇒ 用户配出「饼图 + 两个度量」，前端只能画一个，
 *       另一个<strong>静默丢掉</strong>。</li>
 * </ul>
 * <p>因此本测试<strong>不手抄矩阵</strong>（手抄的镜像改不了库层，变异穿过去也测不出来），
 * 而是<strong>把 SQL 块解析成 4 个分支</strong>（类型集合 + 维度区间 + 度量区间），
 * 再与 {@link ChartType#requirePayload} 在 **8 × 4 × 6 = 192 格**上逐格比对。
 * <p><strong>判据：镜像必须从被测文本解析出来，不能手抄。</strong>
 *
 * <h2>★ 第二值钱：名字形状在<u>三张表</u>上逐字相同</h2>
 * <p>{@code dataset} / {@code chart} / {@code dashboard} 三条 {@code ck_*_name_shape}
 * 是**同一条规则的三个落点**（{@link ReportName} 是唯一实现）。三处必须逐字一致 ——
 * 任何一处被单独改动，都会让「同一个名字在一张表能存、另一张表存不进」。
 *
 * <h2>⚠️ JSONB 里的东西库层大多管不了</h2>
 * <p>库层只能校验「是数组 / 元素个数」，<strong>管不了元素内部</strong>：
 * {@code metrics} 里每个度量的 {@code aggregate} 取值、看板 {@code items} 的
 * {@code x + w ≤ 12}、参数是否重名 —— 这些是**应用层单侧**，本测试如实登记，不编假守卫。
 */
class ReportEnumConsistencyTest {

    private static final String MIGRATION = "db/migration/report/V1800__report_core.sql";

    private static final Pattern IN_LIST = Pattern.compile("IN\\s*\\(([^)]*)\\)");
    private static final Pattern QUOTED = Pattern.compile("'([^']*)'");

    /** 分支里的类型集合：`chart_type = 'X'` 或 `chart_type IN ('A', 'B')`。 */
    private static final Pattern TYPE_EQ = Pattern.compile("chart_type\\s*=\\s*'([A-Z_]+)'");
    private static final Pattern TYPE_IN = Pattern.compile("chart_type\\s+IN\\s*\\(([^)]*)\\)");

    /** 分支里的维度条件：`COALESCE(jsonb_array_length(group_by), 0)` 后面接 `= N` 或 `BETWEEN a AND b`。 */
    private static final Pattern DIMS =
            Pattern.compile(
                    "COALESCE\\(jsonb_array_length\\(group_by\\), 0\\)\\s*"
                            + "(?:=\\s*(\\d+)|BETWEEN\\s+(\\d+)\\s+AND\\s+(\\d+))");

    /** 分支里的度量条件：`jsonb_array_length(metrics)` 后面接 `= N` 或 `BETWEEN a AND b`。 */
    private static final Pattern METRICS =
            Pattern.compile(
                    "jsonb_array_length\\(metrics\\)\\s*"
                            + "(?:=\\s*(\\d+)|BETWEEN\\s+(\\d+)\\s+AND\\s+(\\d+))");

    private static final Instant NOW = Instant.parse("2026-10-31T00:00:00Z");

    private static final long TENANT = 7L;

    // ──────────────────────────────────────────────── 名字

    @Test
    @DisplayName("★★ 名字形状：三张表上的三条 CHECK 必须逐字相同（同一规则三个落点）")
    void 名字形状三处一致() {
        String dataset = checkExpression("ck_report_dataset_name_shape");
        String chart = checkExpression("ck_report_chart_name_shape");
        String dashboard = checkExpression("ck_report_dashboard_name_shape");

        assertThat(chart)
                .as("chart 与 dataset 的名字规则必须逐字相同 —— 不同就会「同一个名字一张表能存、另一张不能」")
                .isEqualTo(dataset);
        assertThat(dashboard).isEqualTo(dataset);

        assertThat(dataset)
                .contains("btrim(name) <> ''")
                .as("`btrim(name) = name` 是**规范形态**约束：库层拒首尾空白，领域层负责先 trim")
                .contains("btrim(name) = name")
                .contains("name !~ '[[:cntrl:]]'");

        assertThat(ReportName.MAX_LENGTH).isEqualTo(64);

        // 归一：领域层先 trim 再校验 ⇒ 落库的是规范形态（库层放行）
        assertThat(ReportName.of("  报表 A  ").value())
                .as("这是**归一**不是不对称：原始带空格的值库层会拒，但落库的是 trim 后的值")
                .isEqualTo("报表 A");
        assertThatCode(() -> ReportName.of("a".repeat(64))).doesNotThrowAnyException();
        assertThatThrownBy(() -> ReportName.of("a".repeat(65)))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> ReportName.of("  "))
                .as("纯空白 trim 后为空 ⇒ 库层 btrim <> '' 会拒")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> ReportName.of("报表\u0000A"))
                .as("控制字符：库层用 POSIX 字符类 [[:cntrl:]] 拦，领域层逐字符判")
                .isInstanceOf(NexoraException.class);
    }

    // ──────────────────────────────────────────────── 数据集

    @Test
    @DisplayName("★ SQL 形状：非空 + ≤20000；NUL 只有领域层管（单侧）")
    void SQL形状与库层一致() {
        String block = latestBlock("ck_report_dataset_sql_shape");
        assertThat(block)
                .contains("btrim(sql_text) <> ''")
                .contains("char_length(sql_text) <= 20000");
        assertThat(SqlText.MAX_LENGTH).isEqualTo(20_000);

        assertThatCode(() -> new SqlText("select 1")).doesNotThrowAnyException();
        assertThatThrownBy(() -> new SqlText("   ")).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new SqlText("a".repeat(20_001)))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new SqlText("select '\u0000'"))
                .as("⚠️ 单侧：PG 的 text 根本存不进 chr(0)，所以库层这条**无从表达**，"
                        + "只有领域层能拦 —— 如实登记，不编假守卫")
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★ 参数：null 或数组且 ≤20 —— 必须用 jsonb_array_length（对照 M20/M22）")
    void 参数上限与库层一致() {
        String block = latestBlock("ck_report_dataset_parameters");
        assertThat(block)
                .contains("jsonb_typeof(parameters) = 'array'")
                .contains("jsonb_array_length(parameters) <= 20");
        assertThat(block)
                .as("M20 的真实事故：array_length(arr,1) 对空数组返回 NULL ⇒ CHECK 静默通过")
                .doesNotContainPattern("(?<!jsonb_)array_length\\(");

        assertThat(DatasetParameter.MAX_PARAMETERS).isEqualTo(20);

        List<DatasetParameter> twenty = new ArrayList<>();
        for (int index = 0; index < 20; index++) {
            twenty.add(new DatasetParameter("p" + index, ParameterType.TEXT, null, false, null));
        }
        assertThatCode(() -> DatasetParameter.parseList(twenty)).doesNotThrowAnyException();

        List<DatasetParameter> twentyOne = new ArrayList<>(twenty);
        twentyOne.add(new DatasetParameter("p20", ParameterType.TEXT, null, false, null));
        assertThatThrownBy(() -> DatasetParameter.parseList(twentyOne))
                .as("21 个必须 400，否则库层拒 ⇒ 500")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(
                        () ->
                                DatasetParameter.parseList(
                                        List.of(
                                                new DatasetParameter(
                                                        "p", ParameterType.TEXT, null, false, null),
                                                new DatasetParameter(
                                                        "p", ParameterType.NUMBER, null, false, null))))
                .as("重名是**集合级**规则：库层数得出个数，数不出「名字唯一」")
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★★ 校验时刻 ⟺ 列快照：双向，且改 SQL / 换连接必须同时清空两者")
    void 校验时刻与列快照双向() {
        String block = latestBlock("ck_report_dataset_validated_shape");
        assertThat(block)
                .as("用 OR 对偶表达双向等值：两个「只写一半」的方向都不合法")
                .contains("(validated_at IS NOT NULL AND columns_snapshot IS NOT NULL)")
                .contains("(validated_at IS NULL AND columns_snapshot IS NULL)");
        assertThat(block)
                .as("这一条只管「成对」，不管「几列」—— 列数由 ck_report_dataset_columns 管，"
                        + "**一条约束只管一个维度**")
                .doesNotContain("jsonb_array_length(columns_snapshot)");

        assertThat(latestBlock("ck_report_dataset_columns"))
                .as("校验过就至少有 1 列：0 列说明这条 SQL 没返回东西，那不该算「校验通过」")
                .contains("jsonb_typeof(columns_snapshot) = 'array'")
                .contains("jsonb_array_length(columns_snapshot) >= 1");

        Dataset fresh =
                Dataset.create(TENANT, "数据集", null, 1L, "select 1", null, NOW);
        assertThat(fresh.validatedAt()).isNull();
        assertThat(fresh.columns()).isNull();
        assertThat(fresh.validatedAt() == null == (fresh.columns() == null))
                .as("库层双条件在领域侧必须镜像成立")
                .isTrue();

        Dataset validated =
                fresh.applyValidation(List.of(new ColumnMeta("id", "int4", "NUMBER")), NOW);
        assertThat(validated.validatedAt()).isNotNull();
        assertThat(validated.columns()).hasSize(1);
        assertThat((validated.validatedAt() == null) == (validated.columns() == null)).isTrue();

        Dataset afterSql = validated.changeSql("select 2", null, NOW);
        assertThat(afterSql.validatedAt())
                .as("改 SQL 等于换数据 ⇒ 必须清空校验时刻，否则界面拿旧列快照渲染新 SQL")
                .isNull();
        assertThat(afterSql.columns()).isNull();

        Dataset afterConnection = validated.changeConnection(2L, NOW);
        assertThat(afterConnection.validatedAt()).as("换连接同理").isNull();
        assertThat(afterConnection.columns()).isNull();

        assertThatThrownBy(() -> fresh.applyValidation(List.of(), NOW))
                .as("0 列的快照必须拒 —— 库层 ck_report_dataset_columns 要求 ≥1")
                .isInstanceOf(NexoraException.class);

        // 四象限：只有 restore 能造出「只写一半」的行（它不校验业务形状）
        Dataset 历史行 =
                Dataset.restore(
                        1L, TENANT, "x", null, 1L, "select 1",
                        List.of(), List.of(new ColumnMeta("id", "int4", "NUMBER")), null,
                        0L, NOW, NOW, null);
        assertThat(历史行.validatedAt()).isNull();
        assertThat(历史行.columns()).isNotNull();
        assertThat(库层接受校验形状(历史行.validatedAt(), 历史行.columns()))
                .as("⚠️ restore 不校验业务形状（库里的行是已发生的事实）⇒ 探针必须走 applyValidation")
                .isFalse();
    }

    // ──────────────────────────────────────────────── 图表

    @Test
    @DisplayName("★ 图表类型：库层 8 种 == ChartType，且 8 种必须全部出现在搭配矩阵里")
    void 图表类型与库层一致() {
        Set<String> library = inList("ck_report_chart_type");
        Set<String> names = names(ChartType.values());
        assertThat(names).isEqualTo(library);
        assertThat(library)
                .containsExactlyInAnyOrder(
                        "TABLE", "LINE", "BAR", "AREA", "PIE", "FUNNEL", "KPI", "RANKING");

        String payload = checkExpression("ck_report_chart_type_payload");
        for (ChartType type : ChartType.values()) {
            assertThat(payload)
                    .as("⚠️ %s 必须出现在搭配矩阵里 —— 漏一种会让那种类型**永远插不进去**", type)
                    .contains("'" + type.name() + "'");
        }
        assertThat(ChartType.TABLE.aggregates()).isFalse();
        assertThat(ChartType.KPI.aggregates()).isTrue();
    }

    @Test
    @DisplayName("★★★ 类型 × 载荷矩阵：280 组穷举，库层解析结果 == requirePayload")
    void 类型载荷矩阵与库层一致() {
        List<Branch> branches = branches("ck_report_chart_type_payload");
        assertThat(branches)
                .as("矩阵必须是 4 个 OR 分支：TABLE / KPI / (PIE,FUNNEL,RANKING) / (LINE,BAR,AREA)")
                .hasSize(4);

        // ⚠️ 取值域必须**越过**领域层的上界各一格：否则「库层把上界从 5 放宽到 6」这种变异
        //    在 0..5 的枚举里根本观察不到（本轮实测的假绿）。
        int maxDims = Chart.MAX_DIMENSIONS + 1;
        int maxMetrics = Chart.MAX_METRICS + 1;
        int checked = 0;
        for (ChartType type : ChartType.values()) {
            for (int dims = 0; dims <= maxDims; dims++) {
                for (int metrics = 0; metrics <= maxMetrics; metrics++) {
                    boolean libraryAccepts = accepts(branches, type.name(), dims, metrics);
                    boolean domainAccepts = acceptsPayload(type, dims, metrics);
                    assertThat(domainAccepts)
                            .as(
                                    "⚠️ %s / 维度 %d / 度量 %d：库层%s，领域层%s —— "
                                            + "两边必须同判据",
                                    type,
                                    dims,
                                    metrics,
                                    libraryAccepts ? "放行" : "拒绝",
                                    domainAccepts ? "放行" : "拒绝")
                            .isEqualTo(libraryAccepts);
                    checked++;
                }
            }
        }
        assertThat(checked)
                .as("8 种类型 × 5 种维度数（0–4）× 7 种度量数（0–6）")
                .isEqualTo(8 * 5 * 7);

        // 两个方向各取一个具体例子，写清「错了会怎样」
        assertThat(accepts(branches, "PIE", 1, 2))
                .as("饼图 + 两个度量：前端只能画一个，另一个**静默丢掉** ⇒ 必须拒")
                .isFalse();
        assertThat(acceptsPayload(ChartType.PIE, 1, 2)).isFalse();
        assertThat(accepts(branches, "TABLE", 0, 0))
                .as("TABLE 是唯一「不分组、不聚合」的类型（原始行表格）")
                .isTrue();
    }

    @Test
    @DisplayName("★ 维度 ≤3 / 度量 ≤5：库层上界 == Chart 的常量")
    void 维度与度量上界与库层一致() {
        assertThat(latestBlock("ck_report_chart_group_by"))
                .contains("jsonb_typeof(group_by) = 'array'")
                .contains("jsonb_array_length(group_by) <= 3");
        assertThat(latestBlock("ck_report_chart_metrics"))
                .as("⚠️ 必须用 jsonb_array_length：array_length 对空数组返回 NULL，"
                        + "`BETWEEN 0 AND 5` 会静默通过")
                .contains("jsonb_array_length(metrics) BETWEEN 0 AND 5")
                .doesNotContainPattern("(?<!jsonb_)array_length\\(");

        assertThat(Chart.MAX_DIMENSIONS).isEqualTo(3);
        assertThat(Chart.MAX_METRICS).isEqualTo(5);

        assertThatThrownBy(() -> 图表(ChartType.BAR, 4, 1))
                .as("4 个维度：领域层先抛（400），库层的 <= 3 是第二道")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> 图表(ChartType.BAR, 1, 6))
                .isInstanceOf(NexoraException.class);
        assertThatCode(() -> 图表(ChartType.BAR, 2, 5)).doesNotThrowAnyException();
    }

    // ──────────────────────────────────────────────── 看板

    @Test
    @DisplayName("★ 看板布局：数组且 ≤24；「图表不重复」「x+w≤12」是应用层单侧")
    void 看板布局与库层一致() {
        assertThat(latestBlock("ck_report_dashboard_items"))
                .contains("jsonb_typeof(items) = 'array'")
                .contains("jsonb_array_length(items) <= 24");

        List<DashboardItem> twentyFour = new ArrayList<>();
        for (int index = 0; index < 24; index++) {
            twentyFour.add(new DashboardItem(index + 1, 0, 0, 12, 1));
        }
        assertThatCode(() -> DashboardItem.parseList(twentyFour)).doesNotThrowAnyException();

        List<DashboardItem> twentyFive = new ArrayList<>(twentyFour);
        twentyFive.add(new DashboardItem(99, 0, 0, 12, 1));
        assertThatThrownBy(() -> DashboardItem.parseList(twentyFive))
                .as("25 项必须 400，否则库层拒 ⇒ 500")
                .isInstanceOf(NexoraException.class);

        assertThatThrownBy(
                        () ->
                                DashboardItem.parseList(
                                        List.of(
                                                new DashboardItem(1, 0, 0, 6, 1),
                                                new DashboardItem(1, 6, 0, 6, 1))))
                .as("同一图表不能出现两次 —— **库层数得出个数，数不出 chartId 是否重复**（单侧）")
                .isInstanceOf(NexoraException.class);

        assertThatThrownBy(() -> new DashboardItem(1, 8, 0, 5, 1))
                .as("x + w ≤ 12：jsonb 里逐元素判断，CHECK 表达不了 ⇒ 应用层单侧")
                .isInstanceOf(NexoraException.class);
        assertThatCode(() -> new DashboardItem(1, 6, 0, 6, 1)).doesNotThrowAnyException();
        assertThatThrownBy(() -> new DashboardItem(1, 0, 0, 13, 1))
                .isInstanceOf(NexoraException.class);
    }

    // ──────────────────────────────────────────────── 结构

    @Test
    @DisplayName("★ 结构：名字唯一都是部分索引、同模块 FK 建了、跨模块 FK 不建")
    void 结构与迁移纪律() {
        String sql = read(MIGRATION);

        assertThat(sql)
                .as("软删后释放名字 ⇒ 三条唯一索引都必须带 WHERE deleted_at IS NULL")
                .contains("WHERE deleted_at IS NULL;");

        assertThat(sql)
                .as("chart → dataset 是**同模块**引用 ⇒ 必须建外键")
                .containsPattern("dataset_id\\s+BIGINT\\s+NOT NULL\\s+REFERENCES data\\.dataset \\(id\\)");
        assertThat(sql)
                .as("⚠️ connection_id 指向 M17，**跨模块不建外键**（AGENTS.md：模块自持数据库对象）")
                .doesNotContainPattern("connection_id\\s+BIGINT\\s+NOT NULL\\s+REFERENCES");

        assertThat(sql)
                .as("jsonb 里的 chartId 引用库层表达不了 ⇒ 只有应用层能校验")
                .containsPattern("items\\s+JSONB\\s+NOT NULL DEFAULT '\\[\\]'::jsonb");

        assertThat(sql).doesNotContain("${");
    }

    @Test
    @DisplayName("★ JSONB 里的枚举库层管不了（单侧登记）")
    void JSONB内枚举只有领域层管() {
        String sql = read(MIGRATION);

        assertThat(sql)
                .as("metrics 里每个度量的 aggregate 是 JSONB 内部字段，库层只能数个数")
                .doesNotContain("aggregate IN (");
        assertThat(Arrays.stream(AggregateType.values()).map(Enum::name))
                .containsExactly("SUM", "AVG", "COUNT", "MIN", "MAX");
        assertThat(Arrays.stream(SortOrder.values()).map(Enum::name))
                .containsExactly("NONE", "ASC", "DESC");

        MetricSpec metric = new MetricSpec("amount", AggregateType.SUM, null);
        assertThat(metric.label())
                .as("标签缺省 = SUM(amount)：前端直接显示，不用自己拼")
                .isEqualTo("SUM(amount)");
        assertThatThrownBy(() -> new MetricSpec("amount", null, null))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new MetricSpec("a b", AggregateType.SUM, null))
                .as("度量字段不得含空白 —— 它会原样进 SQL 的聚合表达式")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new ChartOptions(5001, SortOrder.NONE))
                .isInstanceOf(NexoraException.class);
        assertThat(new ChartOptions(1, null).sortBy()).isEqualTo(SortOrder.NONE);
    }

    // ──────────────────────────────────────────────── 夹具

    private static Chart 图表(ChartType type, int dims, int metrics) {
        List<String> groupBy = new ArrayList<>();
        for (int index = 0; index < dims; index++) {
            groupBy.add("col" + index);
        }
        List<MetricSpec> specs = new ArrayList<>();
        for (int index = 0; index < metrics; index++) {
            specs.add(new MetricSpec("m" + index, AggregateType.SUM, null));
        }
        return Chart.create(TENANT, "图", null, 1L, type, groupBy, specs, null, NOW);
    }

    private static boolean acceptsPayload(ChartType type, int dims, int metrics) {
        try {
            type.requirePayload(dims, metrics);
            return true;
        } catch (NexoraException expected) {
            return false;
        }
    }

    private static boolean 库层接受校验形状(Instant validatedAt, List<ColumnMeta> columns) {
        return (validatedAt != null && columns != null) || (validatedAt == null && columns == null);
    }

    // ──────────────────────────────────────────────── 解析

    /** 一个 OR 分支：类型集合 + 维度区间 + 度量区间。 */
    private record Branch(Set<String> types, Range dims, Range metrics) {

        boolean accepts(String type, int dimensionCount, int metricCount) {
            return types.contains(type)
                    && dims.contains(dimensionCount)
                    && metrics.contains(metricCount);
        }
    }

    /** 闭区间。 */
    private record Range(int min, int max) {

        boolean contains(int value) {
            return value >= min && value <= max;
        }
    }

    /**
     * 把搭配矩阵解析成 4 个分支。
     *
     * <p>⚠️ <strong>必须从 SQL 解析，不能手抄</strong>：手抄的镜像与库层各改各的，
     * 变异打在库层上时镜像不会跟着变 ⇒ 测不出来。
     *
     * @param constraintName 约束名
     * @return 分支列表
     */
    private static List<Branch> branches(String constraintName) {
        String expression = checkExpression(constraintName);
        String inner = expression.substring(1, expression.length() - 1);
        List<Branch> parsed = new ArrayList<>();
        for (String group : topLevelGroups(inner)) {
            Set<String> types = new LinkedHashSet<>();
            Matcher eq = TYPE_EQ.matcher(group);
            while (eq.find()) {
                types.add(eq.group(1));
            }
            Matcher in = TYPE_IN.matcher(group);
            while (in.find()) {
                types.addAll(quoted(in.group(1)));
            }
            parsed.add(new Branch(types, range(DIMS, group), range(METRICS, group)));
        }
        return parsed;
    }

    private static boolean accepts(List<Branch> branches, String type, int dims, int metrics) {
        return branches.stream().anyMatch(branch -> branch.accepts(type, dims, metrics));
    }

    private static Range range(Pattern pattern, String group) {
        Matcher matcher = pattern.matcher(group);
        assertThat(matcher.find()).as("分支里没有找到条件：%s", group).isTrue();
        if (matcher.group(1) != null) {
            int exact = Integer.parseInt(matcher.group(1));
            return new Range(exact, exact);
        }
        return new Range(Integer.parseInt(matcher.group(2)), Integer.parseInt(matcher.group(3)));
    }

    /**
     * 取一个 {@code CHECK} 的<strong>括号配对</strong>表达式。
     *
     * @param constraintName 约束名
     * @return 从 {@code (} 到配对 {@code )} 的原文
     */
    private static String checkExpression(String constraintName) {
        String block = latestBlock(constraintName);
        int index = block.indexOf("CHECK");
        assertThat(index).as("%s 不是 CHECK 形态", constraintName).isGreaterThanOrEqualTo(0);
        String rest = block.substring(index + "CHECK".length()).trim();
        assertThat(rest).as("%s 的 CHECK 后面不是括号", constraintName).startsWith("(");
        int depth = 0;
        for (int position = 0; position < rest.length(); position++) {
            char ch = rest.charAt(position);
            if (ch == '(') {
                depth++;
            } else if (ch == ')') {
                depth--;
                if (depth == 0) {
                    return rest.substring(0, position + 1);
                }
            }
        }
        throw new AssertionError("括号不配对：" + rest);
    }

    /**
     * 取一段文本里<strong>顶层</strong>的括号组（嵌套的算在父组里）。
     *
     * @param text 文本
     * @return 各顶层组的内容（不含外层括号）
     */
    private static List<String> topLevelGroups(String text) {
        List<String> groups = new ArrayList<>();
        int depth = 0;
        int start = -1;
        for (int position = 0; position < text.length(); position++) {
            char ch = text.charAt(position);
            if (ch == '(') {
                if (depth == 0) {
                    start = position;
                }
                depth++;
            } else if (ch == ')') {
                depth--;
                if (depth == 0 && start >= 0) {
                    groups.add(text.substring(start + 1, position));
                    start = -1;
                }
            }
        }
        return groups;
    }

    private static Set<String> inList(String constraintName) {
        Matcher list = IN_LIST.matcher(latestBlock(constraintName));
        assertThat(list.find()).as("%s 不是 IN (...) 形态", constraintName).isTrue();
        return quoted(list.group(1));
    }

    private static Set<String> quoted(String text) {
        Matcher quoted = QUOTED.matcher(text);
        Set<String> values = new LinkedHashSet<>();
        while (quoted.find()) {
            values.add(quoted.group(1));
        }
        assertThat(values).as("没有解析出任何单引号字面量：%s", text).isNotEmpty();
        return values;
    }

    private static Set<String> names(ChartType[] values) {
        return Arrays.stream(values)
                .map(Enum::name)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static String latestBlock(String constraintName) {
        Pattern marker =
                Pattern.compile(
                        "(?<!ON\\s)(?<!DROP\\s)CONSTRAINT\\s+"
                                + Pattern.quote(constraintName) + "\\b");
        String sql = read(MIGRATION);
        Matcher matcher = marker.matcher(sql);
        String found = null;
        while (matcher.find()) {
            int start = matcher.start();
            int end = sql.indexOf(';', start);
            int next = sql.indexOf("CONSTRAINT ", start + 1);
            if (next >= 0 && (end < 0 || next < end)) {
                end = next;
            }
            found = sql.substring(start, end < 0 ? sql.length() : end);
        }
        assertThat(found).as("所有迁移里都找不到约束 %s", constraintName).isNotNull();
        return found;
    }

    private static String read(String resource) {
        try (InputStream in =
                ReportEnumConsistencyTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertThat(in).as("测试类路径上找不到 %s", resource).isNotNull();
            return stripComments(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    /**
     * 剥掉 {@code --} 行注释。
     *
     * <p>⚠️ 必须剥（M15 的教训）：注释常写在两个 {@code CONSTRAINT} 之间，截块会把它吞进来；
     * 而「断言某段文字存在」会被<strong>注释里的同段文字</strong>满足 ⇒ 假绿。
     *
     * @param sql 迁移全文
     * @return 去注释后的文本
     */
    private static String stripComments(String sql) {
        StringBuilder out = new StringBuilder(sql.length());
        for (String line : sql.split("\n", -1)) {
            if (line.trim().startsWith("--")) {
                out.append('\n');
            } else {
                out.append(line).append('\n');
            }
        }
        return out.toString();
    }
}

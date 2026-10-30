package com.nexora.log.domain.model;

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
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 枚举 / 值对象与库层 {@code CHECK} 约束的一致性（M13 的枚举守卫）。
 *
 * <h2>本模块的守卫价值集中在三类</h2>
 * <ol>
 *   <li><strong>★ 两条「形状」约束</strong>：{@code ck_log_source_shape}（{@code kind} 与三个
 *       配置字段<u>恰好</u>一个）与 {@code ck_log_rule_shape}（{@code condition_kind} 与
 *       {@code pattern} 恰好匹配）。漂移的后果<strong>不是报错</strong>，而是
 *       「采回来的东西不对」/「规则永远不响」——最难发现的一类故障。</li>
 *   <li><strong>三条「状态 ⇔ 时间戳」双向条件</strong>：游标失败形状、告警状态形状、
 *       告警时间顺序。它们让「这条规则现在响没响」有唯一答案。</li>
 *   <li><strong>四个值对象的字符集 / 边界</strong>：单元名、容器名、日志路径、采集间隔。
 *       其中日志路径是<strong>注入面</strong>（会进远端 shell 命令），字符集是唯一防线。</li>
 * </ol>
 *
 * <h2>★ 探针等价必须先扣掉「归一」</h2>
 * <p>{@link LogRule#requirePatternShape} 会把空白 pattern 归一成 {@code null}。
 * 因此不能拿「原始入参」去和库层比——库层看到的永远是<strong>归一后要写进列的那个值</strong>。
 * 本测试对规则形状的断言因此写成：<strong>领域层决定写入的值必须满足库层形状</strong>。
 *
 * <h2>★ 一条刻意不对称</h2>
 * <p>{@code KEYWORD} + 空白 pattern：领域层拒绝（400），库层会放行（{@code '  '} 不是 NULL）。
 * 方向是<strong>领域更严</strong>，安全；但它被显式钉住，以免有人把领域层放宽成
 * 「空白也算有 pattern」——那会让规则每轮评估都命中空串。
 *
 * <h2>⚠️ 两处「库层管不了」的登记</h2>
 * <ul>
 *   <li>{@code channels} <strong>元素不重复</strong>：PG 不允许 CHECK 里写子查询，
 *       领域构造器是<strong>唯一防线</strong>（见 {@code ck_log_rule_channels_not_empty} 附近的注释）；</li>
 *   <li>{@code last_failure_kind} 的<strong>取值集合</strong>：库层只有
 *       {@code varchar(32)}，没有枚举 CHECK —— 因此 {@link LogFailureKind} 与库层
 *       没有可比对象，本测试<strong>不</strong>为它编一条假守卫。</li>
 * </ul>
 */
class LogEnumConsistencyTest {

    /** 本模块唯一的迁移：日志源 / 游标 / 规则 / 告警。 */
    private static final String V1300 = "db/migration/log/V1300__log_core.sql";

    private static final List<String> MIGRATIONS = List.of(V1300);

    /** 匹配 {@code IN ( ... )}（含 {@code NOT IN}），跨行也匹配。 */
    private static final Pattern IN_LIST = Pattern.compile("IN\\s*\\(([^)]*)\\)");

    /** 匹配 {@code 'XXX'}。 */
    private static final Pattern QUOTED = Pattern.compile("'([^']*)'");

    /** 匹配 {@code ~ '正则'} / {@code ~* '正则'}。 */
    private static final Pattern REGEX_LITERAL = Pattern.compile("~\\*?\\s*'([^']*)'");

    /** 匹配 {@code = 'XXX'}。 */
    private static final Pattern EQUALS_LITERAL = Pattern.compile("=\\s*'([^']*)'");

    /** 匹配 {@code BETWEEN a AND b}。 */
    private static final Pattern BETWEEN = Pattern.compile("BETWEEN\\s+(-?\\d+)\\s+AND\\s+(-?\\d+)");

    /** 匹配形状子句里的「某列必须非空」。 */
    private static final Pattern REQUIRED_COLUMN = Pattern.compile("(\\w+)\\s+IS NOT NULL");

    /** 匹配形状子句里的「某列必须为空」。 */
    private static final Pattern FORBIDDEN_COLUMN = Pattern.compile("(\\w+)\\s+IS NULL");

    /** 日志源三个「按 kind 恰好一个」的配置列，顺序与库层列序一致。 */
    private static final List<String> SOURCE_COLUMNS =
            List.of("unit_name", "log_path", "container_name");

    /**
     * POSIX {@code [[:cntrl:]]} 的等价 Java 形态。
     *
     * <p>标准定义：{@code 0x00–0x1F} 与 {@code 0x7F}。这是本测试唯一「翻译而非解析」的地方，
     * 因此另有一条断言确认 SQL 里确实写的是该类。
     */
    private static final Pattern CONTROL_CHAR = Pattern.compile("[\u0000-\u001F\u007F]");

    private static final Instant NOW = Instant.parse("2026-10-30T00:00:00Z");

    private static final String OPERATOR = "tester";

    // ------------------------------------------------------------ 枚举集合

    @Test
    @DisplayName("★ SourceKind 的取值集合 == ck_log_source_kind 与 ck_log_cursor_kind（同一枚举出现两次）")
    void 日志源类型与库层一致() {
        assertThat(names(SourceKind.values())).isEqualTo(inList("ck_log_source_kind"));
        // 游标表冗余存了一份 kind（解析游标形态时不必回查源表）——两条约束必须同集合，
        // 否则「源表能写 DOCKER、游标表却认不出 DOCKER」，表现为游标永远解析失败。
        assertThat(inList("ck_log_cursor_kind"))
                .as("游标表的 kind 是源表的冗余副本，两条 CHECK 必须完全一致")
                .isEqualTo(inList("ck_log_source_kind"));
        assertThat(inList("ck_log_source_kind"))
                .as("三类来源 = 三条读取命令，一一对应")
                .containsExactlyInAnyOrder("SYSTEMD", "FILE", "DOCKER");
    }

    @Test
    @DisplayName("ConditionKind 的取值集合 == ck_log_rule_condition_kind 的 IN 列表")
    void 规则条件类型与库层一致() {
        assertThat(names(ConditionKind.values())).isEqualTo(inList("ck_log_rule_condition_kind"));
        assertThat(inList("ck_log_rule_condition_kind"))
                .containsExactlyInAnyOrder("KEYWORD", "REGEX", "VOLUME");
    }

    @Test
    @DisplayName("AlertSeverity 的取值集合 == ck_log_rule_severity 的 IN 列表（与 M12 同名同值但各自一份）")
    void 告警级别与库层一致() {
        assertThat(names(AlertSeverity.values())).isEqualTo(inList("ck_log_rule_severity"));
        assertThat(inList("ck_log_rule_severity"))
                .as("只有两档：日志告警没有 INFO（INFO 不叫告警）")
                .containsExactlyInAnyOrder("WARNING", "CRITICAL");
    }

    @Test
    @DisplayName("LogRuleState 的取值集合 == ck_log_alert_state 的 IN 列表（两态，与 M12 四态刻意不同）")
    void 告警状态与库层一致() {
        assertThat(names(LogRuleState.values())).isEqualTo(inList("ck_log_alert_state"));
        assertThat(inList("ck_log_alert_state"))
                .as("没有 PENDING（阈值本身就是「窗口内 ≥ N 次」）与 OK（「从未触发」= 没有行）")
                .containsExactlyInAnyOrder("FIRING", "RESOLVED");
    }

    // ------------------------------------------------------------ 形状：日志源

    @Test
    @DisplayName("★★ kind 与三个配置字段「恰好一个」：ck_log_source_shape 与 requireShape 在 3×8 组合上一致")
    void 日志源形状与库层一致() {
        List<Clause> clauses = shapeClauses("ck_log_source_shape");
        assertThat(clauses)
                .as("形状约束应有三个子句，一个 kind 一个")
                .hasSize(SourceKind.values().length);

        Map<String, String> requiredByKind = new LinkedHashMap<>();
        for (Clause clause : clauses) {
            assertThat(clause.kinds())
                    .as("每个子句必须恰好钉住一个 kind")
                    .hasSize(1);
            assertThat(clause.required())
                    .as("每个 kind 恰好有一个必须非空的列")
                    .hasSize(1);
            assertThat(clause.forbidden())
                    .as("其余两列必须为空")
                    .hasSize(2);

            String kind = clause.kinds().iterator().next();
            String required = clause.required().iterator().next();
            Set<String> union = new LinkedHashSet<>(clause.required());
            union.addAll(clause.forbidden());
            assertThat(union)
                    .as("%s 的子句必须覆盖全部三个配置列", kind)
                    .containsExactlyInAnyOrderElementsOf(SOURCE_COLUMNS);
            requiredByKind.put(kind, required);
        }
        assertThat(requiredByKind.keySet())
                .as("库层钉住的 kind 必须恰好是 SourceKind 的全部取值")
                .containsExactlyInAnyOrderElementsOf(names(SourceKind.values()));

        // 领域层：SourceKind 声明的「哪个字段属于我」必须与库层 required 列一一对应。
        // 逐个 kind × 8 个子集做等价探测——「两个都填」与「都不填」是最危险的两类。
        for (SourceKind kind : SourceKind.values()) {
            for (Set<String> provided : subsets(SOURCE_COLUMNS)) {
                boolean dbAccepts = provided.equals(Set.of(requiredByKind.get(kind.name())));
                boolean domainAccepts =
                        accepts(() -> LogSource.requireShape(
                                kind,
                                provided.contains("unit_name") ? new UnitName("nginx") : null,
                                provided.contains("log_path")
                                        ? new LogPath("/var/log/nginx.log") : null,
                                provided.contains("container_name")
                                        ? new ContainerName("web") : null));
                assertThat(domainAccepts)
                        .as(
                                "%s 提供 %s：库层判定 %s，领域层判定 %s。"
                                        + "两个都填或都不填会让「这个源到底读什么」没有唯一答案",
                                kind, provided, dbAccepts, domainAccepts)
                        .isEqualTo(dbAccepts);
            }
        }
    }

    @Test
    @DisplayName("UnitName 字符集 == ck_log_source_unit_charset 逐串一致")
    void 单元名字符集与库层一致() {
        assertProbesAgree(
                "ck_log_source_unit_charset",
                regexOf("ck_log_source_unit_charset"),
                value -> accepts(() -> new UnitName(value)),
                List.of(
                        "nginx",
                        "nginx.service",
                        "user@1000.service",
                        "a".repeat(128),
                        "a".repeat(129),
                        // 白名单外：冒号被刻意排除（极少数单元名用它，收窄是安全方向）
                        "nginx:1",
                        // 空格 / 引号 / 分号 / 换行都是命令注入面
                        "nginx service",
                        "nginx'",
                        "nginx;rm -rf /",
                        "nginx\nrm -rf /",
                        "$(id)",
                        ""));
    }

    @Test
    @DisplayName("ContainerName 字符集 == ck_log_source_container_charset 逐串一致")
    void 容器名字符集与库层一致() {
        assertProbesAgree(
                "ck_log_source_container_charset",
                regexOf("ck_log_source_container_charset"),
                value -> accepts(() -> new ContainerName(value)),
                List.of(
                        "web",
                        "web-1",
                        "my_app.api",
                        "0abc",
                        "a".repeat(128),
                        "a".repeat(129),
                        // 首字符不能是 -：docker logs --privileged 会被当成选项
                        "-web",
                        "_web",
                        ".web",
                        "web api",
                        "web;id",
                        ""));
    }

    @Test
    @DisplayName("LogPath 形状 == ck_log_source_path_shape（绝对路径 / 无控制字符 / ≤512）")
    void 日志路径与库层一致() {
        String block = latestBlock("ck_log_source_path_shape");
        String prefix = likePrefix("ck_log_source_path_shape");
        int limit = lessEqualInt("ck_log_source_path_shape");
        assertThat(prefix).as("必须是绝对路径").isEqualTo("/");
        assertThat(limit).isEqualTo(LogPath.MAX_LENGTH);
        assertThat(block)
                .as("控制字符用 POSIX 字符类挡——换行能把一条命令变成两条")
                .contains("[[:cntrl:]]");

        List<String> probes = List.of(
                "/var/log/nginx/access.log",
                // 空格与中文刻意允许（真实路径会有；单引号包裹能处理）
                "/var/log/my app/x.log",
                "/var/log/日志/x.log",
                "/",
                // 非绝对路径：取决于远端 shell 的当前目录，平台不知道也不承诺
                "var/log/x.log",
                "relative.log",
                "",
                // 控制字符（含换行）
                "/var/log/x\n.log",
                "/var/log/x\u0000.log",
                "/var/log/x\u001f.log",
                "/var/log/x\u007f.log",
                // 长度边界
                "/" + "a".repeat(511),
                "/" + "a".repeat(512));

        for (String probe : probes) {
            boolean dbAccepts = dbPathAccepts(prefix, limit, probe);
            assertThat(accepts(() -> new LogPath(probe)))
                    .as(
                            "log_path 探针与库层判定不一致（库层：LIKE '%s%%' 且无 [[:cntrl:]] 且 ≤ %d）",
                            prefix, limit)
                    .isEqualTo(dbAccepts);
        }

        // 显式钉住两条边界的方向，避免上面「两边都拒绝」掩盖了「谁在拒绝」
        assertThat(dbPathAccepts(prefix, limit, "/" + "a".repeat(511))).isTrue();
        assertThat(dbPathAccepts(prefix, limit, "/" + "a".repeat(512))).isFalse();
    }

    @Test
    @DisplayName("采集间隔边界 == ck_log_source_interval 的 BETWEEN 30 AND 3600")
    void 采集间隔与库层一致() {
        int[] bounds = betweenBounds("ck_log_source_interval");
        assertThat(LogSource.MIN_INTERVAL_SECONDS).isEqualTo(bounds[0]);
        assertThat(LogSource.MAX_INTERVAL_SECONDS).isEqualTo(bounds[1]);
        assertThat(bounds[0])
                .as("下限 30 秒防「SSH 风暴」——比它更小会让反压失效")
                .isEqualTo(30);

        assertThatCode(() -> 日志源(bounds[0])).doesNotThrowAnyException();
        assertThatCode(() -> 日志源(bounds[1])).doesNotThrowAnyException();
        assertThatThrownBy(() -> 日志源(bounds[0] - 1)).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> 日志源(bounds[1] + 1)).isInstanceOf(NexoraException.class);
    }

    // ------------------------------------------------------------ 形状：游标

    @Test
    @DisplayName("★ 游标失败形状双向：ck_log_cursor_failure_shape 与 markSuccess / markFailure 产出一致")
    void 游标失败形状与库层一致() {
        List<Clause> clauses = shapeClauses("ck_log_cursor_failure_shape");
        assertThat(clauses)
                .as("双向形状：零失败 ⇔ 没有失败原因")
                .hasSize(2);
        assertThat(clauses.get(0).forbidden())
                .as("零失败时必须没有失败原因")
                .containsExactly("last_failure_kind");
        assertThat(clauses.get(1).required())
                .as("有失败时必须有失败原因")
                .containsExactly("last_failure_kind");

        // 用完整构造器而不是 new SourceCursor(LogSource, now)：后者要求源已持久化（id 非空）
        SourceCursor cursor =
                new SourceCursor(2L, 1L, 3L, SourceKind.SYSTEMD, "", null, 0, null, NOW);
        assertFailureShapeSatisfied("初始游标", cursor);

        cursor.markFailure(LogFailureKind.UNREACHABLE.name(), NOW);
        assertThat(cursor.consecutiveFailures()).isEqualTo(1);
        assertThat(cursor.lastFailureKind()).isEqualTo(LogFailureKind.UNREACHABLE.name());
        assertFailureShapeSatisfied("记一次失败", cursor);

        cursor.markFailure(LogFailureKind.TIMEOUT.name(), NOW);
        assertFailureShapeSatisfied("再记一次失败", cursor);

        cursor.markSuccess("__CURSOR=abc", NOW);
        assertThat(cursor.consecutiveFailures()).isZero();
        assertThat(cursor.lastFailureKind())
                .as("成功必须把失败原因一起清空，否则「零失败却带着原因」自相矛盾")
                .isNull();
        assertFailureShapeSatisfied("记一次成功", cursor);
    }

    // ------------------------------------------------------------ 形状：规则

    @Test
    @DisplayName("★ condition_kind 与 pattern 恰好匹配：领域层写入的值必须满足 ck_log_rule_shape")
    void 规则形状与库层一致() {
        List<Clause> clauses = shapeClauses("ck_log_rule_shape");
        assertThat(clauses).as("两个子句：VOLUME 无 pattern / 其余有 pattern").hasSize(2);

        Set<String> withoutPattern = new LinkedHashSet<>();
        Set<String> withPattern = new LinkedHashSet<>();
        for (Clause clause : clauses) {
            assertThat(clause.kinds()).as("每个子句必须钉住至少一个 kind").isNotEmpty();
            if (clause.forbidden().contains("pattern")) {
                assertThat(clause.required()).as("同一子句不能既要求又禁止 pattern").isEmpty();
                withoutPattern.addAll(clause.kinds());
            } else {
                assertThat(clause.required())
                        .as("要求 pattern 的子句必须写 pattern IS NOT NULL")
                        .containsExactly("pattern");
                withPattern.addAll(clause.kinds());
            }
        }

        assertThat(withoutPattern).containsExactly("VOLUME");
        assertThat(withPattern).containsExactlyInAnyOrder("KEYWORD", "REGEX");
        Set<String> union = new LinkedHashSet<>(withoutPattern);
        union.addAll(withPattern);
        assertThat(union)
                .as("两个子句必须覆盖 ConditionKind 的全部取值——漏一个就是「这个 kind 写不进去」")
                .containsExactlyInAnyOrderElementsOf(names(ConditionKind.values()));

        // 关键断言：领域层「决定写入的值」必须满足库层形状。
        // 拿原始入参去比会得到假红——空白 pattern 会被归一成 null，库层看到的是 null。
        for (ConditionKind kind : ConditionKind.values()) {
            for (String raw : Arrays.asList(null, "", "   ", "error", "5\\d\\d", "a".repeat(512))) {
                String stored;
                try {
                    stored = LogRule.requirePatternShape(kind, raw);
                } catch (NexoraException rejected) {
                    // 领域层拒绝的输入根本不会入库 —— 但要确认库层也不会接受它的原始形态，
                    // 否则就是「领域拒绝、库层接受」，方向安全却说明两侧口径不同。
                    continue;
                }
                boolean patternPresent = stored != null;
                boolean dbAccepts =
                        withoutPattern.contains(kind.name())
                                ? !patternPresent
                                : patternPresent;
                assertThat(dbAccepts)
                        .as(
                                "%s 的 pattern 归一后为 %s，库层形状判定为 %s。"
                                        + "漂移的后果不是报错，而是规则永远不响或每轮都命中",
                                kind, stored, dbAccepts)
                        .isTrue();
            }
        }

        // ★ 刻意不对称：KEYWORD + 空白，领域层拒绝而库层会放行（'  ' 不是 NULL）。
        // 方向是「领域更严」——放宽它会让规则每轮评估都命中空串。
        assertThatThrownBy(() -> LogRule.requirePatternShape(ConditionKind.KEYWORD, "   "))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> LogRule.requirePatternShape(ConditionKind.VOLUME, "error"))
                .as("VOLUME 带 pattern 同样自相矛盾")
                .isInstanceOf(NexoraException.class);
        assertThat(LogRule.requirePatternShape(ConditionKind.VOLUME, "   "))
                .as("VOLUME 的空白 pattern 归一为 null（而不是报错）")
                .isNull();
    }

    @Test
    @DisplayName("窗口 / 阈值 / 冷却三个边界 == 库层 BETWEEN 的上下界")
    void 规则数值边界与库层一致() {
        int[] window = betweenBounds("ck_log_rule_window");
        assertThat(LogRule.MIN_WINDOW_SECONDS).isEqualTo(window[0]);
        assertThat(LogRule.MAX_WINDOW_SECONDS).isEqualTo(window[1]);
        assertThat(window[0]).as("下限 = 评估周期，更短没有意义").isEqualTo(60);

        int[] threshold = betweenBounds("ck_log_rule_threshold");
        assertThat(threshold[0]).as("阈值下界是 1（0 会让规则永远命中）").isEqualTo(1);
        assertThat(LogRule.MAX_THRESHOLD).isEqualTo(threshold[1]);

        int[] silence = betweenBounds("ck_log_rule_silence");
        assertThat(silence[0]).as("0 = 持续期间不重发").isZero();
        assertThat(LogRule.MAX_SILENCE_MINUTES).isEqualTo(silence[1]);

        // 领域层必须在同一组边界上拒绝越界值
        assertThatThrownBy(() -> 规则(window[0] - 1, 1, 0)).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> 规则(window[1] + 1, 1, 0)).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> 规则(300, threshold[0] - 1, 0)).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> 规则(300, threshold[1] + 1, 0)).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> 规则(300, 1, silence[0] - 1)).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> 规则(300, 1, silence[1] + 1)).isInstanceOf(NexoraException.class);
        assertThatCode(() -> 规则(window[0], threshold[0], silence[0])).doesNotThrowAnyException();
        assertThatCode(() -> 规则(window[1], threshold[1], silence[1])).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("★ 渠道非空 == ck_log_rule_channels_not_empty，去重是库层管不了的")
    void 通知渠道与库层一致() {
        String block = latestBlock("ck_log_rule_channels_not_empty");
        assertThat(block)
                .as("用 cardinality 而不是 <> '{}'：语义是元素个数，对 NULL 也安全")
                .contains("cardinality");

        assertThatThrownBy(() -> 规则(List.of()))
                .as("空渠道 = 告警发了但没人收，且不报错——必须在构造时拒绝")
                .isInstanceOf(NexoraException.class);

        // ⚠️ 「元素不重复」库层拦不住（PG 不允许 CHECK 里写子查询），
        // 领域构造器是唯一防线。这一条没有库层对照，是本模块唯一「单侧」的守卫。
        assertThatThrownBy(() -> 规则(List.of("EMAIL", "EMAIL")))
                .as("重复被拒绝而不是静默去重——静默去重会让「我明明配了两个」变成查不出的差异")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> 规则(List.of("EMAIL", " ")))
                .as("空白渠道必须拒绝")
                .isInstanceOf(NexoraException.class);
        assertThat(规则(List.of("EMAIL", "WEBHOOK")).channels())
                .containsExactly("EMAIL", "WEBHOOK");
    }

    // ------------------------------------------------------------ 形状：告警

    @Test
    @DisplayName("★ 告警状态形状：ck_log_alert_state_shape 的子句 == LogRuleState，且领域层产出的组合都满足它")
    void 告警状态形状与库层一致() {
        Map<String, Clause> clauses = clausesByKind("ck_log_alert_state_shape");
        assertThat(clauses.keySet())
                .as("形状约束必须恰好覆盖 LogRuleState 的全部取值")
                .containsExactlyInAnyOrderElementsOf(names(LogRuleState.values()));

        for (Clause clause : clauses.values()) {
            assertThat(clause.required())
                    .as("两个状态都要求 fired_at 有值——「在响但不知道何时开始」没有意义")
                    .contains("fired_at");
        }
        assertThat(clauses.get("FIRING").forbidden())
                .as("FIRING 必须没有 resolved_at")
                .contains("resolved_at");
        assertThat(clauses.get("RESOLVED").required())
                .as("RESOLVED 必须有 resolved_at")
                .contains("resolved_at");

        LogAlert alert = new LogAlert(1L, 2L, 5, NOW);
        assertAlertShapeSatisfied(clauses, "新建（FIRING）", alert);

        alert.resolve(0, NOW.plusSeconds(60));
        assertAlertShapeSatisfied(clauses, "进入 RESOLVED", alert);

        // 重新触发必须覆写 fired_at 并清空 resolved_at，否则 FIRING 带着 resolved_at
        alert.enterFiring(9, NOW.plusSeconds(120));
        assertThat(alert.resolvedAt()).isNull();
        assertAlertShapeSatisfied(clauses, "重新进入 FIRING", alert);
    }

    @Test
    @DisplayName("告警时间顺序：resolve 之后 resolved_at >= fired_at（== ck_log_alert_time_order）")
    void 告警时间顺序与库层一致() {
        String block = latestBlock("ck_log_alert_time_order");
        assertThat(block)
                .as("跨列比较 ORM 表达不了，只能靠库层；领域层负责不产生违反它的组合")
                .contains("resolved_at >= fired_at");

        LogAlert alert = new LogAlert(1L, 2L, 3, NOW);
        alert.resolve(0, NOW.plusSeconds(90));
        assertThat(alert.resolvedAt()).isAfterOrEqualTo(alert.firedAt());

        // 重新触发把 fired_at 推到更晚，resolved_at 同时清空——顺序自然保持
        alert.enterFiring(4, NOW.plusSeconds(180));
        alert.resolve(0, NOW.plusSeconds(240));
        assertThat(alert.resolvedAt()).isAfterOrEqualTo(alert.firedAt());
    }

    // ------------------------------------------------------------ 夹具

    private static LogSource 日志源(int intervalSeconds) {
        return new LogSource(
                1L, 2L, "nginx", SourceKind.SYSTEMD,
                new UnitName("nginx"), null, null,
                intervalSeconds, OPERATOR, NOW);
    }

    private static LogRule 规则(int window, int threshold, int silence) {
        return new LogRule(
                1L, "错误激增", 2L, ConditionKind.KEYWORD, "error",
                window, threshold, AlertSeverity.CRITICAL, silence,
                List.of("EMAIL"), OPERATOR, NOW);
    }

    private static LogRule 规则(List<String> channels) {
        return new LogRule(
                1L, "错误激增", 2L, ConditionKind.KEYWORD, "error",
                300, 10, AlertSeverity.WARNING, 0,
                channels, OPERATOR, NOW);
    }

    private static void assertFailureShapeSatisfied(String stage, SourceCursor cursor) {
        boolean consistent =
                cursor.consecutiveFailures() == 0
                        ? cursor.lastFailureKind() == null
                        : cursor.lastFailureKind() != null;
        assertThat(consistent)
                .as(
                        "%s 之后游标自相矛盾（failures=%d、kind=%s）——"
                                + "库层 ck_log_cursor_failure_shape 会拒绝，用户拿到 500",
                        stage, cursor.consecutiveFailures(), cursor.lastFailureKind())
                .isTrue();
    }

    private static void assertAlertShapeSatisfied(
            Map<String, Clause> clauses, String stage, LogAlert alert) {
        Clause clause = clauses.get(alert.state().name());
        assertThat(clause)
                .as("%s 之后的状态 %s 在库层形状约束里没有对应子句", stage, alert.state())
                .isNotNull();

        Set<String> present = new LinkedHashSet<>();
        if (alert.firedAt() != null) {
            present.add("fired_at");
        }
        if (alert.resolvedAt() != null) {
            present.add("resolved_at");
        }

        assertThat(present)
                .as("%s 之后缺列：库层要求 %s", stage, clause.required())
                .containsAll(clause.required());
        Set<String> violated = new LinkedHashSet<>(clause.forbidden());
        violated.retainAll(present);
        assertThat(violated)
                .as("%s 之后多列：库层要求这些列为空 %s", stage, clause.forbidden())
                .isEmpty();
    }

    // ------------------------------------------------------------ 解析

    /**
     * 形状约束的一个子句：钉住的取值集合 + 必须非空的列 + 必须为空的列。
     *
     * @param kinds     该子句适用的取值（{@code = 'X'} 或 {@code IN (...)}）
     * @param required  必须非空的列
     * @param forbidden 必须为空的列
     */
    private record Clause(Set<String> kinds, Set<String> required, Set<String> forbidden) {}

    /**
     * 解析「{@code (kind = 'X' AND a IS NOT NULL AND b IS NULL) OR (...)}」形态的约束。
     *
     * <p>这类约束在库里出现了三处（日志源形状、规则形状、告警状态形状），
     * 写法一致，因此用一个解析器覆盖——但<strong>每处的语义仍由各自的用例断言</strong>，
     * 不能只靠「解析成功」当作通过。
     *
     * @param constraintName 约束名
     * @return 子句列表（顺序即库层书写顺序）
     */
    private static List<Clause> shapeClauses(String constraintName) {
        String block = latestBlock(constraintName);
        List<Clause> clauses = new ArrayList<>();
        for (String raw : block.split("\\s+OR\\s+")) {
            Set<String> kinds = new LinkedHashSet<>();
            Matcher equals = EQUALS_LITERAL.matcher(raw);
            while (equals.find()) {
                kinds.add(equals.group(1));
            }
            Matcher in = IN_LIST.matcher(raw);
            while (in.find()) {
                Matcher quoted = QUOTED.matcher(in.group(1));
                while (quoted.find()) {
                    kinds.add(quoted.group(1));
                }
            }
            Set<String> required = new LinkedHashSet<>();
            Matcher req = REQUIRED_COLUMN.matcher(raw);
            while (req.find()) {
                required.add(req.group(1));
            }
            Set<String> forbidden = new LinkedHashSet<>();
            Matcher forb = FORBIDDEN_COLUMN.matcher(raw);
            while (forb.find()) {
                forbidden.add(forb.group(1));
            }
            clauses.add(new Clause(kinds, required, forbidden));
        }
        assertThat(clauses).as("%s 解析不出任何子句", constraintName).isNotEmpty();
        return clauses;
    }

    /**
     * 按「每个子句恰好一个取值」展开成 取值 → 子句。
     *
     * @param constraintName 约束名
     * @return 有序映射
     */
    private static Map<String, Clause> clausesByKind(String constraintName) {
        Map<String, Clause> byKind = new LinkedHashMap<>();
        for (Clause clause : shapeClauses(constraintName)) {
            assertThat(clause.kinds())
                    .as("%s 的子句必须恰好钉住一个取值，才能按取值查表", constraintName)
                    .hasSize(1);
            byKind.put(clause.kinds().iterator().next(), clause);
        }
        return byKind;
    }

    /**
     * 库层日志路径判定（{@code LIKE '/%' AND !~ '[[:cntrl:]]' AND length <= N}）。
     *
     * <p>前缀与长度上限<strong>从 SQL 里解析</strong>（不抄常量）；
     * POSIX 字符类 {@code [[:cntrl:]]} 按标准定义翻译为 {@link #CONTROL_CHAR}。
     *
     * @param prefix 前缀
     * @param limit  长度上限
     * @param path   探针
     * @return 库层是否接受
     */
    private static boolean dbPathAccepts(String prefix, int limit, String path) {
        return path.startsWith(prefix)
                && !CONTROL_CHAR.matcher(path).find()
                && path.length() <= limit;
    }

    /**
     * 取 {@code LIKE '前缀%'} 的前缀。
     *
     * @param constraintName 约束名
     * @return 前缀
     */
    private static String likePrefix(String constraintName) {
        Matcher matcher =
                Pattern.compile("LIKE\\s*'([^']*)%'").matcher(latestBlock(constraintName));
        assertThat(matcher.find())
                .as("%s 不是「LIKE '前缀%%'」形态", constraintName)
                .isTrue();
        return matcher.group(1);
    }

    /**
     * 取 {@code BETWEEN a AND b} 的上下界。
     *
     * @param constraintName 约束名
     * @return {@code [下界, 上界]}
     */
    private static int[] betweenBounds(String constraintName) {
        Matcher matcher = BETWEEN.matcher(latestBlock(constraintName));
        assertThat(matcher.find())
                .as("%s 不是 BETWEEN a AND b 形态", constraintName)
                .isTrue();
        return new int[] {
            Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2))
        };
    }

    /**
     * 取 {@code <= N} 的整数。
     *
     * @param constraintName 约束名
     * @return 上界
     */
    private static int lessEqualInt(String constraintName) {
        Matcher matcher =
                Pattern.compile("<=\\s*(\\d+)").matcher(latestBlock(constraintName));
        assertThat(matcher.find())
                .as("%s 里没有 <= N 形态", constraintName)
                .isTrue();
        return Integer.parseInt(matcher.group(1));
    }

    /**
     * 取 {@code IN (...)} 列表。
     *
     * @param constraintName 约束名
     * @return 字符串值集合
     */
    private static Set<String> inList(String constraintName) {
        Matcher list = IN_LIST.matcher(latestBlock(constraintName));
        assertThat(list.find())
                .as("%s 不是 IN (...) 形态，解析器需要更新", constraintName)
                .isTrue();
        Matcher quoted = QUOTED.matcher(list.group(1));
        Set<String> values = new LinkedHashSet<>();
        while (quoted.find()) {
            values.add(quoted.group(1));
        }
        assertThat(values).as("%s 的 IN 列表解析为空", constraintName).isNotEmpty();
        return values;
    }

    /**
     * 取 {@code ~ '正则'} 并编译，同时断言自带锚点。
     *
     * @param constraintName 约束名
     * @return 库层正则
     */
    private static Pattern regexOf(String constraintName) {
        Matcher literal = REGEX_LITERAL.matcher(latestBlock(constraintName));
        assertThat(literal.find())
                .as("%s 不是「列 ~ '正则'」形态，解析器需要更新", constraintName)
                .isTrue();
        String regex = literal.group(1);
        assertThat(regex)
                .as("%s 的正则必须自带锚点，否则 ~ 会变成包含匹配", constraintName)
                .startsWith("^")
                .endsWith("$");
        return Pattern.compile(regex);
    }

    /**
     * 逐个探针断言「领域层判定 == 库层正则判定」。
     *
     * @param constraintName 约束名
     * @param db             库层正则（自带 {@code ^...$}，因此 {@code matches()} 与 {@code ~} 等价）
     * @param domain         领域层判定
     * @param probes         探针
     */
    private static void assertProbesAgree(
            String constraintName,
            Pattern db,
            Function<String, Boolean> domain,
            List<String> probes) {
        for (String probe : probes) {
            boolean dbAccepts = db.matcher(probe).matches();
            assertThat(domain.apply(probe))
                    .as(
                            "%s：\"%s\" 领域层与库层判定不一致（库层正则 %s）。"
                                    + "领域层放行而库层拒绝 = 用户看到 500；反之 = 合法输入被 400",
                            constraintName, probe, db.pattern())
                    .isEqualTo(dbAccepts);
        }
    }

    /**
     * 执行一次构造，返回是否被接受。
     *
     * @param construction 构造动作
     * @return 构造成功返回 {@code true}
     */
    private static boolean accepts(Runnable construction) {
        try {
            construction.run();
            return true;
        } catch (NexoraException e) {
            return false;
        }
    }

    /**
     * 生成一个集合的全部子集（含空集与自身）。
     *
     * @param items 元素
     * @return 子集列表
     */
    private static List<Set<String>> subsets(List<String> items) {
        List<Set<String>> result = new ArrayList<>();
        for (int mask = 0; mask < (1 << items.size()); mask++) {
            Set<String> subset = new LinkedHashSet<>();
            for (int i = 0; i < items.size(); i++) {
                if ((mask & (1 << i)) != 0) {
                    subset.add(items.get(i));
                }
            }
            result.add(subset);
        }
        return result;
    }

    /**
     * 截取某个约束<strong>最后一次</strong>定义的语句块。
     *
     * <p>⚠️ 必须用<strong>词边界</strong>匹配约束名，不能直接 {@code lastIndexOf("CONSTRAINT " + name)}：
     * 本模块有 {@code ck_log_alert_state} 与 {@code ck_log_alert_state_shape} 这种
     * <strong>前缀重叠</strong>的命名，取「最后一次出现」会拿到 {@code ..._shape}，
     * 而那条约束里没有 {@code IN (...)} —— 于是守卫对着错误的 SQL 断言，
     * 表现为「解析器需要更新」这种<strong>指向错误方向</strong>的失败。
     *
     * @param constraintName 约束名
     * @return 约束片段
     */
    private static String latestBlock(String constraintName) {
        Pattern marker =
                Pattern.compile("CONSTRAINT\\s+" + Pattern.quote(constraintName) + "\\b");
        String block = null;
        for (String migration : MIGRATIONS) {
            String sql = read(migration);
            Matcher matcher = marker.matcher(sql);
            int start = -1;
            while (matcher.find()) {
                start = matcher.start();
            }
            if (start < 0) {
                continue;
            }
            int next = sql.indexOf("CONSTRAINT ", start + 1);
            block = next < 0 ? sql.substring(start) : sql.substring(start, next);
        }
        assertThat(block)
                .as("所有迁移里都找不到约束 %s，检查 MIGRATIONS 清单是否漏了文件", constraintName)
                .isNotNull();
        return block;
    }

    /**
     * 读测试类路径上的迁移文件。
     *
     * @param resource 相对类路径的位置
     * @return 文件内容
     */
    private static String read(String resource) {
        try (InputStream in =
                LogEnumConsistencyTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertThat(in).as("测试类路径上找不到 %s", resource).isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * 枚举常量的 {@code name()} 集合。
     *
     * @param values 枚举常量
     * @return 名称集合
     */
    private static <E extends Enum<E>> Set<String> names(E[] values) {
        return Arrays.stream(values)
                .map(Enum::name)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }
}

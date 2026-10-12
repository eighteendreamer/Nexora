package com.nexora.log;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.AbstractIntegrationTest;
import com.nexora.log.domain.model.AlertSeverity;
import com.nexora.log.domain.model.ConditionKind;
import com.nexora.log.domain.model.ContainerName;
import com.nexora.log.domain.model.LogAlert;
import com.nexora.log.domain.model.LogPath;
import com.nexora.log.domain.model.LogRule;
import com.nexora.log.domain.model.LogRuleState;
import com.nexora.log.domain.model.LogSource;
import com.nexora.log.domain.model.SourceCursor;
import com.nexora.log.domain.model.SourceKind;
import com.nexora.log.domain.model.UnitName;
import com.nexora.log.domain.repository.LogAlertRepository;
import com.nexora.log.domain.repository.LogCursorRepository;
import com.nexora.log.domain.repository.LogRuleRepository;
import com.nexora.log.domain.repository.LogSourceRepository;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * M13 持久化层集成测试（{@code 09-test-plan.md} §4.1 / §4.2）。
 *
 * <h2>⚠️ 本类刻意不加类级 {@code @Transactional}</h2>
 * <p>它要在一个类里测多条 CHECK 违例：类级事务下一次违例会让整个事务 aborted、
 * 后续语句全失败（表现成「第一个用例过了、后面全 ERROR」—— {@code MEMORY.md} 2.10）。
 *
 * <h2>⚠️ 库层 CHECK 只能用<u>原生 SQL</u> 测</h2>
 * <p>仓储写不出非法对象（领域构造器挡在前面）——「CHECK 真的在拦」必须
 * <strong>绕开领域层</strong>才测得出。而那正是这些约束的意义：挡住绕过领域层的写。
 *
 * <h2>⚠️ 本类把 {@code 03} §六 的「27 项真插一条」（9 合法 / 18 被拒）变成永久用例</h2>
 * <p>临时 schema 的探针已跑过一次（当时全符合）——这里是<strong>真实库 + 真实迁移</strong>的
 * 版本，并补上「迁移真的应用到了」与「仓储往返（数组列 / 可空列 / 乐观锁）」。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@DisplayName("M13 持久化层（09 §4.1 库层形状 + §4.2 租户隔离 + 仓储往返）")
class LogPersistenceIntegrationTest extends AbstractIntegrationTest {

    private static final long TENANT = 9_940_001L;
    private static final long OTHER_TENANT = 9_940_002L;
    private static final long SERVER = 9_940_101L;
    private static final long OTHER_SERVER = 9_940_102L;
    private static final Instant AT = Instant.parse("2026-10-12T04:00:00Z");

    @Autowired
    private LogSourceRepository sourceRepository;

    @Autowired
    private LogCursorRepository cursorRepository;

    @Autowired
    private LogRuleRepository ruleRepository;

    @Autowired
    private LogAlertRepository alertRepository;

    @Autowired
    private JdbcTemplate jdbc;

    /**
     * 清理（先子后父的口径：本模块无外键，但保持同一习惯）。
     */
    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM observability.log_alert WHERE tenant_id IN (?, ?)",
                TENANT, OTHER_TENANT);
        jdbc.update("DELETE FROM observability.log_rule WHERE tenant_id IN (?, ?)",
                TENANT, OTHER_TENANT);
        jdbc.update("DELETE FROM observability.log_source_cursor WHERE tenant_id IN (?, ?)",
                TENANT, OTHER_TENANT);
        jdbc.update("DELETE FROM observability.log_source WHERE tenant_id IN (?, ?)",
                TENANT, OTHER_TENANT);
    }

    /** 造一个源。 */
    private static LogSource source(SourceKind kind, String name) {
        return switch (kind) {
            case SYSTEMD -> new LogSource(TENANT, SERVER, name, kind,
                    new UnitName("nginx.service"), null, null, 60, "tester", AT);
            case FILE -> new LogSource(TENANT, SERVER, name, kind,
                    null, new LogPath("/var/log/nginx/access.log"), null, 60, "tester", AT);
            case DOCKER -> new LogSource(TENANT, SERVER, name, kind,
                    null, null, new ContainerName("web"), 60, "tester", AT);
        };
    }

    /** 造一条规则。 */
    private static LogRule rule(long sourceId, String name) {
        return new LogRule(TENANT, name, sourceId, ConditionKind.KEYWORD, "OOM",
                300, 3, AlertSeverity.CRITICAL, 30, List.of("email", "webhook"), "tester", AT);
    }

    @Nested
    @DisplayName("§4.1 仓储往返（合法路径）")
    class RoundTrips {

        @Test
        @DisplayName("644：三类源各一 → 插入 + 读回形状一致")
        void 三类源往返() {
            LogSource systemd = sourceRepository.insert(source(SourceKind.SYSTEMD, "a-sys"));
            LogSource file = sourceRepository.insert(source(SourceKind.FILE, "b-file"));
            LogSource docker = sourceRepository.insert(source(SourceKind.DOCKER, "c-dock"));

            assertThat(systemd.id()).isNotNull();
            assertThat(sourceRepository.findById(TENANT, systemd.id()).orElseThrow().kind())
                    .isEqualTo(SourceKind.SYSTEMD);
            assertThat(sourceRepository.findById(TENANT, file.id()).orElseThrow()
                    .logPath().value()).isEqualTo("/var/log/nginx/access.log");
            assertThat(sourceRepository.findById(TENANT, docker.id()).orElseThrow()
                    .containerName().value()).isEqualTo("web");
        }

        @Test
        @DisplayName("651：游标往返 —— 初始（从未成功）→ 失败 → 成功清零")
        void 游标往返() {
            LogSource source = sourceRepository.insert(source(SourceKind.FILE, "cursor-a"));
            cursorRepository.upsert(new SourceCursor(source, AT));
            SourceCursor initial = cursorRepository.findBySourceId(source.id()).orElseThrow();
            assertThat(initial.cursor()).isEmpty();
            assertThat(initial.lastSuccessAt()).isNull();
            assertThat(initial.consecutiveFailures()).isZero();

            initial.markFailure("UNREACHABLE", AT.plusSeconds(60));
            cursorRepository.upsert(initial);
            SourceCursor failed = cursorRepository.findBySourceId(source.id()).orElseThrow();
            assertThat(failed.consecutiveFailures()).isEqualTo(1);
            assertThat(failed.lastFailureKind()).isEqualTo("UNREACHABLE");

            failed.markSuccess("150:7", AT.plusSeconds(120));
            cursorRepository.upsert(failed);
            SourceCursor ok = cursorRepository.findBySourceId(source.id()).orElseThrow();
            assertThat(ok.cursor()).isEqualTo("150:7");
            assertThat(ok.consecutiveFailures()).isZero();
            assertThat(ok.lastFailureKind()).isNull();
        }

        @Test
        @DisplayName("653：三种规则 + ⚠️ 数组列往返（channels varchar(16)[]）")
        void 规则与数组列往返() {
            LogSource source = sourceRepository.insert(source(SourceKind.FILE, "rule-src"));
            LogRule keyword = ruleRepository.insert(rule(source.id(), "k1"));
            LogRule volume = ruleRepository.insert(new LogRule(
                    TENANT, "v1", source.id(), ConditionKind.VOLUME, null,
                    300, 3, AlertSeverity.WARNING, 0, List.of("email"), "tester", AT));

            LogRule readBack = ruleRepository.findById(TENANT, keyword.id()).orElseThrow();
            assertThat(readBack.channels()).containsExactly("email", "webhook");
            assertThat(readBack.pattern()).isEqualTo("OOM");
            assertThat(ruleRepository.findById(TENANT, volume.id()).orElseThrow().pattern())
                    .isNull();
        }

        @Test
        @DisplayName("657：告警两态往返 + ⚠️ 重触发【真的清空】resolved_at（ignoreNulls=false 的落点）")
        void 告警两态与清空() {
            LogSource source = sourceRepository.insert(source(SourceKind.FILE, "alert-src"));
            LogRule rule = ruleRepository.insert(rule(source.id(), "alert-rule"));

            LogAlert firing = alertRepository.insert(new LogAlert(TENANT, rule.id(), 7, AT));
            assertThat(firing.state()).isEqualTo(LogRuleState.FIRING);

            firing.resolve(0, AT.plusSeconds(3600));
            long v1 = firing.version();
            firing = alertRepository.updateWithVersion(firing).orElseThrow();
            assertThat(firing.state()).isEqualTo(LogRuleState.RESOLVED);
            assertThat(firing.resolvedAt()).isNotNull();

            // ⚠️ 重触发：覆写 firedAt + **清空 resolved_at** —— 用 ignoreNulls=true 会在库层
            //    被 ck_log_alert_state_shape 拒掉（这正是本用例要钉的语义）。
            firing.enterFiring(3, AT.plusSeconds(7200));
            firing = alertRepository.updateWithVersion(firing).orElseThrow();
            assertThat(firing.state()).isEqualTo(LogRuleState.FIRING);
            assertThat(firing.resolvedAt()).isNull();
            assertThat(firing.version()).isEqualTo(v1 + 2);
        }

        @Test
        @DisplayName("650：不同服务器同名源 → 合法（uk 含 server_id —— 同名是正常的）")
        void 不同服务器同名() {
            LogSource a = sourceRepository.insert(source(SourceKind.FILE, "same-name"));
            LogSource b = new LogSource(TENANT, OTHER_SERVER, "same-name", SourceKind.FILE,
                    null, new LogPath("/var/log/x.log"), null, 60, "tester", AT);
            assertThat(sourceRepository.insert(b).id()).isNotNull();
            assertThat(a.id()).isNotEqualTo(b.id());
        }

        @Test
        @DisplayName("⚠️ 649 的另一面：同一服务器重名 → 409（且是【可读】的模块码）")
        void 同服务器重名409() {
            sourceRepository.insert(source(SourceKind.FILE, "dup-name"));
            assertThatThrownBy(() -> sourceRepository.insert(source(SourceKind.DOCKER, "dup-name")))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("同名");
        }

        @Test
        @DisplayName("乐观锁：updateWithVersion 旧版本 → 空；新版本 → 成功")
        void 乐观锁() {
            LogSource source = sourceRepository.insert(source(SourceKind.FILE, "opt-lock"));
            source.update(null, null, null, null, 120, false, "tester", AT.plusSeconds(60));
            assertThat(sourceRepository.updateWithVersion(source)).isPresent();

            // 用过期版本再更新一次 → 空（0 行）
            source.update(null, null, null, null, 300, null, "tester", AT.plusSeconds(120));
            assertThat(sourceRepository.updateWithVersion(source)).isEmpty();
        }
    }

    @Nested
    @DisplayName("§4.1 库层 CHECK（原生 SQL 逐条 —— 18 项被拒的代表）")
    class Rejections {

        /** 插一条 log_source 的 SQL 模板。 */
        private void insertSource(String name, String kind, String unit, String path,
                String container, int interval, long tenant, long server) {
            jdbc.update("""
                    INSERT INTO observability.log_source
                        (tenant_id, server_id, name, kind, unit_name, log_path, container_name,
                         interval_seconds, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, now(), now())
                    """, tenant, server, name, kind, unit, path, container, interval);
        }

        @Test
        @DisplayName("645：三列形状 —— 两个都填 / 都不填 → ck_log_source_shape 拒")
        void 形状双向() {
            // 两个都填（SYSTEMD 却带 path）
            assertThatThrownBy(() -> insertSource("s1", "SYSTEMD", "nginx.service",
                    "/var/log/x.log", null, 60, TENANT, SERVER)).hasMessageContaining("check");
            // 都不填（FILE 却没有 path）
            assertThatThrownBy(() -> insertSource("s2", "FILE", null, null, null, 60,
                    TENANT, SERVER)).hasMessageContaining("check");
        }

        @Test
        @DisplayName("646：间隔越界（29 / 3601）→ 拒")
        void 间隔越界() {
            assertThatThrownBy(() -> insertSource("i1", "FILE", null, "/var/log/a.log", null,
                    29, TENANT, SERVER)).hasMessageContaining("check");
            assertThatThrownBy(() -> insertSource("i2", "FILE", null, "/var/log/a.log", null,
                    3601, TENANT, SERVER)).hasMessageContaining("check");
        }

        @Test
        @DisplayName("647：字符集注入（含 $ / 首字符 -）→ 拒")
        void 字符集() {
            assertThatThrownBy(() -> insertSource("c1", "SYSTEMD", "a$b", null, null,
                    60, TENANT, SERVER)).hasMessageContaining("check");
            assertThatThrownBy(() -> insertSource("c2", "DOCKER", null, null, "-x",
                    60, TENANT, SERVER)).hasMessageContaining("check");
        }

        @Test
        @DisplayName("648：⚠️ 库层第二道防注入 —— 相对路径 / 换行路径 / 分号路径中的控制字符 → 拒")
        void 路径形状() {
            assertThatThrownBy(() -> insertSource("p1", "FILE", null, "relative/x.log", null,
                    60, TENANT, SERVER)).hasMessageContaining("check");
            assertThatThrownBy(() -> insertSource("p2", "FILE", null, "/var/log/a\nb", null,
                    60, TENANT, SERVER)).hasMessageContaining("check");
            // ⚠️ 对照：分号等【可见】字符库层【允许】（应用层也是 —— 安全靠转义，02 §3.3）
            insertSource("p3", "FILE", null, "/var/log/a;b.log", null, 60, TENANT, SERVER);
        }

        @Test
        @DisplayName("652：游标失败形状【双向】→ 拒")
        void 游标失败形状() {
            LogSource source = sourceRepository.insert(source(SourceKind.FILE, "cursor-shape"));
            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO observability.log_source_cursor
                        (source_id, tenant_id, server_id, kind, cursor, consecutive_failures,
                         last_failure_kind, updated_at)
                    VALUES (?, ?, ?, 'FILE', '', 0, 'UNREACHABLE', now())
                    """, source.id(), TENANT, SERVER)).hasMessageContaining("check");
            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO observability.log_source_cursor
                        (source_id, tenant_id, server_id, kind, cursor, consecutive_failures,
                         last_failure_kind, updated_at)
                    VALUES (?, ?, ?, 'FILE', '', 2, NULL, now())
                    """, source.id(), TENANT, SERVER)).hasMessageContaining("check");
        }

        @Test
        @DisplayName("654：规则形状【双向】→ 拒")
        void 规则形状() {
            LogSource source = sourceRepository.insert(source(SourceKind.FILE, "rule-shape"));
            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO observability.log_rule
                        (tenant_id, name, source_id, condition_kind, pattern, window_seconds,
                         threshold, severity, silence_minutes, channels, created_at, updated_at)
                    VALUES (?, 'r1', ?, 'VOLUME', 'x', 300, 1, 'WARNING', 0, ARRAY['email'],
                            now(), now())
                    """, TENANT, source.id())).hasMessageContaining("check");
            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO observability.log_rule
                        (tenant_id, name, source_id, condition_kind, pattern, window_seconds,
                         threshold, severity, silence_minutes, channels, created_at, updated_at)
                    VALUES (?, 'r2', ?, 'KEYWORD', NULL, 300, 1, 'WARNING', 0, ARRAY['email'],
                            now(), now())
                    """, TENANT, source.id())).hasMessageContaining("check");
        }

        @Test
        @DisplayName("655：空渠道 / window / threshold 越界 → 拒")
        void 规则参数() {
            LogSource source = sourceRepository.insert(source(SourceKind.FILE, "rule-param"));
            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO observability.log_rule
                        (tenant_id, name, source_id, condition_kind, pattern, window_seconds,
                         threshold, severity, silence_minutes, channels, created_at, updated_at)
                    VALUES (?, 'e1', ?, 'KEYWORD', 'x', 300, 1, 'WARNING', 0, ARRAY[]::varchar[],
                            now(), now())
                    """, TENANT, source.id())).hasMessageContaining("check");
            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO observability.log_rule
                        (tenant_id, name, source_id, condition_kind, pattern, window_seconds,
                         threshold, severity, silence_minutes, channels, created_at, updated_at)
                    VALUES (?, 'e2', ?, 'KEYWORD', 'x', 59, 1, 'WARNING', 0, ARRAY['email'],
                            now(), now())
                    """, TENANT, source.id())).hasMessageContaining("check");
        }

        @Test
        @DisplayName("660：⚠️ 渠道重复 —— 库层【拦不住】，如实断言「插进去了」（应用层是唯一防线）")
        void 渠道重复库层拦不住() {
            LogSource source = sourceRepository.insert(source(SourceKind.FILE, "dup-channel"));
            jdbc.update("""
                    INSERT INTO observability.log_rule
                        (tenant_id, name, source_id, condition_kind, pattern, window_seconds,
                         threshold, severity, silence_minutes, channels, created_at, updated_at)
                    VALUES (?, 'dup-ch', ?, 'KEYWORD', 'x', 300, 1, 'WARNING', 0,
                            ARRAY['email', 'email'], now(), now())
                    """, TENANT, source.id());
            // ⚠️ 插进去了 —— 与 03 §4.3 的实测一致（PG 不允许 CHECK 里写子查询）。
            Integer count = jdbc.queryForObject(
                    "SELECT count(*) FROM observability.log_rule WHERE tenant_id = ? AND name = 'dup-ch'",
                    Integer.class, TENANT);
            assertThat(count).isEqualTo(1);
        }

        @Test
        @DisplayName("658/659：告警状态形状【双向】+ 时间倒序 + 一规则一条 → 拒")
        void 告警形状() {
            LogSource source = sourceRepository.insert(source(SourceKind.FILE, "alert-shape"));
            LogRule rule = ruleRepository.insert(rule(source.id(), "alert-shape-rule"));
            // FIRING 却带 resolved_at
            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO observability.log_alert
                        (tenant_id, rule_id, state, fired_at, resolved_at, hit_count, created_at,
                         updated_at)
                    VALUES (?, ?, 'FIRING', now(), now(), 0, now(), now())
                    """, TENANT, rule.id())).hasMessageContaining("check");
            // RESOLVED 却无 resolved_at
            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO observability.log_alert
                        (tenant_id, rule_id, state, fired_at, resolved_at, hit_count, created_at,
                         updated_at)
                    VALUES (?, ?, 'RESOLVED', now(), NULL, 0, now(), now())
                    """, TENANT, rule.id())).hasMessageContaining("check");
            // 时间倒序
            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO observability.log_alert
                        (tenant_id, rule_id, state, fired_at, resolved_at, hit_count, created_at,
                         updated_at)
                    VALUES (?, ?, 'RESOLVED', now(), now() - interval '1 hour', 0, now(), now())
                    """, TENANT, rule.id())).hasMessageContaining("check");
            // 一规则两条
            jdbc.update("""
                    INSERT INTO observability.log_alert
                        (tenant_id, rule_id, state, fired_at, hit_count, created_at, updated_at)
                    VALUES (?, ?, 'FIRING', now(), 1, now(), now())
                    """, TENANT, rule.id());
            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO observability.log_alert
                        (tenant_id, rule_id, state, fired_at, hit_count, created_at, updated_at)
                    VALUES (?, ?, 'FIRING', now(), 1, now(), now())
                    """, TENANT, rule.id())).hasMessageContaining("unique");
        }
    }

    @Nested
    @DisplayName("§4.2 租户隔离（仓储层）")
    class Isolation {

        @Test
        @DisplayName("664：租户 A 读不到 / 改不到租户 B 的源")
        void 源隔离() {
            LogSource mine = sourceRepository.insert(source(SourceKind.FILE, "iso"));
            assertThat(sourceRepository.findById(OTHER_TENANT, mine.id())).isEmpty();
            // 用【别的租户】的口径更新：仓储的 WHERE 含 tenant_id → 0 行
            LogSource forged = LogSource.restore(
                    mine.id(), OTHER_TENANT, SERVER, "iso", SourceKind.FILE,
                    null, new LogPath("/var/log/nginx/access.log"), null,
                    300, false, mine.version(), "x", AT, "x", AT.plusSeconds(60));
            assertThat(sourceRepository.updateWithVersion(forged)).isEmpty();
        }
    }

    @Nested
    @DisplayName("§4.1 (661–663) 迁移与端点 9 的静态约定")
    class Migration {

        @Test
        @DisplayName("661：V1300 真的应用到了（查 flyway_schema_history —— 不是「Flyway 报成功」）")
        void 迁移真的跑过() {
            Boolean success = jdbc.queryForObject(
                    "SELECT success FROM flyway_schema_history WHERE version = '1300'",
                    Boolean.class);
            assertThat(success).isTrue();
        }

        @Test
        @DisplayName("663：V1300 是唯一的 V13xx（防回填空号）")
        void 唯一版本号() {
            Integer count = jdbc.queryForObject(
                    "SELECT count(*) FROM flyway_schema_history WHERE version LIKE '13%'",
                    Integer.class);
            assertThat(count).isEqualTo(1);
        }

        @Test
        @DisplayName("返回类型补记：findByIds 批量（空集合安全 —— IN () 是语法错误）")
        void 批量查() {
            LogSource a = sourceRepository.insert(source(SourceKind.FILE, "batch-a"));
            LogSource b = sourceRepository.insert(source(SourceKind.DOCKER, "batch-b"));
            Map<Long, LogSource> found =
                    sourceRepository.findByIds(TENANT, List.of(a.id(), b.id(), 999_999L));
            assertThat(found).hasSize(2);
            assertThat(sourceRepository.findByIds(TENANT, List.of())).isEmpty();
        }
    }
}

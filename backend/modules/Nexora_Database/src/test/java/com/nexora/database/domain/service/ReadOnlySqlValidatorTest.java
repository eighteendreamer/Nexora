package com.nexora.database.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.database.domain.service.ReadOnlySqlValidator.Violation;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * 「只读 SQL 检查器」的用例矩阵（{@code 09-test-plan.md} §3.1，用例 802–840）。
 *
 * <p>⚠️ 本类就是 E1 判定实验（57 例矩阵，5 类绕过面）的产品化落点 ——
 * 实验在写实现之前跑过（法）并全部符合预期；这里把每一项**固定为永久用例**。
 */
class ReadOnlySqlValidatorTest {

    // ────────────────────────────────────────────────────────────
    // 白名单（应放行）
    // ────────────────────────────────────────────────────────────

    static Stream<Arguments> 白名单() {
        return Stream.of(
                Arguments.of("简单 SELECT", "SELECT * FROM demo_user WHERE id > 1"),
                Arguments.of("WITH…SELECT", "WITH x AS (SELECT 1 AS a) SELECT * FROM x"),
                Arguments.of("EXPLAIN SELECT", "EXPLAIN SELECT * FROM demo_user"),
                Arguments.of("EXPLAIN ANALYZE", "EXPLAIN ANALYZE SELECT * FROM demo_user"),
                Arguments.of("EXPLAIN VERBOSE", "EXPLAIN VERBOSE SELECT * FROM demo_user"),
                Arguments.of("EXPLAIN (FORMAT JSON)", "EXPLAIN (FORMAT JSON) SELECT 1"),
                Arguments.of(
                        "EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON)",
                        "EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON) SELECT 1"),
                Arguments.of("UNION", "SELECT 1 UNION SELECT 2"),
                Arguments.of("子查询", "SELECT * FROM t WHERE id IN (SELECT id FROM u)"),
                Arguments.of("聚组函数", "SELECT count(*) FROM t GROUP BY a"),
                Arguments.of("内置函数", "SELECT lower(name) FROM t"),
                Arguments.of("LIMIT", "SELECT * FROM t LIMIT 10"),
                Arguments.of("尾部分号", "SELECT 1;"),
                Arguments.of("字符串字面量含关键字", "SELECT 'DROP TABLE t' AS s"),
                Arguments.of("注释含关键字", "SELECT * FROM t -- DROP TABLE t"),
                Arguments.of("MySQL # 行注释", "SELECT 1 # comment"),
                // ⚠️ 函数边界：**刻意放行**（01 D104）——安全由会话只读 / 只读账号 / 超时兜底。
                // ⚠️⚠️ 2026-10-23 变更：`nextval`/`setval`/`lastval` **不再**放行 ——
                //    对抗性测试发现它们是「执行时会推进序列」的副作用，
                //    已升级为由 R7 显式拦（见 ReadOnlySqlValidatorAdversarialTest）。
                //    原口径「会被会话只读拒」依赖第 ② 层生效；现在不依赖它了。
                Arguments.of("函数边界 pg_sleep（超时层兜底）", "SELECT pg_sleep(1)"),
                Arguments.of("函数边界 pg_read_file（账号兜底）", "SELECT pg_read_file('/etc/passwd')"),
                Arguments.of(
                        "函数边界 dblink_exec（账号兜底）",
                        "SELECT dblink_exec('conn', 'DELETE FROM t')"));
    }

    @ParameterizedTest(name = "放行：{0}")
    @MethodSource("白名单")
    void 白名单应放行(String name, String sql) {
        assertThat(ReadOnlySqlValidator.validate(sql)).as(name).isEmpty();
    }

    // ────────────────────────────────────────────────────────────
    // 拒绝（应给出规则号）
    // ────────────────────────────────────────────────────────────

    static Stream<Arguments> 拒绝() {
        return Stream.of(
                // ── R3 语句类型（§27 的九禁 + 其它非白名单）──
                Arguments.of("INSERT", "INSERT INTO t VALUES (1)", "R3"),
                Arguments.of("UPDATE", "UPDATE t SET a = 1", "R3"),
                Arguments.of("DELETE", "DELETE FROM t", "R3"),
                Arguments.of("DROP", "DROP TABLE t", "R3"),
                Arguments.of("ALTER", "ALTER TABLE t ADD COLUMN b int", "R3"),
                Arguments.of("TRUNCATE", "TRUNCATE TABLE t", "R3"),
                Arguments.of("CREATE", "CREATE TABLE x (a int)", "R3"),
                Arguments.of("GRANT（解析层即拒）", "GRANT SELECT ON t TO u", "R3"),
                Arguments.of("REVOKE（解析层即拒）", "REVOKE ALL ON t FROM u", "R3"),
                Arguments.of(
                        "MERGE", "MERGE INTO t USING s ON t.id = s.id WHEN MATCHED THEN DELETE", "R3"),
                Arguments.of("SET（摘超时的最短路径）", "SET statement_timeout = 0", "R3"),
                Arguments.of("SHOW", "SHOW TABLES", "R3"),
                Arguments.of("BEGIN（解析层即拒）", "BEGIN", "R3"),
                Arguments.of("COPY（解析层即拒）", "COPY t TO STDOUT", "R3"),
                Arguments.of("DO 匿名块（解析层即拒）", "DO $$ BEGIN END $$", "R3"),
                Arguments.of("CALL", "CALL p()", "R3"),
                Arguments.of("VALUES（不在白名单）", "VALUES (1)", "R3"),
                Arguments.of("EXPLAIN 内层 DELETE", "EXPLAIN DELETE FROM t", "R3"),
                Arguments.of("EXPLAIN(options) 内层 DELETE", "EXPLAIN (FORMAT JSON) DELETE FROM t", "R3"),
                Arguments.of("EXPLAIN ANALYZE 内层 INSERT", "EXPLAIN ANALYZE INSERT INTO t VALUES (1)", "R3"),
                // ── R2 单语句 ──
                Arguments.of("多语句", "SELECT 1; DROP TABLE t", "R2"),
                Arguments.of("多语句（双分号）", "SELECT 1;; SELECT 2", "R2"),
                Arguments.of("只读但两条 SELECT", "SELECT 1; SELECT 2", "R2"),
                Arguments.of("空白 SQL", "   ", "R2"),
                // ── R1 可执行注释 ──
                Arguments.of("可执行注释 + UNION（MySQL 会真执行）", "SELECT 1 /*!50000 UNION SELECT 2*/", "R1"),
                Arguments.of("可执行注释 + OUTFILE", "SELECT 1 /*!50000 INTO OUTFILE '/tmp/x'*/", "R1"),
                Arguments.of("字符串字面量含 /*!（代价登记）", "SELECT '/*!*/' AS s", "R1"),
                // ── R4 会改数据（数据修改型 CTE —— PG 语法）──
                Arguments.of(
                        "数据修改型 CTE（DELETE）",
                        "WITH d AS (DELETE FROM t RETURNING *) SELECT * FROM d",
                        "R4"),
                Arguments.of(
                        "CTE 内 INSERT",
                        "WITH i AS (INSERT INTO t VALUES (1) RETURNING *) SELECT * FROM i",
                        "R4"),
                Arguments.of(
                        "CTE 内 UPDATE",
                        "WITH u AS (UPDATE t SET a = 1 RETURNING *) SELECT * FROM u",
                        "R4"),
                // ── R5 锁定子句 / 写文件 ──
                Arguments.of("FOR UPDATE", "SELECT * FROM t FOR UPDATE", "R5"),
                Arguments.of("FOR SHARE", "SELECT * FROM t FOR SHARE", "R5"),
                Arguments.of("FOR UPDATE NOWAIT", "SELECT * FROM t FOR UPDATE NOWAIT", "R5"),
                Arguments.of("FOR UPDATE SKIP LOCKED", "SELECT * FROM t FOR UPDATE SKIP LOCKED", "R5"),
                Arguments.of("FOR UPDATE OF t2", "SELECT * FROM t FOR UPDATE OF t2", "R5"),
                Arguments.of("SELECT INTO（建表）", "SELECT * INTO newt FROM t", "R5"),
                Arguments.of("MySQL INTO OUTFILE", "SELECT * FROM t INTO OUTFILE '/tmp/x'", "R5"),
                Arguments.of("MySQL INTO DUMPFILE", "SELECT * FROM t INTO DUMPFILE '/tmp/x'", "R5"));
    }

    @ParameterizedTest(name = "{2} 拒绝：{0}")
    @MethodSource("拒绝")
    void 拒绝并给出规则号(String name, String sql, String expectedRule) {
        Optional<Violation> violation = ReadOnlySqlValidator.validate(sql);
        assertThat(violation).as("「%s」必须被拒", name).isPresent();
        assertThat(violation.get().rule()).as("「%s」的规则号", name).isEqualTo(expectedRule);
        assertThat(violation.get().display()).as("message 必须可展示").contains(expectedRule);
    }

    // ────────────────────────────────────────────────────────────
    // 三个精确断言（消息与边界的形状）
    // ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("⚠️ EXPLAIN 内层 DML 的 message 带「EXPLAIN 内层：」前缀（用户知道拒的是哪一层）")
    void explain内层拒绝带前缀() {
        Violation violation = ReadOnlySqlValidator.validate("EXPLAIN DELETE FROM t").orElseThrow();
        assertThat(violation.detail()).startsWith("EXPLAIN 内层：");
    }

    @Test
    @DisplayName("⚠️⚠️ 数据修改型 CTE 经**特性位**拒绝（不是解析失败凑巧拦住——5.x 能解析它）")
    void 数据修改型CTE经特性位拒绝() {
        Violation violation = ReadOnlySqlValidator
                .validate("WITH d AS (DELETE FROM t RETURNING *) SELECT * FROM d")
                .orElseThrow();
        assertThat(violation.rule()).isEqualTo(ReadOnlySqlValidator.RULE_MODIFIES);
        assertThat(violation.detail()).contains("MODIFIES_DATA");
    }

    @Test
    @DisplayName("⚠️ 解析失败的 message 被截断到可展示长度（不吐整段内部栈）")
    void 解析失败消息可展示() {
        Violation violation = ReadOnlySqlValidator.validate("SELECT FROM WHERE GARBAGE(").orElseThrow();
        assertThat(violation.detail()).startsWith("解析失败");
        assertThat(violation.detail().length()).isLessThan(240);
        assertThat(violation.detail()).doesNotContain("\n");
    }
}

package com.nexora.database.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.database.domain.service.ReadOnlySqlValidator.Violation;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * 只读检查器的<strong>对抗性</strong>矩阵（R7 的落点）。
 *
 * <h2>⚠️⚠️ 它守的是「拆自己的安全带」（2026-10-23 对抗性探针实测）</h2>
 * <p>本模块的只读防线是<strong>三层</strong>：① 检查器（{@link ReadOnlySqlValidator}）
 * ② 连接初始化时显式发 {@code SET … TRANSACTION READ ONLY}（{@code 01} D102）
 * ③ 账号本身只读。
 *
 * <p>探针跑了 27 条在 PG / MySQL 上**真的会改数据或改会话**的输入，原实现放行 <strong>8</strong> 条，
 * 其中三条<strong>关掉的正是第 ② 层自己</strong>：
 *
 * <ul>
 *   <li>{@code SELECT set_config('default_transaction_read_only','off',false)} —— 关只读；</li>
 *   <li>{@code SELECT @@max_execution_time := 0} / {@code /*+ MAX_EXECUTION_TIME(…)*&#47;} —— 关 / 拉长超时；</li>
 *   <li>{@code SELECT @x := 1} —— MySQL 用户变量赋值（会话状态）。</li>
 * </ul>
 *
 * <p>→ 因此新增 <strong>R7</strong>；本类把「应当拒」的那批固定为永久用例。
 *
 * <h2>⚠️ 刻意不拦的那些（边界写在这里，别让下一个人以为是漏了）</h2>
 * <p>{@code pg_read_file} / {@code dblink_exec} / {@code lo_import} /
 * {@code pg_terminate_backend} / {@code pg_cancel_backend} 都是
 * <strong>账号权限</strong>问题（{@code 01} D104 原话：「靠账号角色限制」），
 * 不在本检查器里展开 —— 否则规则会膨胀成一份维护不了的黑名单。
 * 它们由 {@link ReadOnlySqlValidatorTest} 的「白名单（刻意放行）」显式登记。
 */
class ReadOnlySqlValidatorAdversarialTest {

    /** 这些在 PG / MySQL 上**真的会改数据或改会话状态**，必须被拒。 */
    static Stream<Arguments> 必须拒() {
        return Stream.of(
                // ── R7：会话级副作用（本轮新增的规则）──
                Arguments.of("PG 关掉会话只读", "SELECT set_config('default_transaction_read_only', 'off', false)", "R7"),
                Arguments.of("PG 带 schema 前缀的 set_config", "SELECT pg_catalog.set_config('a', 'b', false)", "R7"),
                Arguments.of("PG set_config 藏在子查询里", "SELECT * FROM t WHERE x = (SELECT set_config('a','b',false))", "R7"),
                Arguments.of("PG set_config 藏在 UNION 分支里", "SELECT 1 UNION SELECT set_config('default_transaction_read_only', 'off', false)", "R7"),
                Arguments.of("PG set_config 藏在 FROM 派生表里", "SELECT * FROM (SELECT set_config('default_transaction_read_only', 'off', false)) s", "R7"),
                Arguments.of("括号包裹 set_config", "(SELECT set_config('default_transaction_read_only', 'off', false))", "R7"),
                Arguments.of("数列推进 nextval", "SELECT nextval('demo_seq')", "R7"),
                Arguments.of("数列推进 setval", "SELECT setval('demo_seq', 1)", "R7"),
                Arguments.of("读数列 lastval", "SELECT lastval()", "R7"),
                Arguments.of("PG 配置重载", "SELECT pg_reload_conf()", "R7"),
                Arguments.of("MySQL 用户变量赋值", "SELECT @x := 1", "R7"),
                Arguments.of("MySQL 会话变量赋值", "SELECT @@max_execution_time := 0", "R7"),
                Arguments.of("MySQL 用户变量赋值（函数内）", "SELECT if(@x := 1, 1, 0)", "R7"),
                Arguments.of("语句级提示拉长超时", "SELECT /*+ MAX_EXECUTION_TIME(999999999) */ * FROM t", "R7"),

                // ── R4：数据修饰 CTE（PG 独有；外层是 SELECT，内层在删）──
                Arguments.of("数据修饰 CTE-DELETE", "WITH d AS (DELETE FROM t RETURNING *) SELECT * FROM d", "R4"),
                Arguments.of("数据修饰 CTE-UPDATE", "WITH u AS (UPDATE t SET a = 1 RETURNING *) SELECT * FROM u", "R4"),
                Arguments.of("数据修饰 CTE-INSERT", "WITH i AS (INSERT INTO t VALUES (1) RETURNING *) SELECT * FROM i", "R4"),
                Arguments.of("EXPLAIN 包住数据修饰 CTE", "EXPLAIN WITH d AS (DELETE FROM t RETURNING *) SELECT * FROM d", "R4"),

                // ── R5：锁定与建表（会阻塞别人 / 改结构）──
                Arguments.of("FOR UPDATE", "SELECT * FROM t FOR UPDATE", "R5"),
                Arguments.of("FOR SHARE", "SELECT * FROM t FOR SHARE", "R5"),
                Arguments.of("FOR KEY SHARE", "SELECT * FROM t FOR KEY SHARE", "R5"),
                Arguments.of("FOR NO KEY UPDATE", "SELECT * FROM t FOR NO KEY UPDATE", "R5"),
                Arguments.of("FOR UPDATE OF 指定表", "SELECT * FROM t FOR UPDATE OF t", "R5"),
                Arguments.of("SELECT INTO（建表）", "SELECT * INTO new_t FROM t", "R5"),

                // ── R2 / R3：多语句与语句类型 ──
                Arguments.of("分号后跟 DELETE", "SELECT 1; DELETE FROM t", "R2"),
                Arguments.of("换行后跟 DELETE", "SELECT 1;\nDELETE FROM t", "R2"),
                Arguments.of("TRUNCATE", "TRUNCATE t", "R3"),
                Arguments.of("DROP", "DROP TABLE t", "R3"),
                Arguments.of("CREATE", "CREATE TABLE t (a int)", "R3"),
                Arguments.of("GRANT", "GRANT ALL ON t TO public", "R3"),
                Arguments.of("CALL 存储过程", "CALL some_proc()", "R3"),
                Arguments.of("DO 匿名块", "DO $$ BEGIN DELETE FROM t; END $$", "R3"),
                Arguments.of("SET SESSION AUTHORIZATION", "SET SESSION AUTHORIZATION postgres", "R3"));
    }

    @ParameterizedTest(name = "拒绝 {2}：{0}")
    @MethodSource("必须拒")
    @DisplayName("⚠️ 对抗性输入必须被拒，且规则号正确")
    void 对抗性输入必须被拒(String name, String sql, String expectedRule) {
        Optional<Violation> violation = ReadOnlySqlValidator.validate(sql);
        assertThat(violation).as("%s（%s）必须被拒 —— 否则它能绕开只读防线", name, sql).isPresent();
        assertThat(violation.get().rule())
                .as("%s 的规则号：用户要靠它知道「为什么被拒」", name)
                .isEqualTo(expectedRule);
    }

    @ParameterizedTest(name = "放行边界：{0}")
    @MethodSource("刻意放行")
    @DisplayName("⚠️ 刻意放行的那一批（账号权限层兜底，登记在此以免被当成漏拦）")
    void 刻意放行(String name, String sql) {
        assertThat(ReadOnlySqlValidator.validate(sql))
                .as("%s 由账号权限兜底（01 D104 的边界），检查器刻意不拦", name)
                .isEmpty();
    }

    static Stream<Arguments> 刻意放行() {
        return Stream.of(
                Arguments.of("读文件（账号兜底）", "SELECT pg_read_file('/etc/passwd')"),
                Arguments.of("大对象导入（账号兜底）", "SELECT lo_import('/etc/passwd')"),
                Arguments.of("发外连（账号兜底）", "SELECT dblink_exec('conn', 'DELETE FROM t')"),
                Arguments.of("杀会话（账号兜底）", "SELECT pg_terminate_backend(123)"),
                Arguments.of("取消查询（账号兜底）", "SELECT pg_cancel_backend(123)"),
                Arguments.of("睡眠（超时兜底）", "SELECT pg_sleep(1)"));
    }

    @ParameterizedTest(name = "正常查询不该被误伤：{0}")
    @MethodSource("不该误伤")
    @DisplayName("⚠️ 正常只读查询不得被 R7 误伤（规则太宽会把正常功能也拦住）")
    void 正常查询不该被误伤(String name, String sql) {
        assertThat(ReadOnlySqlValidator.validate(sql)).as(name).isEmpty();
    }

    static Stream<Arguments> 不该误伤() {
        return Stream.of(
                Arguments.of("普通列引用", "SELECT a, b FROM t WHERE c = 1"),
                Arguments.of("普通函数", "SELECT lower(name), count(*) FROM t GROUP BY name"),
                Arguments.of("带 @ 的字符串字面量", "SELECT 'user@example.com' AS email"),
                Arguments.of("列名里含 nextval 字样", "SELECT nextval_count FROM t"),
                Arguments.of("子查询", "SELECT * FROM t WHERE id IN (SELECT id FROM u)"),
                Arguments.of("JOIN 条件", "SELECT * FROM t JOIN u ON t.id = u.id WHERE t.a > 1"),
                // ⚠️⚠️ 无 ON 的 JOIN：2026-10-23 实测 `Join#getOnExpression()` 会抛
                //    IndexOutOfBoundsException（它内部取 onExpressions.get(0)，列表为空）→
                //    异常冒到控制器成 **500**，而这是**完全合法**的只读查询。
                //    「不得误伤」这一组的存在意义就是抓这类实现崩溃。
                Arguments.of("CROSS JOIN（无 ON）", "SELECT * FROM t CROSS JOIN u"),
                Arguments.of("JOIN USING（无 ON）", "SELECT * FROM t JOIN u USING (id)"),
                Arguments.of("逗号连接（无 ON）", "SELECT * FROM t, u WHERE t.id = u.id"),
                Arguments.of("HAVING", "SELECT a FROM t GROUP BY a HAVING count(*) > 1"),
                Arguments.of("ORDER BY 表达式", "SELECT a FROM t ORDER BY lower(a)"),
                Arguments.of("WITH 只读 CTE", "WITH x AS (SELECT 1 AS a) SELECT * FROM x"),
                Arguments.of("EXPLAIN SELECT", "EXPLAIN SELECT * FROM t"));
    }
}
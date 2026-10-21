package com.nexora.ai.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * M22 只读 SQL 裁判（{@code 09} 用例 2205–2209）。
 *
 * <h2>⚠️ 2209 是本模块最重要的一条断言</h2>
 * <p>{@code WITH x AS (INSERT ...) SELECT * FROM x} 的**首关键字是 {@code WITH}** ——
 * 只看首词的实现会**放行一条写操作**。这条用例存在的意义就是钉住这一点。
 */
@DisplayName("M22 只读 SQL 裁判：白名单首词 + 写关键字扫描")
class ReadOnlySqlGuardTest {

    @Test
    @DisplayName("2205 放行只读语句")
    void 放行只读() {
        assertThat(ReadOnlySqlGuard.check("select 1").passed()).isTrue();
        assertThat(ReadOnlySqlGuard.check("SELECT * FROM orders WHERE id = 1").passed()).isTrue();
        assertThat(ReadOnlySqlGuard.check("  select 1  ").passed()).isTrue();
        assertThat(ReadOnlySqlGuard.check("WITH t AS (SELECT 1) SELECT * FROM t").passed()).isTrue();
        assertThat(ReadOnlySqlGuard.check("EXPLAIN SELECT 1").passed()).isTrue();
        // 末尾单个分号是习惯写法
        assertThat(ReadOnlySqlGuard.check("select 1;").passed()).isTrue();
    }

    @Test
    @DisplayName("2206 拒绝写操作")
    void 拒绝写() {
        for (String sql : new String[] {
                "drop table t", "update t set a = 1", "insert into t values (1)",
                "delete from t", "truncate t", "alter table t add column c int",
                "create table x (id int)", "grant select on t to u"}) {
            assertThat(ReadOnlySqlGuard.check(sql).passed()).as(sql).isFalse();
        }
    }

    @Test
    @DisplayName("⚠️ 2207 拒绝多语句")
    void 拒绝多语句() {
        var result = ReadOnlySqlGuard.check("select 1; drop table t");
        assertThat(result.passed()).isFalse();
        assertThat(result.message()).contains("多条语句");
    }

    @Test
    @DisplayName("⚠️ 2208 拒绝「注释前置的写」")
    void 拒绝注释前置的写() {
        assertThat(ReadOnlySqlGuard.check("/* hi */ drop table t").passed()).isFalse();
        assertThat(ReadOnlySqlGuard.check("-- 注释\n drop table t").passed()).isFalse();
        // 对照：注释 + 合法语句要通过
        assertThat(ReadOnlySqlGuard.check("/* hi */ select 1").passed()).isTrue();
        assertThat(ReadOnlySqlGuard.check("-- 注释\nselect 1").passed()).isTrue();
    }

    @Test
    @DisplayName("⚠️⚠️ 2209 拒绝 CTE 里的写（首词是 WITH，只看首词会放行）")
    void 拒绝CTE里的写() {
        var result = ReadOnlySqlGuard.check(
                "WITH x AS (INSERT INTO t VALUES (1) RETURNING *) SELECT * FROM x");
        assertThat(result.passed())
                .as("⚠️ 这是「只看首关键字」实现的漏洞 —— 必须被关键字扫描挡住")
                .isFalse();
        assertThat(result.message()).contains("写操作关键字");

        assertThat(ReadOnlySqlGuard.check(
                "WITH d AS (DELETE FROM t RETURNING *) SELECT * FROM d").passed()).isFalse();
        assertThat(ReadOnlySqlGuard.check(
                "WITH u AS (UPDATE t SET a = 1 RETURNING *) SELECT * FROM u").passed()).isFalse();
    }

    @Test
    @DisplayName("字符串字面量里的关键字不算（避免假阳性）")
    void 字符串字面量里的关键字不算() {
        assertThat(ReadOnlySqlGuard.check("select * from t where note = 'please delete me'")
                .passed()).isTrue();
        assertThat(ReadOnlySqlGuard.check("select 'drop table t'").passed()).isTrue();
    }

    @Test
    @DisplayName("⚠️ 已知假阳性：列名叫 update / 用了 FOR UPDATE 会被拒（保守方向）")
    void 已知假阳性() {
        assertThat(ReadOnlySqlGuard.check("select update_time from t").passed())
                .as("update_time 是单词 update + _time → 不该被误伤")
                .isTrue();
        assertThat(ReadOnlySqlGuard.check("select * from t for update").passed())
                .as("FOR UPDATE 是加锁读 —— 保守拒掉（已登记为已知假阳性）")
                .isFalse();
    }

    @Test
    void 空SQL被拒() {
        assertThat(ReadOnlySqlGuard.check(null).passed()).isFalse();
        assertThat(ReadOnlySqlGuard.check("   ").passed()).isFalse();
        assertThat(ReadOnlySqlGuard.check("-- 只有注释").passed()).isFalse();
    }

    @Test
    void requirePassed在不通过时抛400() {
        assertThatThrownBy(() -> ReadOnlySqlGuard.check("drop table t").requirePassed())
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("只允许");
    }
}

package com.nexora.tenant.domain.model;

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
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 枚举 / 值对象与库层 {@code CHECK} 约束的一致性（M01 的枚举守卫）。
 *
 * <h2>★★ 本模块的招牌陷阱：两种「键」形状<u>相反</u></h2>
 * <p>{@code setting_key} 是<strong>点分命名空间</strong>
 * （{@code ^[a-z][a-z0-9]*(\.[a-z][a-z0-9]*)+$}）—— <strong>必须含点、不许连字符</strong>；
 * <p>{@code feature_key} 是<strong>短横线名</strong>
 * （{@code ^[a-z][a-z0-9-]*$}）—— <strong>可以含连字符、不许点</strong>。
 *
 * <p>两者都在 {@code core.tenant_*} 里、都以 {@code _key} 结尾、都叫「键」，
 * 但<strong>形状恰好互补</strong>。把其中一个的正则抄给另一个，测试必须红 ——
 * 这就是本测试把两条<strong>放在同一个用例里对比</strong>的原因。
 *
 * <h2>★ 第二值钱：{@code expired_at} 与 {@code status} <u>正交</u></h2>
 * <p>库层对 {@code expired_at} <strong>没有任何 CHECK</strong>（只要求是合法时间戳），
 * 注释也写明「与 status 正交，不自动改变状态」。因此<strong>不能编一条「过期必须是 DISABLED」
 * 的假守卫</strong> —— 过期是<strong>派生判定</strong>（{@code isExpired()}），不是状态。
 * <p>本测试反过来断言：迁移里<strong>没有</strong>任何把两者绑在一起的约束。
 */
class TenantEnumConsistencyTest {

    private static final String MIGRATION = "db/migration/tenant/V100__tenant_core_tables.sql";

    private static final Pattern IN_LIST = Pattern.compile("IN\\s*\\(([^)]*)\\)");
    private static final Pattern QUOTED = Pattern.compile("'([^']*)'");
    private static final Pattern REGEX_LITERAL = Pattern.compile("~\\*?\\s*'([^']*)'");
    private static final Pattern CHECK_OPEN = Pattern.compile("CHECK\\s*\\(");

    /**
     * ⚠️ 必须是**动态**时间：{@code Tenant#isExpired()} 用的是 {@code Instant.now()} 而不是本类的常量，
     * 写死一个固定时刻后，{@code renew(NOW.plusSeconds(3600))} 会随着真实时间流逝变成「仍在过去」
     * ⇒ 用例在某天之后突然红，且红的原因与守卫本身无关（假红）。
     */
    private static final Instant NOW = Instant.now();

    // ──────────────────────────────────────────────── 租户

    @Test
    @DisplayName("★ 租户编码：正则逐字一致 + trim 归一 + 探针等价")
    void 租户编码与库层一致() {
        String literal = regexLiteral("ck_tenant_code_format");
        assertThat(literal).isEqualTo("^[a-z][a-z0-9-]{2,31}$");
        Pattern library = Pattern.compile(literal);

        List<String> samples =
                List.of(
                        "abc",
                        "acme-corp",
                        "a1b",
                        "ab",
                        "a".repeat(32),
                        "a".repeat(33),
                        "Abc",
                        "1abc",
                        "-abc",
                        "acme_corp",
                        "acme corp");
        for (String sample : samples) {
            assertThat(acceptsCode(sample))
                    .as("领域层与库层对 %s 的判定必须一致", sample)
                    .isEqualTo(library.matcher(sample).matches());
        }

        assertThat(TenantCode.of("  acme-corp  ").value())
                .as("归一：落库的是 trim 后的值")
                .isEqualTo("acme-corp");
        assertThat(acceptsCode("  acme  "))
                .as("原始值带空格，库层正则不放行 ⇒ 领域层必须先 trim 再校验")
                .isTrue();
    }

    @Test
    @DisplayName("★ 租户名：非空白（btrim）+ trim 归一 + 64 上限")
    void 租户名与库层一致() {
        assertThat(latestBlock("ck_tenant_name_not_blank"))
                .as("库层只要求「trim 后非空」；规范形态由领域层 trim 保证")
                .contains("btrim(name) <> ''");

        assertThat(TenantName.of("  Acme 公司  ").value()).isEqualTo("Acme 公司");
        assertThatCode(() -> TenantName.of("a".repeat(64))).doesNotThrowAnyException();
        assertThatThrownBy(() -> TenantName.of("a".repeat(65)))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> TenantName.of("   "))
                .as("纯空白 trim 后为空 ⇒ 库层 btrim <> '' 会拒")
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★ 租户状态三态 + 状态机方向（activate 只从 DISABLED，archive 终态）")
    void 租户状态与库层一致() {
        Set<String> library = inList("ck_tenant_status");
        assertThat(names(TenantStatus.values())).isEqualTo(library);
        assertThat(library).containsExactlyInAnyOrder("ACTIVE", "DISABLED", "ARCHIVED");

        Tenant tenant = Tenant.create(TenantCode.of("acme"), TenantName.of("Acme"), null, "alice");
        // 三个状态转换都要发领域事件，事件里带 tenantId ⇒ 必须先 assignId（create 时 id 为 null）
        tenant.assignId(1L);
        assertThat(tenant.getStatus()).isEqualTo(TenantStatus.ACTIVE);
        assertThat(tenant.isAccessible()).isTrue();

        tenant.disable("维护", "alice");
        assertThat(tenant.getStatus()).isEqualTo(TenantStatus.DISABLED);
        assertThat(tenant.isAccessible()).isFalse();
        assertThatThrownBy(() -> tenant.disable("再来一次", "alice"))
                .as("已禁用不能再禁用（状态机方向）")
                .isInstanceOf(NexoraException.class);

        tenant.activate("维护结束", "alice");
        assertThat(tenant.getStatus()).isEqualTo(TenantStatus.ACTIVE);
        assertThatThrownBy(() -> tenant.activate("再激活", "alice"))
                .as("已激活不能再激活 —— activate 只从 DISABLED 来")
                .isInstanceOf(NexoraException.class);

        tenant.archive("下线", "alice");
        assertThat(tenant.getStatus()).isEqualTo(TenantStatus.ARCHIVED);
        assertThatThrownBy(() -> tenant.activate("想回来", "alice"))
                .as("ARCHIVED 是终态")
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★★ expired_at 与 status 正交：库层没有把它们绑在一起的约束（不编假守卫）")
    void 到期时间与状态正交() {
        String sql = read(MIGRATION);
        // ⚠️ 这里必须**只在 CHECK 体里找**，不能对整个迁移做 doesNotContainPattern：
        //    迁移里有一句 `COMMENT ON COLUMN core.tenant.expired_at IS '…与 status 正交…'`，
        //    其中的 "expired_at IS" 会命中 `expired_at\s+IS` ⇒ 假红（本轮实测踩到）。
        //    和「剥 -- 行注释」是同一族陷阱，只是这次伪装成 SQL 的 COMMENT ON 语句。
        assertThat(sql).as("前提：迁移里确实有 CHECK").contains("CHECK");
        assertThat(checkBodies())
                .as("库层没有任何 CHECK 引用 expired_at —— 过期是派生判定，不是状态")
                .noneMatch(body -> body.contains("expired_at"));

        Tenant tenant =
                Tenant.create(
                        TenantCode.of("acme"), TenantName.of("Acme"),
                        NOW.minusSeconds(3600), "alice");
        assertThat(tenant.getStatus())
                .as("过期**不**自动改状态（注释原文：与 status 正交，不自动改变状态）")
                .isEqualTo(TenantStatus.ACTIVE);
        assertThat(tenant.isExpired()).isTrue();
        assertThat(tenant.isAccessible())
                .as("「可用」= ACTIVE **且** 未过期 —— 两个正交维度在判定处合成")
                .isFalse();

        tenant.renew(NOW.plusSeconds(3600), "alice");
        assertThat(tenant.isExpired()).isFalse();
        assertThat(tenant.isAccessible()).isTrue();
    }

    // ──────────────────────────────────────────────── 成员

    @Test
    @DisplayName("★ 成员类型三态 / 成员状态两态（移除是软删）")
    void 成员枚举与库层一致() {
        assertThat(names(MemberType.values())).isEqualTo(inList("ck_tenant_member_type"));
        assertThat(inList("ck_tenant_member_type"))
                .containsExactlyInAnyOrder("OWNER", "ADMIN", "MEMBER");
        assertThat(names(MemberStatus.values())).isEqualTo(inList("ck_tenant_member_status"));
        assertThat(inList("ck_tenant_member_status"))
                .as("REMOVED 而不是 DELETED —— 移除是软删，保留归属历史")
                .containsExactlyInAnyOrder("ACTIVE", "REMOVED");

        TenantMember member = TenantMember.create(1L, "u-1", MemberType.ADMIN, "alice");
        assertThat(member.getStatus()).isEqualTo(MemberStatus.ACTIVE);
        member.remove("离职", "alice");
        assertThat(member.getStatus()).isEqualTo(MemberStatus.REMOVED);
    }

    // ──────────────────────────────────────────────── 配置 / 功能开关

    @Test
    @DisplayName("★★ 两种「键」形状恰好互补：setting_key 要点、不许连字符；feature_key 要连字符、不许点")
    void 两种键的形状互补() {
        String settingLiteral = regexLiteral("ck_tenant_setting_key_format");
        String featureLiteral = regexLiteral("ck_tenant_feature_key_format");
        assertThat(settingLiteral).isEqualTo("^[a-z][a-z0-9]*(\\.[a-z][a-z0-9]*)+$");
        assertThat(featureLiteral).isEqualTo("^[a-z][a-z0-9-]*$");

        Pattern setting = Pattern.compile(settingLiteral);
        Pattern feature = Pattern.compile(featureLiteral);

        assertThat(setting.matcher("tenant.profile.timezone").matches()).isTrue();
        assertThat(setting.matcher("tenant-profile").matches())
                .as("配置键**不许**连字符（那是 feature_key 的形状）")
                .isFalse();
        assertThat(feature.matcher("tenant-profile").matches()).isTrue();
        assertThat(feature.matcher("tenant.profile").matches())
                .as("功能开关键**不许**点 —— 它是一段短横线名，不是命名空间")
                .isFalse();

        assertThat(acceptsSettingKey("tenant.profile.timezone")).isTrue();
        assertThat(acceptsSettingKey("tenant")).isFalse();
        assertThat(acceptsSettingKey("Tenant.Profile")).isFalse();
        assertThat(acceptsFeatureKey("tenant-profile")).isTrue();
        assertThat(acceptsFeatureKey("tenant.profile")).isFalse();
        assertThat(acceptsFeatureKey("Tenant")).isFalse();

        assertThat(SettingKey.of("  tenant.profile  ").value())
                .as("归一：trim 后落库")
                .isEqualTo("tenant.profile");
    }

    @Test
    @DisplayName("★ 配置值类型四态；值的内容校验是【领域层单侧】")
    void 配置值类型与库层一致() {
        assertThat(names(SettingValueType.values())).isEqualTo(inList("ck_tenant_setting_value_type"));
        assertThat(inList("ck_tenant_setting_value_type"))
                .containsExactlyInAnyOrder("STRING", "NUMBER", "BOOLEAN", "JSON");

        assertThat(read(MIGRATION))
                .as("库层只管 value_type 的取值；「值能不能按该类型解析」是应用层的事")
                .doesNotContainPattern("setting_value\\s+~");

        assertThat(SettingValue.ofNumber("42").asNumber()).isEqualByComparingTo("42");
        assertThat(SettingValue.ofBoolean("true").asBoolean()).isTrue();
        assertThatThrownBy(() -> SettingValue.ofNumber("abc"))
                .as("NUMBER 类型 + 非数字 ⇒ 400（库层看不见这一层）")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> SettingValue.ofBoolean("yes"))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new SettingValue("x", null))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★ 功能开关：enabled 默认 false；config 是 text（刻意不用 jsonb）")
    void 功能开关与库层一致() {
        String sql = read(MIGRATION);
        assertThat(sql)
                .as("⚠️ config 刻意用 text 而非 jsonb：JDBC 写 String 到 jsonb 列会因类型不匹配失败")
                .containsPattern("config\\s+text")
                .doesNotContainPattern("config\\s+jsonb");
        assertThat(sql).contains("enabled     boolean      NOT NULL DEFAULT false");

        TenantFeature feature = TenantFeature.create(1L, FeatureKey.of("new-ui"), false, null, "alice");
        assertThat(feature.isEnabled()).isFalse();
        assertThat(feature.getConfig()).isNull();

        feature.change(true, "{\"ratio\":10}", "alice");
        assertThat(feature.isEnabled()).isTrue();
        assertThat(feature.getConfig()).isEqualTo("{\"ratio\":10}");
    }

    // ──────────────────────────────────────────────── 结构

    @Test
    @DisplayName("★ 结构：三张子表都 ON DELETE CASCADE、两个部分索引都带 WHERE status = 'ACTIVE'")
    void 结构与迁移纪律() {
        String sql = read(MIGRATION);

        assertThat(countOf(sql, "REFERENCES core.tenant (id) ON DELETE CASCADE"))
                .as("三张子表（member / setting / feature）都必须级联删除 —— 漏一个会留下孤儿行")
                .isEqualTo(3);

        // ⚠️ 必须用 `[^;]*` 而不是 `[\\s\\S]*?`：惰性通配会**跨过分号**去借下一条索引的
        //    `WHERE status = 'ACTIVE';`，于是只改坏第一条索引时断言仍然通过 ⇒ 假绿（本轮实测）。
        //    限制在单条语句内（不许出现 `;`）之后，两条索引才各自独立被钉住。
        assertThat(sql)
                .containsPattern(
                        "CREATE INDEX idx_tenant_member_user[^;]*?WHERE status = 'ACTIVE';")
                .containsPattern(
                        "CREATE INDEX idx_tenant_member_tenant_type[^;]*?"
                                + "WHERE status = 'ACTIVE';");

        assertThat(sql)
                .as("租户编码**全局**唯一（不带 tenant_id —— 本表自身即租户）")
                .contains("CONSTRAINT uk_tenant_code UNIQUE (code)");
        assertThat(sql)
                .as("成员与配置的唯一键都带 tenant_id")
                .contains("UNIQUE (tenant_id, user_id)")
                .contains("UNIQUE (tenant_id, setting_key)")
                .contains("UNIQUE (tenant_id, feature_key)");

        assertThat(sql)
                .as("user_id 来自 IAM，**不建跨模块外键**（§4.2 禁止跨模块 Entity 引用）")
                .doesNotContainPattern("user_id\\s+varchar\\(64\\)\\s+NOT NULL\\s+REFERENCES");

        assertThat(sql).doesNotContain("${");
    }

    // ──────────────────────────────────────────────── 夹具与解析

    private static boolean acceptsCode(String value) {
        return accepts(() -> TenantCode.of(value));
    }

    private static boolean acceptsSettingKey(String value) {
        return accepts(() -> SettingKey.of(value));
    }

    private static boolean acceptsFeatureKey(String value) {
        return accepts(() -> FeatureKey.of(value));
    }

    private static boolean accepts(Runnable action) {
        try {
            action.run();
            return true;
        } catch (NexoraException expected) {
            return false;
        }
    }

    private static int countOf(String text, String needle) {
        int count = 0;
        int index = text.indexOf(needle);
        while (index >= 0) {
            count++;
            index = text.indexOf(needle, index + needle.length());
        }
        return count;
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

    private static String regexLiteral(String constraintName) {
        Matcher literal = REGEX_LITERAL.matcher(latestBlock(constraintName));
        assertThat(literal.find()).as("%s 不是「列 ~ '正则'」形态", constraintName).isTrue();
        return literal.group(1);
    }

    /**
     * 取出迁移里所有 {@code CHECK (...)} 的括号内表达式（含外层括号）。
     *
     * <p>按括号配对截取，而不是正则 {@code CHECK\s*\(([^)]*)\)} —— 后者遇到
     * {@code CHECK (a IN ('x','y') AND b <> '')} 会在第一个 {@code )} 处截断。
     *
     * @return 每个 CHECK 的表达式文本
     */
    private static List<String> checkBodies() {
        String sql = read(MIGRATION);
        Matcher matcher = CHECK_OPEN.matcher(sql);
        List<String> bodies = new ArrayList<>();
        while (matcher.find()) {
            int open = matcher.end() - 1;
            int depth = 0;
            int index = open;
            for (; index < sql.length(); index++) {
                char current = sql.charAt(index);
                if (current == '(') {
                    depth++;
                } else if (current == ')') {
                    depth--;
                    if (depth == 0) {
                        break;
                    }
                }
            }
            bodies.add(sql.substring(open, Math.min(index + 1, sql.length())));
        }
        assertThat(bodies).as("一条 CHECK 都没解析出来").isNotEmpty();
        return bodies;
    }

    private static Set<String> names(Enum<?>[] values) {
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
                TenantEnumConsistencyTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertThat(in).as("测试类路径上找不到 %s", resource).isNotNull();
            return stripComments(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    /**
     * 剥掉 {@code --} 行注释（M15 的教训）。
     *
     * <p>⚠️ 本模块尤其需要：{@code expired_at} 的注释里写着「与 status 正交」，
     * 不剥注释会让 {@code doesNotContainPattern("expired_at ...")} 的结论不可靠。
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

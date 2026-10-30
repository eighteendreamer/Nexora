package com.nexora.system.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.core.common.exception.NexoraException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 枚举 / 值对象与库层 {@code CHECK} 约束的一致性（M04 的枚举守卫）。
 *
 * <h2>⚠️ 本模块最大的陷阱：同一个约束被定义过两次</h2>
 * <p>{@code ck_sys_config_key_format} 在 {@code V401} 里是
 * {@code ^[a-z][a-z0-9.]{2,127}$}，{@code V404} 又 {@code DROP} 后重建为
 * {@code ^[a-z][a-z0-9.-]{2,127}$}（允许连字符）。
 * <strong>照着 V401 写比对会得到一条错误的结论</strong>：要么冤枉生产代码，
 * 要么在值对象真漂移时仍然全绿。
 * <p>因此本测试<strong>不按文件名取约束，而按版本顺序扫全部迁移、取最后一次定义</strong>
 * （{@link #latestBlock}），并专门留一条用例把这件事钉住。
 *
 * <h2>★ 三条「同一条规则两处表达」的守卫</h2>
 * <ol>
 *   <li>{@link MenuType#requiresPermission()} ↔ {@code ck_sys_menu_permission_required}：
 *       目录不绑权限点、菜单与按钮必须绑。漂移后「能看见入口但点进去 403」。</li>
 *   <li>{@link FieldType#externalName()} ↔ {@code ck_sys_custom_field_type}：
 *       枚举是大写（{@code MULTI_SELECT}）、库里是小写（{@code multi_select}），
 *       靠 {@code name().toLowerCase()} 桥接。<strong>改枚举常量名会同时改库值</strong>，
 *       若 CHECK 没跟，写自定义字段就 500。</li>
 *   <li>{@link SystemConfig#VAULT_PREFIX} ↔ {@code ck_sys_config_sensitive_not_plaintext}：
 *       敏感值只允许 {@code vault://} 引用。前缀在代码与 SQL 各写一遍。</li>
 * </ol>
 */
class SystemEnumConsistencyTest {

    /**
     * 本模块全部迁移，<strong>按版本升序</strong>——顺序即语义：
     * 后出现的定义覆盖先出现的（{@code V404} 重建了 {@code ck_sys_config_key_format}）。
     */
    private static final List<String> MIGRATIONS =
            List.of(
                    "db/migration/system/V400__system_menu_and_module.sql",
                    "db/migration/system/V401__system_config_and_flag.sql",
                    "db/migration/system/V402__system_dictionary_and_i18n.sql",
                    "db/migration/system/V403__system_custom_fields.sql",
                    "db/migration/system/V404__widen_config_key_charset.sql");

    /** 匹配 {@code IN ( ... )}（含 {@code NOT IN}），跨行也匹配。 */
    private static final Pattern IN_LIST = Pattern.compile("IN\\s*\\(([^)]*)\\)");

    /** 匹配 {@code 'XXX'}。 */
    private static final Pattern QUOTED = Pattern.compile("'([^']*)'");

    /** 匹配 {@code ~ '正则'}，用于取 CHECK 里的正则字面量。 */
    private static final Pattern REGEX_LITERAL = Pattern.compile("~\\s*'([^']*)'");

    /** 匹配 {@code = 'XXX'}，用于取「被豁免的那一类」。 */
    private static final Pattern EQUALS_LITERAL = Pattern.compile("=\\s*'([^']*)'");

    /** 匹配 {@code LIKE '前缀%'}。 */
    private static final Pattern LIKE_PREFIX = Pattern.compile("LIKE\\s*'([^']*)%'");

    @Test
    @DisplayName("MenuType 的取值集合 == ck_sys_menu_type 的 IN 列表")
    void 菜单类型与库层一致() {
        assertThat(names(MenuType.values()))
                .isEqualTo(inList("ck_sys_menu_type"));
    }

    @Test
    @DisplayName("★ requiresPermission() 的补集 == ck_sys_menu_permission_required 豁免的那一类")
    void 菜单必须绑权限点与库层一致() {
        // 库层写法是「豁免目录」：type = 'DIRECTORY' OR permission_code IS NOT NULL
        Set<String> dbExempt = equalsLiterals("ck_sys_menu_permission_required");
        Set<String> domainExempt =
                Arrays.stream(MenuType.values())
                        .filter(type -> !type.requiresPermission())
                        .map(Enum::name)
                        .collect(Collectors.toCollection(LinkedHashSet::new));

        assertThat(domainExempt)
                .as("库层豁免的菜单类型必须恰好等于领域层「不要求权限点」的那一类")
                .isEqualTo(dbExempt);
        assertThat(dbExempt).containsExactly("DIRECTORY");
    }

    @Test
    @DisplayName("ConfigValueType 的取值集合 == ck_sys_config_value_type 的 IN 列表")
    void 配置值类型与库层一致() {
        assertThat(names(ConfigValueType.values()))
                .isEqualTo(inList("ck_sys_config_value_type"));
    }

    @Test
    @DisplayName("★ FieldType.externalName() 的集合 == ck_sys_custom_field_type 的 IN 列表（大小写桥接）")
    void 自定义字段类型与库层一致() {
        Set<String> domainValues =
                Arrays.stream(FieldType.values())
                        .map(FieldType::externalName)
                        .collect(Collectors.toCollection(LinkedHashSet::new));

        assertThat(domainValues)
                .as(
                        "库层存的是 externalName()（小写），不是 name()。"
                                + "重命名枚举常量会同时改库值，CHECK 必须同步")
                .isEqualTo(inList("ck_sys_custom_field_type"));
        // 顺带钉住桥接本身：如果哪天 externalName() 改成驼峰或大写，上面那条会红，
        // 但这条能直接指出是「桥接规则变了」而不是「枚举加了一个值」。
        assertThat(domainValues)
                .allSatisfy(value -> assertThat(value).isEqualTo(value.toLowerCase(Locale.ROOT)))
                .contains("multi_select");
    }

    @Test
    @DisplayName("★ 敏感配置的 vault:// 前缀在代码与 SQL 各写一遍，必须一致")
    void 敏感配置前缀与库层一致() {
        String sqlPrefix = likePrefix("ck_sys_config_sensitive_not_plaintext");
        assertThat(sqlPrefix)
                .as("SQL 里 LIKE 'vault://%%' 的前缀必须等于 SystemConfig.VAULT_PREFIX")
                .isEqualTo(SystemConfig.VAULT_PREFIX);
    }

    @Test
    @DisplayName("⚠️ ConfigKey 正则必须取 V404 的那次定义，而不是 V401 的旧版")
    void 配置键正则取最后一次定义() {
        String regex = regexOf("ck_sys_config_key_format").pattern();

        // V404 的意义就是允许连字符。若这里取到了 V401 的旧正则（不含 -），
        // 本测试会失败——提醒解析器或迁移顺序出了问题。
        assertThat(regex)
                .as("必须取 V404 重建后的定义（含连字符）")
                .isEqualTo("^[a-z][a-z0-9.-]{2,127}$");
        assertThat(regex).contains("-");
    }

    @Test
    @DisplayName("ConfigKey 正则与 ck_sys_config_key_format 逐串一致")
    void 配置键正则与库层一致() {
        assertProbesAgree(
                "ck_sys_config_key_format",
                regexOf("ck_sys_config_key_format"),
                value -> accepts(() -> ConfigKey.of(value)),
                List.of(
                        // 下界：1 + 2 = 3
                        "abc",
                        "ab",
                        // 上界：1 + 127 = 128
                        "a" + "0".repeat(127),
                        "a" + "0".repeat(128),
                        // 连字符是 V404 才允许的 —— 这条探针专门盯「读到旧正则」
                        "storage.upload.max-size",
                        // 必须小写字母开头
                        "1abc",
                        "Abc",
                        // 不允许的字符
                        "a_b",
                        "a/b"));
    }

    @Test
    @DisplayName("FlagCode 正则与 ck_sys_feature_flag_code_format 逐串一致")
    void 开关编码正则与库层一致() {
        assertProbesAgree(
                "ck_sys_feature_flag_code_format",
                regexOf("ck_sys_feature_flag_code_format"),
                value -> accepts(() -> FlagCode.of(value)),
                List.of(
                        // 下界：1 + 2 = 3
                        "abc",
                        "ab",
                        // 上界：1 + 63 = 64
                        "a" + "0".repeat(63),
                        "a" + "0".repeat(64),
                        // 允许点、下划线、连字符
                        "a.b_c-d",
                        // 必须小写字母开头
                        "1abc",
                        "Abc",
                        "a/b"));
    }

    @Test
    @DisplayName("DictionaryCode 正则与 ck_sys_dictionary_code_format 逐串一致")
    void 字典编码正则与库层一致() {
        assertProbesAgree(
                "ck_sys_dictionary_code_format",
                regexOf("ck_sys_dictionary_code_format"),
                value -> accepts(() -> DictionaryCode.of(value)),
                List.of(
                        // 下界：1 + 1 = 2
                        "AB",
                        "A",
                        // 上界：1 + 63 = 64
                        "A" + "0".repeat(63),
                        "A" + "0".repeat(64),
                        // 必须大写字母开头，且只允许大写/数字/下划线
                        "1A",
                        "ab",
                        "A-B",
                        "A.B"));
    }

    @Test
    @DisplayName("CustomFieldCode 正则与 ck_sys_custom_field_code_format 逐串一致")
    void 自定义字段编码正则与库层一致() {
        assertProbesAgree(
                "ck_sys_custom_field_code_format",
                regexOf("ck_sys_custom_field_code_format"),
                value -> accepts(() -> CustomFieldCode.of(value)),
                List.of(
                        // 下界：1 + 1 = 2
                        "ab",
                        "a",
                        // 上界：1 + 63 = 64
                        "a" + "0".repeat(63),
                        "a" + "0".repeat(64),
                        // 必须小写字母开头；只允许下划线，不允许点与连字符
                        "1ab",
                        "Ab",
                        "a-b",
                        "a.b",
                        "a_b"));
    }

    @Test
    @DisplayName("MenuCode 正则与 ck_sys_menu_code_format 逐串一致")
    void 菜单编码正则与库层一致() {
        assertProbesAgree(
                "ck_sys_menu_code_format",
                regexOf("ck_sys_menu_code_format"),
                value -> accepts(() -> MenuCode.of(value)),
                List.of(
                        // 冒号分层，深度不限
                        "a",
                        "a:b",
                        "a:b:c:d",
                        // 空段
                        "a:",
                        ":a",
                        "a::b",
                        // 必须小写字母开头
                        "A",
                        "1a",
                        // 允许连字符，不允许下划线与点
                        "a-b:c-d",
                        "a_b",
                        "a.b"));
    }

    /**
     * 逐个探针断言「领域层判定 == 库层正则判定」。
     *
     * @param constraintName 约束名，仅用于失败信息
     * @param db             从迁移文件里取到的库层正则
     * @param domain         领域层的接受判定
     * @param probes         探针字符串，覆盖上下界与非法字符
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
     * 取某个约束里的 {@code IN (...)} 列表。
     *
     * @param constraintName 约束名
     * @return 列表里的字符串值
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
     * 取某个约束里的正则字面量。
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
        // PostgreSQL 的 ~ 是不锚定的「包含匹配」，这里的正则都自带 ^...$，
        // 所以与 Java 的 matches() 等价。若哪天有人去掉锚点，这条断言会先报出来。
        assertThat(regex)
                .as("%s 的正则必须自带锚点，否则 ~ 会变成包含匹配", constraintName)
                .startsWith("^")
                .endsWith("$");
        return Pattern.compile(regex);
    }

    /**
     * 取某个约束里 {@code LIKE '前缀%'} 的前缀。
     *
     * @param constraintName 约束名
     * @return 前缀
     */
    private static String likePrefix(String constraintName) {
        Matcher matcher = LIKE_PREFIX.matcher(latestBlock(constraintName));
        assertThat(matcher.find())
                .as("%s 里没有 LIKE '前缀%%' 形态", constraintName)
                .isTrue();
        return matcher.group(1);
    }

    /**
     * 取某个约束里 {@code = 'XXX'} 的全部字面量。
     *
     * @param constraintName 约束名
     * @return 字面量集合
     */
    private static Set<String> equalsLiterals(String constraintName) {
        Matcher matcher = EQUALS_LITERAL.matcher(latestBlock(constraintName));
        Set<String> values = new LinkedHashSet<>();
        while (matcher.find()) {
            values.add(matcher.group(1));
        }
        assertThat(values).as("%s 里没有 = 'XXX' 形态", constraintName).isNotEmpty();
        return values;
    }

    /**
     * 取某个约束<strong>最后一次</strong>定义的语句块。
     *
     * <p>按 {@link #MIGRATIONS} 的顺序扫，保留最后一次命中——因为后出现的
     * {@code ADD CONSTRAINT} 覆盖先出现的同名定义（{@code V404} 就是这样改
     * {@code ck_sys_config_key_format} 的）。
     *
     * <p>块内取的是<strong>最后一次</strong>出现位置：同一个文件里
     * {@code DROP CONSTRAINT X} 出现在 {@code ADD CONSTRAINT X} 之前，
     * 取前者会得到一个没有正则的空块。
     *
     * @param constraintName 约束名
     * @return 约束片段
     */
    private static String latestBlock(String constraintName) {
        String marker = "CONSTRAINT " + constraintName;
        String block = null;
        for (String migration : MIGRATIONS) {
            String sql = read(migration);
            int start = sql.lastIndexOf(marker);
            if (start < 0) {
                continue;
            }
            // 截到下一个 CONSTRAINT 为止 —— 否则会把后面约束里的 IN / 正则也吃进来
            int next = sql.indexOf("CONSTRAINT ", start + marker.length());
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
                SystemEnumConsistencyTest.class.getClassLoader().getResourceAsStream(resource)) {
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

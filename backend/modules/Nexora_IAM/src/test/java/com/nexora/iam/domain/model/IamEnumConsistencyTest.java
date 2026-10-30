package com.nexora.iam.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.core.common.exception.NexoraException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 枚举 / 值对象与库层 {@code CHECK} 约束的一致性（M03 的枚举守卫）。
 *
 * <h2>⚠️ 为什么读迁移文件而不是抄一份常量</h2>
 * <p>把 {@code ('ACTIVE','DISABLED','LOCKED')} 抄进测试，测的只是「枚举 == 我抄的那份副本」——
 * 迁移改了、副本没改，照样全绿。<strong>那是在测记性，不是在测一致性。</strong>
 *
 * <h2>★ 最有价值的一条：数据范围「必须给参数」的跨文件守卫</h2>
 * <p>{@code ck_iam_user_role_scope_value} 规定「{@code data_scope_type} 属于
 * {ORGANIZATION, DEPARTMENT, DEPARTMENT_AND_SUB} 时 {@code data_scope_value} 必须非空」。
 * 领域层用 {@link DataScopeType#requiresValue()} 表达同一条规则，再由
 * {@link DataScope#validateValue} 消费。两边一旦漂移：
 * <ul>
 *   <li>库层多一个类型而枚举没跟 → 该类型可以<b>不带范围参数</b>入库，
 *       读取时 {@link DataScope#parseIds} 才抛异常（历史脏数据）；</li>
 *   <li>枚举多一个类型而库层没跟 → 领域层要求参数，库层不校验，
 *       某条写路径漏填就进库了。</li>
 * </ul>
 * 这两种漂移都<strong>不会让任何编译或单测失败</strong>，只能靠这条比对。
 *
 * <h2>★ 第二类：正则约束与值对象正则</h2>
 * <p>{@code ck_iam_user_username_format} / {@code ck_iam_role_code_format} /
 * {@code ck_iam_permission_code_format} 三条正则，在 {@link Username} /
 * {@link RoleCode} / {@link PermissionCode} 里各写了一遍。
 * <strong>漂移的后果是「领域层放行、库层 500」</strong>——用户拿到 500 而不是 400，
 * 排查时只会看到一句 {@code violates check constraint}。
 * <p>这里用<strong>探针等价</strong>而不是比对正则字面量：值对象把 {@code Pattern} 声明成
 * private，且比字面量更该测的是「同一个字符串两边判定是否相同」。探针覆盖每条正则的
 * 上下界与每类非法字符，任何一侧漂移都会让某个探针分歧。
 *
 * <h2>⚠️ 陷阱：{@code ck_iam_menu_type} 是已删表的约束，不要拿它比 {@code MenuType}</h2>
 * <p>{@code V300} 里确实有 {@code ck_iam_menu_type}（{@code ('DIRECTORY','MENU','BUTTON')}），
 * 但它所在的 {@code core.iam_menu} 已被 {@code V301} {@code DROP TABLE} 删除——
 * 菜单目录的权威来源迁到了 M04 的 {@code core.sys_menu}（{@code ck_sys_menu_type}）。
 * 照着 V300 写一条 {@code MenuType} 的比对会得到<strong>永远绿的空转守卫</strong>：
 * 约束早已不存在，漂移了也不会有人发现。
 * <p>而 IAM 又不能直接引用 {@code com.nexora.system.domain.model.MenuType}
 * （跨模块只能走 Public API / Facade），所以 {@code VisibleMenuAssembler} 里的
 * {@code "DIRECTORY"} 字面量是<strong>刻意</strong>的，由 M04 侧守卫其 {@code MenuType}
 * 与 {@code ck_sys_menu_type} 一致。
 */
class IamEnumConsistencyTest {

    /** 核心表：用户 / 角色 / 权限点 / 菜单 / 用户角色 / 角色权限 / 角色继承。 */
    private static final String V300 = "db/migration/iam/V300__iam_core_tables.sql";

    /** 角色-菜单改按编码关联，并删除 {@code core.iam_menu}。 */
    private static final String V301 = "db/migration/iam/V301__iam_role_menu_by_code.sql";

    /** 匹配 {@code IN ( ... )}（含 {@code NOT IN}），跨行也匹配。 */
    private static final Pattern IN_LIST = Pattern.compile("IN\\s*\\(([^)]*)\\)");

    /** 匹配 {@code 'XXX'}。 */
    private static final Pattern QUOTED = Pattern.compile("'([^']*)'");

    /** 匹配 {@code ~ '正则'}，用于取 CHECK 里的正则字面量。 */
    private static final Pattern REGEX_LITERAL = Pattern.compile("~\\s*'([^']*)'");

    @Test
    @DisplayName("UserStatus 的取值集合 == ck_iam_user_status 的 IN 列表（含 LOCKED）")
    void 用户状态与库层一致() {
        assertThat(names(UserStatus.values()))
                .isEqualTo(inList(V300, "ck_iam_user_status"));
        // LOCKED 不是可选值：连续登录失败自动锁定要用它，缺了就只能拿 DISABLED 顶替，
        // 而两者语义不同（一个可自动解除、一个需人工恢复）。
        assertThat(inList(V300, "ck_iam_user_status"))
                .containsExactlyInAnyOrder("ACTIVE", "DISABLED", "LOCKED");
    }

    @Test
    @DisplayName("RoleScope 的取值集合 == ck_iam_role_scope 的 IN 列表")
    void 角色作用域与库层一致() {
        assertThat(names(RoleScope.values()))
                .isEqualTo(inList(V300, "ck_iam_role_scope"));
    }

    @Test
    @DisplayName("RoleStatus 的取值集合 == ck_iam_role_status 的 IN 列表")
    void 角色状态与库层一致() {
        assertThat(names(RoleStatus.values()))
                .isEqualTo(inList(V300, "ck_iam_role_status"));
    }

    @Test
    @DisplayName("⚠️ iam_user_role.scope_type 是同一个 RoleScope 的第二处落列（不能漏）")
    void 分配作用域与库层一致() {
        // 同一个枚举落在 iam_role.scope 与 iam_user_role.scope_type 两个列上。
        // 只测前者会漏掉后者：给枚举加值时改了角色表 CHECK、忘了分配表 CHECK →
        // 给用户分配该作用域的角色时 500，而创建角色一切正常。
        assertThat(names(RoleScope.values()))
                .isEqualTo(inList(V300, "ck_iam_user_role_scope_type"));
    }

    @Test
    @DisplayName("DataScopeType 的取值集合 == ck_iam_user_role_data_scope 的 IN 列表（6 个）")
    void 数据范围类型与库层一致() {
        assertThat(names(DataScopeType.values()))
                .isEqualTo(inList(V300, "ck_iam_user_role_data_scope"));
    }

    @Test
    @DisplayName("★ requiresValue() 的集合 == ck_iam_user_role_scope_value 的 NOT IN 列表")
    void 数据范围必须给参数与库层一致() {
        Set<String> dbRequiresValue = inList(V300, "ck_iam_user_role_scope_value");
        Set<String> domainRequiresValue =
                Arrays.stream(DataScopeType.values())
                        .filter(DataScopeType::requiresValue)
                        .map(Enum::name)
                        .collect(Collectors.toCollection(LinkedHashSet::new));

        assertThat(domainRequiresValue)
                .as("领域层与库层的「必须给 data_scope_value」集合必须逐字相同")
                .isEqualTo(dbRequiresValue);
        // 顺带钉住内容本身：这三条是「范围必须具体到某个企业/部门」的落点，
        // 不能悄悄变多（多一个类型就多一处入库前必须填参的场景）或变少（少一个就静默放行空范围）。
        assertThat(dbRequiresValue)
                .containsExactlyInAnyOrder("ORGANIZATION", "DEPARTMENT", "DEPARTMENT_AND_SUB");
    }

    @Test
    @DisplayName("Username 正则与 ck_iam_user_username_format 逐串一致")
    void 登录名正则与库层一致() {
        Pattern db = regexOf(V300, "ck_iam_user_username_format");
        assertProbesAgree(
                "ck_iam_user_username_format",
                db,
                value -> accepts(() -> Username.of(value)),
                List.of(
                        // 下界：字母开头 + 3 个任意允许字符 = 4
                        "abcd",
                        "abc",
                        // 上界：1 + 31 = 32
                        "a2345678901234567890123456789012",
                        "a23456789012345678901234567890123",
                        // 首字符必须是字母
                        "1abc",
                        "_abc",
                        "-abc",
                        // 允许的字符集
                        "a.b_c-1",
                        "ab@cd",
                        "ab cd",
                        "ab/cd"));
    }

    @Test
    @DisplayName("RoleCode 正则与 ck_iam_role_code_format 逐串一致")
    void 角色编码正则与库层一致() {
        Pattern db = regexOf(V300, "ck_iam_role_code_format");
        assertProbesAgree(
                "ck_iam_role_code_format",
                db,
                value -> accepts(() -> RoleCode.of(value)),
                List.of(
                        // 下界：1 + 1 = 2
                        "AB",
                        "A",
                        // 上界：1 + 31 = 32
                        "A2345678901234567890123456789012",
                        "A23456789012345678901234567890123",
                        // 必须大写字母开头
                        "1A",
                        "_A",
                        // 允许的字符集：大写、数字、下划线；连字符与点不行
                        "A_B",
                        "A-B",
                        "A.B",
                        "Ab"));
    }

    @Test
    @DisplayName("PermissionCode 正则与 ck_iam_permission_code_format 逐串一致")
    void 权限点编码正则与库层一致() {
        Pattern db = regexOf(V300, "ck_iam_permission_code_format");
        assertProbesAgree(
                "ck_iam_permission_code_format",
                db,
                value -> accepts(() -> PermissionCode.of(value)),
                List.of(
                        // 层次必须是 2–3 段
                        "a",
                        "a:b",
                        "a:b:c",
                        "a:b:c:d",
                        // 每段小写字母开头
                        "A:b",
                        "a:B",
                        "a:1b",
                        // 空段
                        "a:",
                        ":b",
                        "a::b",
                        // 允许的字符集：小写、数字、连字符
                        "a-b:c-d",
                        "a:b1",
                        "a:b_c",
                        "a:b.c"));
    }

    @Test
    @DisplayName("⚠️ ck_iam_menu_type 所在表已被 V301 删除 —— 不要拿它比 MenuType")
    void 菜单约束已随表迁走() {
        // 这条测试本身不比对任何枚举，它的作用是**拦住一条会被写出来的假守卫**：
        // V300 里的 ck_iam_menu_type / ck_iam_menu_permission_required 看起来正好
        // 对应 M04 的 MenuType 与 MenuType#requiresPermission()，照着写一条比对会永远绿。
        // 真实约束在 M04 的 core.sys_menu（V400 的 ck_sys_menu_type）。
        assertThat(read(V300)).as("V300 里应当仍有 iam_menu 的建表语句").contains("ck_iam_menu_type");
        assertThat(read(V301))
                .as("V301 必须删除 core.iam_menu，否则「菜单权威在 M04」这个决策没有落地")
                .contains("DROP TABLE core.iam_menu");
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
     * <p>值对象「构造即校验」，抛 {@link NexoraException} 即表示拒绝。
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
     * 取某个约束里的 {@code IN (...)} 列表（{@code NOT IN} 同样匹配）。
     *
     * @param resource       迁移文件在测试类路径上的位置
     * @param constraintName 约束名
     * @return 列表里的字符串值
     */
    private static Set<String> inList(String resource, String constraintName) {
        String block = constraintBlock(resource, constraintName);
        Matcher list = IN_LIST.matcher(block);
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
     * @param resource       迁移文件在测试类路径上的位置
     * @param constraintName 约束名
     * @return 库层正则
     */
    private static Pattern regexOf(String resource, String constraintName) {
        String block = constraintBlock(resource, constraintName);
        Matcher literal = REGEX_LITERAL.matcher(block);
        assertThat(literal.find())
                .as("%s 不是「列 ~ '正则'」形态，解析器需要更新", constraintName)
                .isTrue();
        String regex = literal.group(1);
        // PostgreSQL 的 ~ 是不锚定的「包含匹配」，这里的正则都自带 ^...$，
        // 所以与 Java 的 matches() 等价。若哪天有人去掉锚点，这条断言会先报出来。
        assertThat(regex).as("%s 的正则必须自带锚点，否则 ~ 会变成包含匹配", constraintName)
                .startsWith("^")
                .endsWith("$");
        return Pattern.compile(regex);
    }

    /**
     * 截取某个约束的语句块。
     *
     * @param resource       迁移文件在测试类路径上的位置
     * @param constraintName 约束名
     * @return 从约束名起、到下一个 {@code CONSTRAINT} 为止的片段
     */
    private static String constraintBlock(String resource, String constraintName) {
        String sql = read(resource);
        String marker = "CONSTRAINT " + constraintName;
        int start = sql.indexOf(marker);
        assertThat(start).as("%s 里找不到约束 %s", resource, constraintName).isNotNegative();

        // 截到下一个 CONSTRAINT 为止 —— 否则会把后面约束里的 IN / 正则也吃进来
        int next = sql.indexOf("CONSTRAINT ", start + marker.length());
        return next < 0 ? sql.substring(start) : sql.substring(start, next);
    }

    /**
     * 读测试类路径上的迁移文件。
     *
     * @param resource 相对类路径的位置
     * @return 文件内容
     */
    private static String read(String resource) {
        try (InputStream in =
                IamEnumConsistencyTest.class.getClassLoader().getResourceAsStream(resource)) {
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

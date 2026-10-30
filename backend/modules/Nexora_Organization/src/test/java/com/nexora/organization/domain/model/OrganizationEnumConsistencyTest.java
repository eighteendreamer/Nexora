package com.nexora.organization.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.tree.MaterializedPaths;
import com.nexora.organization.domain.OrganizationErrorCode;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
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
 * 枚举 / 值对象与库层 {@code CHECK} 约束的一致性（M02 的枚举守卫）。
 *
 * <h2>⚠️ 为什么读迁移文件而不是抄一份常量</h2>
 * <p>把 {@code ('PENDING','ACTIVE','RESIGNED','DISABLED')} 抄进测试，测的只是
 * 「枚举 == 我抄的那份副本」。迁移改了、副本没改，照样全绿。
 *
 * <h2>★ 最有价值的一条：离职日期的<strong>双向</strong>条件</h2>
 * <p>{@code ck_employee_resigned_at} 的写法是
 * <pre>
 * CHECK ((status = 'RESIGNED') = (resigned_at IS NOT NULL))
 * </pre>
 * 这不是「离职必须有日期」，而是<strong>双向等价</strong>：
 * 离职 ⇔ 有离职日期。反方向同样成立——<strong>非离职状态不得带离职日期</strong>。
 * 只按前一个方向理解会漏掉一类脏数据：员工复职（状态改回 {@code ACTIVE}）时忘了清
 * {@code resigned_at}，报表里就会出现「在职但有离职日期」的人，而这种行不会报错。
 *
 * <p>领域层通过 {@link Employee#resign} 保证正向（离职必带日期），
 * 通过构造器保证反向。<strong>两边一旦漂移，用户看到的是 500 而不是 400</strong>。
 *
 * <h2>★ 第二类：正则约束与值对象正则</h2>
 * <p>{@code ck_organization_code_format} 与 {@code ck_department_path_format} 在
 * {@link OrganizationCode} 与 {@link DepartmentPath}（委托 {@link MaterializedPaths}）
 * 里各写了一遍。这里用<strong>探针等价</strong>比对：覆盖每条正则的上下界与每类非法字符，
 * 断言「同一个字符串两边判定相同」。
 */
class OrganizationEnumConsistencyTest {

    /** 核心表：企业 / 部门 / 团队 / 岗位 / 员工 / 邀请。 */
    private static final String V200 =
            "db/migration/organization/V200__organization_core_tables.sql";

    /** 匹配 {@code IN ( ... )}（含 {@code NOT IN}），跨行也匹配。 */
    private static final Pattern IN_LIST = Pattern.compile("IN\\s*\\(([^)]*)\\)");

    /** 匹配 {@code 'XXX'}。 */
    private static final Pattern QUOTED = Pattern.compile("'([^']*)'");

    /** 匹配 {@code ~ '正则'}，用于取 CHECK 里的正则字面量。 */
    private static final Pattern REGEX_LITERAL = Pattern.compile("~\\s*'([^']*)'");

    /** 匹配 {@code = 'XXX'}。 */
    private static final Pattern EQUALS_LITERAL = Pattern.compile("=\\s*'([^']*)'");

    private static final long TENANT = 1L;
    private static final long ORG = 2L;
    private static final String OPERATOR = "system";

    @Test
    @DisplayName("OrganizationStatus 的取值集合 == ck_organization_status 的 IN 列表")
    void 企业状态与库层一致() {
        assertThat(names(OrganizationStatus.values()))
                .isEqualTo(inList("ck_organization_status"));
    }

    @Test
    @DisplayName("DepartmentStatus 的取值集合 == ck_department_status 的 IN 列表")
    void 部门状态与库层一致() {
        assertThat(names(DepartmentStatus.values()))
                .isEqualTo(inList("ck_department_status"));
    }

    @Test
    @DisplayName("TeamStatus 的取值集合 == ck_team_status 的 IN 列表")
    void 团队状态与库层一致() {
        assertThat(names(TeamStatus.values()))
                .isEqualTo(inList("ck_team_status"));
    }

    @Test
    @DisplayName("PositionStatus 的取值集合 == ck_position_status 的 IN 列表")
    void 岗位状态与库层一致() {
        assertThat(names(PositionStatus.values()))
                .isEqualTo(inList("ck_position_status"));
    }

    @Test
    @DisplayName("EmployeeStatus 的取值集合 == ck_employee_status 的 IN 列表（4 个）")
    void 员工状态与库层一致() {
        assertThat(names(EmployeeStatus.values()))
                .isEqualTo(inList("ck_employee_status"));
    }

    @Test
    @DisplayName("InvitationStatus 的取值集合 == ck_invitation_status 的 IN 列表")
    void 邀请状态与库层一致() {
        assertThat(names(InvitationStatus.values()))
                .isEqualTo(inList("ck_invitation_status"));
    }

    @Test
    @DisplayName("★ 离职日期的双向条件：库层要求的那个状态 == 唯一允许带离职日期的状态")
    void 离职日期双向条件与库层一致() {
        // 库层写的是 (status = 'X') = (resigned_at IS NOT NULL)，是等价而不是蕴含。
        // 先把 X 从 SQL 里取出来，再用它驱动领域层的双向断言——不硬编码 RESIGNED。
        String resignStatus = singleEqualsLiteral("ck_employee_resigned_at");
        assertThat(names(EmployeeStatus.values()))
                .as("ck_employee_resigned_at 引用的状态必须是 EmployeeStatus 的成员")
                .contains(resignStatus);
        EmployeeStatus resigned = EmployeeStatus.valueOf(resignStatus);

        // 正向：离职 ⇔ 有离职日期
        Employee employee = 在职员工();
        employee.resign(LocalDate.of(2026, 9, 30), "个人原因", OPERATOR);
        assertThat(employee.getStatus()).isEqualTo(resigned);
        assertThat(employee.getResignedAt())
                .as("离职必须有离职日期")
                .isNotNull();

        // 反向：非离职状态不得带离职日期 —— 库层用同一个等价式强制它
        assertThatThrownBy(() -> 带离职日期的在职员工())
                .as("非 %s 状态带离职日期，库层会拒绝；领域层必须在构造时就拦下（400 而非 500）",
                        resigned)
                .isInstanceOf(NexoraException.class)
                .extracting(t -> ((NexoraException) t).getErrorCode())
                .isEqualTo(OrganizationErrorCode.EMPLOYEE_RESIGN_DATE_INVALID);

        // 反向的另一半：离职状态缺离职日期，同样非法
        assertThatThrownBy(() -> 离职但无日期的员工(resigned))
                .as("%s 状态缺离职日期，库层会拒绝", resigned)
                .isInstanceOf(NexoraException.class)
                .extracting(t -> ((NexoraException) t).getErrorCode())
                .isEqualTo(OrganizationErrorCode.EMPLOYEE_RESIGN_DATE_INVALID);
    }

    @Test
    @DisplayName("OrganizationCode 正则与 ck_organization_code_format 逐串一致")
    void 企业编码正则与库层一致() {
        assertProbesAgree(
                "ck_organization_code_format",
                regexOf("ck_organization_code_format"),
                value -> accepts(() -> OrganizationCode.of(value)),
                List.of(
                        // 下界：1 + 1 = 2
                        "ab",
                        "a",
                        // 上界：1 + 31 = 32
                        "a" + "0".repeat(31),
                        "a" + "0".repeat(32),
                        // 必须小写字母开头
                        "1a",
                        "Ab",
                        // 允许小写、数字、连字符；不允许下划线与点
                        "a-b1",
                        "a_b",
                        "a.b"));
    }

    @Test
    @DisplayName("★ DepartmentPath 与 ck_department_path_format 逐串一致（形状规则的家在 Core）")
    void 部门路径与库层一致() {
        // 形状规则（正则、尾斜杠、/0/ 中间态）的家在 Core 的 MaterializedPaths，
        // 本模块的 DepartmentPath 只保留领域名与错误码。所以这条守卫实际盯的是
        // 「Core 的形状规则 == M02 迁移里的正则」——跨模块，但比的是同一条业务规则。
        assertProbesAgree(
                "ck_department_path_format",
                regexOf("ck_department_path_format"),
                value -> accepts(() -> DepartmentPath.of(value)),
                List.of(
                        "/1/",
                        "/1/5/",
                        "/1/5/12/",
                        // 必须以斜杠开头和结尾
                        "1/",
                        "/1",
                        "1",
                        "",
                        // 段必须是纯数字
                        "/a/",
                        "/1/a/",
                        // 空段与多余斜杠
                        "//",
                        "/1//",
                        "/1/5//",
                        // 负号与空格
                        "/-1/",
                        "/ 1/"));
        // 长度上限：MaterializedPaths.MAX_LENGTH 与 department.path varchar(512) 是同一条规则
        assertThat(MaterializedPaths.MAX_LENGTH)
                .as("路径长度上限必须与 department.path 的列宽一致")
                .isEqualTo(512);
    }

    @Test
    @DisplayName("★ 部门层级下界：库层 level >= 1 与 Core 的 0 基 depth 必须差 1")
    void 部门层级下界与库层一致() {
        // ⚠️ 这里有两个不同的约定，很容易被「统一」掉：
        //   MaterializedPaths.depth("/1/") = 0   （0 基，数的是边的条数）
        //   Department.level                = 1   （1 基，根部门是 1 级）
        // 库层的 ck_department_level 写的是 level >= 1，站的是 1 基那一侧。
        // 若哪天有人把 level 改成直接取 depth()，根部门的 level 会变 0 → 库层拒绝
        // → 建根部门 500。这条守卫盯的就是这个偏移量。
        int sqlLowerBound = intAfter("ck_department_level", ">=");
        assertThat(sqlLowerBound).as("库层下界应当是 1，没有 0 级部门").isEqualTo(1);
        assertThat(MaterializedPaths.depth("/1/") + 1)
                .as("level 是 1 基、depth 是 0 基，两者必须差 1")
                .isEqualTo(sqlLowerBound);
        assertThat(MaterializedPaths.depth("/1/5/") + 1).isEqualTo(2);
    }

    // ------------------------------------------------------------ 夹具

    private static Employee 在职员工() {
        Employee employee = Employee.create(
                TENANT,
                ORG,
                EmployeeNo.of("E1001"),
                EmployeeName.of("张三"),
                Email.of("zhangsan@acme.com"),
                null,
                null,
                OPERATOR);
        employee.assignId(50L);
        employee.onboard(LocalDate.of(2026, 1, 1), OPERATOR);
        return employee;
    }

    private static Employee 带离职日期的在职员工() {
        return Employee.rehydrate(
                50L,
                TENANT,
                ORG,
                null,
                EmployeeNo.of("E1002"),
                EmployeeName.of("李四"),
                null,
                null,
                null,
                EmployeeStatus.ACTIVE,
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 9, 30),
                0L,
                null,
                OPERATOR,
                null,
                OPERATOR);
    }

    private static Employee 离职但无日期的员工(EmployeeStatus resigned) {
        return Employee.rehydrate(
                51L,
                TENANT,
                ORG,
                null,
                EmployeeNo.of("E1003"),
                EmployeeName.of("王五"),
                null,
                null,
                null,
                resigned,
                LocalDate.of(2026, 1, 1),
                null,
                0L,
                null,
                OPERATOR,
                null,
                OPERATOR);
    }

    // ------------------------------------------------------------ 解析

    /**
     * 逐个探针断言「领域层判定 == 库层正则判定」。
     *
     * @param constraintName 约束名，仅用于失败信息
     * @param db             从迁移文件里取到的库层正则
     * @param domain         领域层的接受判定
     * @param probes         探针字符串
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
     * 取某个约束里 {@code >= N} 的整数。
     *
     * @param constraintName 约束名
     * @param operator       比较运算符
     * @return 整数
     */
    private static int intAfter(String constraintName, String operator) {
        Matcher matcher =
                Pattern.compile(Pattern.quote(operator) + "\\s*(\\d+)")
                        .matcher(block(constraintName));
        assertThat(matcher.find())
                .as("%s 里没有 %s N 形态", constraintName, operator)
                .isTrue();
        return Integer.parseInt(matcher.group(1));
    }

    /**
     * 取某个约束里的 {@code IN (...)} 列表。
     *
     * @param constraintName 约束名
     * @return 列表里的字符串值
     */
    private static Set<String> inList(String constraintName) {
        Matcher list = IN_LIST.matcher(block(constraintName));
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
        Matcher literal = REGEX_LITERAL.matcher(block(constraintName));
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
     * 取某个约束里唯一的 {@code = 'XXX'} 字面量。
     *
     * @param constraintName 约束名
     * @return 字面量
     */
    private static String singleEqualsLiteral(String constraintName) {
        Matcher matcher = EQUALS_LITERAL.matcher(block(constraintName));
        assertThat(matcher.find()).as("%s 里没有 = 'XXX' 形态", constraintName).isTrue();
        return matcher.group(1);
    }

    /**
     * 截取某个约束的语句块。
     *
     * @param constraintName 约束名
     * @return 从约束名起、到下一个 {@code CONSTRAINT} 为止的片段
     */
    private static String block(String constraintName) {
        String sql = read(V200);
        String marker = "CONSTRAINT " + constraintName;
        int start = sql.indexOf(marker);
        assertThat(start).as("%s 里找不到约束 %s", V200, constraintName).isNotNegative();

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
                OrganizationEnumConsistencyTest.class
                        .getClassLoader()
                        .getResourceAsStream(resource)) {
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

package com.nexora.testcase.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 枚举与库层 {@code CHECK ... IN (...)} 的一致性（{@code 09-test-plan.md} 用例 73–78）。
 *
 * <h2>⚠️ 为什么读迁移文件而不是抄一份常量</h2>
 * <p>把 {@code ('DRAFT','ACTIVE',...)} 抄进测试，测的只是「枚举 == 我抄的那份副本」——
 * 迁移改了、副本没改，照样全绿。<strong>那是在测记性，不是在测一致性。</strong>
 *
 * <h2>⚠️ 漏掉会怎样</h2>
 * <p>给枚举加一个值、忘了改 SQL：编译通过、单测全绿，直到<strong>第一次真实写入</strong>
 * 才被 {@code ck_test_case_status} 拒绝 —— 而那是 500，不是 400。
 * 这是 {@code 00-scope} §5 坑 #5「Java 类型 ↔ 列类型不匹配」在 M09 的落点。
 *
 * <p><strong>只比集合不比顺序</strong>：{@code IN (...)} 是集合语义。
 *
 * <h2>⚠️ 用例 75 的「若存在」已核实：存在</h2>
 * <p>测试计划写「{@code TestCaseChangeType}（**若存在**）」，实际类名是
 * {@link ChangeType}，库层 {@code ck_test_case_change_log_type} 也确实存在（7 个值）。
 * 同样，计划写的 {@code AttachmentKind}（若有）实际是 {@link UploadStatus}。
 */
class TestCaseEnumConsistencyTest {

    /** 测试项目（含 {@code ck_test_project_status}）。 */
    private static final String V900 = "db/migration/testcase/V900__test_container_tables.sql";

    /** 用例主表（含 {@code ck_test_case_status}）。 */
    private static final String V901 = "db/migration/testcase/V901__test_case_core.sql";

    /** 协作痕迹（含附件状态与变更日志类型）。 */
    private static final String V903 = "db/migration/testcase/V903__test_case_collaboration.sql";

    /** 执行轮次与明细（含轮次状态与明细结果）。 */
    private static final String V904 = "db/migration/testcase/V904__test_run_execution.sql";

    /** 执行轮次状态扩展迁移。 */
    private static final String V906 = "db/migration/testcase/V906__test_run_execution_control_plane.sql";

    /** 匹配 {@code IN ( ... )}，捕获括号内的内容（跨行也匹配）。 */
    private static final Pattern IN_LIST = Pattern.compile("IN\\s*\\(([^)]*)\\)");

    /** 匹配 {@code 'XXX'}。 */
    private static final Pattern QUOTED = Pattern.compile("'([^']*)'");

    @Test
    @DisplayName("73 TestCaseStatus 的取值集合 == ck_test_case_status 的 IN 列表")
    void 用例状态与库层一致() {
        assertThat(names(TestCaseStatus.values())).isEqualTo(inList(V901, "ck_test_case_status"));
    }

    @Test
    @DisplayName("74 TestProjectStatus 的取值集合 == ck_test_project_status 的 IN 列表")
    void 测试项目状态与库层一致() {
        assertThat(names(TestProjectStatus.values()))
                .isEqualTo(inList(V900, "ck_test_project_status"));
    }

    @Test
    @DisplayName("75 ChangeType 的取值集合 == ck_test_case_change_log_type 的 IN 列表")
    void 变更类型与库层一致() {
        Set<String> expected = inList(V903, "ck_test_case_change_log_type");
        assertThat(names(ChangeType.values())).isEqualTo(expected);
        // VERSION 必须在内：它与 TestCaseVersionCreatedEvent 同源，漏了会让版本快照
        // 有「版本记录」却没有「变更痕迹」，历史面板显示不全。
        assertThat(expected).contains("VERSION");
    }

    @Test
    @DisplayName("76 UploadStatus 的取值集合 == ck_test_case_attachment_status 的 IN 列表")
    void 附件状态与库层一致() {
        assertThat(names(UploadStatus.values()))
                .isEqualTo(inList(V903, "ck_test_case_attachment_status"));
    }

    @Test
    @DisplayName("76b TestRunStatus 与 TestRunItemResult 取值集合与 V904 CHECK 一致")
    void 执行轮次状态与结果与库层一致() {
        Set<String> expectedStatus = new LinkedHashSet<>(inList(V904, "ck_test_run_status"));
        expectedStatus.addAll(inList(V906, "ck_test_run_status_v906"));
        assertThat(names(TestRunStatus.values())).isEqualTo(expectedStatus);
        assertThat(names(TestRunItemResult.values()))
                .isEqualTo(inList(V904, "ck_test_run_item_result"));
    }

    @Test
    @DisplayName("77 isTerminal() 只有 ARCHIVED（与库层终态集合一致）")
    void 终态只有归档() {
        assertThat(Arrays.stream(TestCaseStatus.values()).filter(TestCaseStatus::isTerminal).toList())
                .containsExactly(TestCaseStatus.ARCHIVED);
    }

    @Test
    @DisplayName("⚠️ 77b 「终态」与「可编辑」是两个独立判断：DEPRECATED 不是终态但可编辑")
    void 终态与可编辑是两个判断() {
        // 这不是矛盾，是两个问题：
        //   isTerminal()  = 能不能再流转
        //   isEditable()  = 能不能改内容
        // 若把两者合成一个判断，会给 DEPRECATED 加上「过时所以不能改」的限制，
        // 于是「给一条过时用例补一句为什么过时」变成不可能。
        assertThat(TestCaseStatus.DEPRECATED.isTerminal()).isFalse();
        assertThat(TestCaseStatus.DEPRECATED.isEditable()).isTrue();
        assertThat(TestCaseStatus.ARCHIVED.isTerminal()).isTrue();
        assertThat(TestCaseStatus.ARCHIVED.isEditable()).isFalse();
    }

    @Test
    @DisplayName("77c isEffective() 只有 ACTIVE（覆盖率统计只引用生效用例）")
    void 生效只有激活() {
        assertThat(Arrays.stream(TestCaseStatus.values()).filter(TestCaseStatus::isEffective).toList())
                .containsExactly(TestCaseStatus.ACTIVE);
    }

    @Test
    @DisplayName("77d requiresStepsToActivate() 只有 ACTIVE（两条入边共用同一前置条件）")
    void 激活需要步骤() {
        // 判据挂在状态上而不是边上：DEPRECATED → ACTIVE 同样要求「至少 1 步且每步有预期结果」。
        assertThat(
                        Arrays.stream(TestCaseStatus.values())
                                .filter(TestCaseStatus::requiresStepsToActivate)
                                .toList())
                .containsExactly(TestCaseStatus.ACTIVE);
    }

    @Test
    @DisplayName("78 TestCaseStatus 恰好 4 个值（防「顺手加个 REVIEWING」）")
    void 用例状态恰好四个() {
        // 顺序也钉住：DRAFT → ACTIVE → DEPRECATED → ARCHIVED 是设计文档的书写顺序，
        // 前端的状态筛选下拉按 values() 渲染。
        assertThat(TestCaseStatus.values())
                .containsExactly(
                        TestCaseStatus.DRAFT,
                        TestCaseStatus.ACTIVE,
                        TestCaseStatus.DEPRECATED,
                        TestCaseStatus.ARCHIVED);
    }

    /**
     * 从迁移文件里取某个约束的 {@code IN (...)} 列表。
     *
     * @param resource       迁移文件在测试类路径上的位置
     * @param constraintName 约束名
     * @return 列表里的字符串值
     */
    private static Set<String> inList(String resource, String constraintName) {
        String sql = read(resource);
        int start = sql.indexOf("CONSTRAINT " + constraintName);
        assertThat(start).as("%s 里找不到约束 %s", resource, constraintName).isNotNegative();

        // 截到下一个 CONSTRAINT 为止 —— 否则会把后面约束里的 IN 也吃进来
        int next = sql.indexOf("CONSTRAINT ", start + "CONSTRAINT ".length());
        String block = next < 0 ? sql.substring(start) : sql.substring(start, next);

        Matcher list = IN_LIST.matcher(block);
        assertThat(list.find()).as("%s 不是 IN (...) 形态，解析器需要更新", constraintName).isTrue();

        Matcher quoted = QUOTED.matcher(list.group(1));
        Set<String> values = new LinkedHashSet<>();
        while (quoted.find()) {
            values.add(quoted.group(1));
        }
        assertThat(values).as("%s 的 IN 列表解析为空", constraintName).isNotEmpty();
        return values;
    }

    /**
     * 读测试类路径上的迁移文件。
     *
     * @param resource 相对类路径的位置
     * @return 文件内容
     */
    private static String read(String resource) {
        try (InputStream in =
                TestCaseEnumConsistencyTest.class.getClassLoader().getResourceAsStream(resource)) {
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

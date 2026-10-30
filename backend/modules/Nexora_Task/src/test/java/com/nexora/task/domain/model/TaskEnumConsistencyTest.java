package com.nexora.task.domain.model;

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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * 枚举与库层 {@code CHECK ... IN (...)} 的一致性（{@code 09-test-plan.md} 用例 71–78）。
 *
 * <h2>⚠️ 为什么 74–78 要<u>读迁移文件</u>而不是抄一份常量</h2>
 * <p>把 {@code ('TASK','BUG',...)} 抄进测试里，测的就只是「枚举 == 我抄的那份副本」——
 * 迁移改了、副本没改，照样全绿。<strong>那不是在测一致性，是在测记性。</strong>
 * 所以这里用 {@code getResourceAsStream} 把 {@code V800}/{@code V801} 读进来，
 * 按约束名截出 {@code IN (...)} 的字符串列表，与 {@code Enum#name()} 集合比对。
 *
 * <h2>⚠️ 漏掉这条会怎样（不是理论风险）</h2>
 * <p>给枚举加一个值、忘了改 SQL：编译通过、单测全绿，直到<strong>第一次真实插入</strong>
 * 才由 {@code ck_task_type} 拒绝 —— 而那是 500，不是 400。反过来删 SQL 里的值同理。
 * 这就是 {@code 00-scope} §5 坑 #5「Java 类型 ↔ 列类型不匹配」在 M03 的落点
 * （M03 没有 jsonb 列，同一族问题落在枚举列与数值列上）。
 *
 * <p><strong>只比集合，不比顺序</strong>：{@code IN (...)} 是集合语义，
 * {@code ('BUG','TASK')} 与 {@code ('TASK','BUG')} 完全等价。
 */
class TaskEnumConsistencyTest {

    /** 任务主表（含 {@code ck_task_type} / {@code ck_task_status}）。 */
    private static final String V800 = "db/migration/task/V800__task_core_tables.sql";

    /** 协作痕迹表（含附件状态与变更日志的两个枚举列）。 */
    private static final String V801 = "db/migration/task/V801__task_collaboration.sql";

    /** 匹配 {@code IN ( ... )}，捕获括号内的内容。 */
    private static final Pattern IN_LIST = Pattern.compile("IN\\s*\\(([^)]*)\\)");

    /** 匹配 {@code 'XXX'}。 */
    private static final Pattern QUOTED = Pattern.compile("'([^']*)'");

    @ParameterizedTest(name = "{0}.isIssue() == true")
    @EnumSource(
            value = TaskType.class,
            names = {"BUG", "INCIDENT", "IMPROVEMENT", "TECHNICAL_DEBT"})
    @DisplayName("71 isIssue() 对 BUG/INCIDENT/IMPROVEMENT/TECHNICAL_DEBT 为 true")
    void 非普通任务都是缺陷(TaskType type) {
        assertThat(type.isIssue()).isTrue();
    }

    @Test
    @DisplayName("72 isIssue() 对 TASK 为 false（Issue 是派生概念，不落列）")
    void 普通任务不是缺陷() {
        assertThat(TaskType.TASK.isIssue()).isFalse();
    }

    @ParameterizedTest(name = "{0}.supportsVerification() == false")
    @EnumSource(
            value = TaskType.class,
            names = {"TASK", "INCIDENT", "IMPROVEMENT", "TECHNICAL_DEBT"})
    @DisplayName("73 supportsVerification() 只对 BUG 为 true（INCIDENT 也是 false，决策 D25）")
    void 只有缺陷支持验证(TaskType type) {
        assertThat(type.supportsVerification()).isFalse();
    }

    @Test
    @DisplayName("73b supportsVerification() 恰好一个 true（新类型不会默认获得验证能力）")
    void 恰好一个类型支持验证() {
        // 与 ck_task_verified_only_for_bug 同一条规则。若哪天有人「顺手」让 INCIDENT 也返回 true，
        // 领域层会放行 REOPENED/VERIFIED，而库层拒绝 → 500。
        assertThat(Arrays.stream(TaskType.values()).filter(TaskType::supportsVerification).toList())
                .containsExactly(TaskType.BUG);
    }

    @Test
    @DisplayName("74 TaskType 的取值集合 == ck_task_type 的 IN 列表")
    void 任务类型与库层一致() {
        assertThat(names(TaskType.values())).isEqualTo(inList(V800, "ck_task_type"));
    }

    @Test
    @DisplayName("75 TaskStatus 的取值集合 == ck_task_status 的 IN 列表")
    void 任务状态与库层一致() {
        assertThat(names(TaskStatus.values())).isEqualTo(inList(V800, "ck_task_status"));
    }

    @Test
    @DisplayName("76 UploadStatus 的取值集合 == ck_task_attachment_status 的 IN 列表")
    void 附件状态与库层一致() {
        assertThat(names(UploadStatus.values()))
                .isEqualTo(inList(V801, "ck_task_attachment_status"));
    }

    @Test
    @DisplayName("77 ChangeType 的取值集合 == ck_task_change_log_type 的 IN 列表")
    void 变更类型与库层一致() {
        assertThat(names(ChangeType.values()))
                .isEqualTo(inList(V801, "ck_task_change_log_type"));
    }

    @Test
    @DisplayName("78 AsRole 的取值集合 == ck_task_change_log_as_role 的 IN 列表（含 GOVERNOR）")
    void 变更身份与库层一致() {
        Set<String> expected = inList(V801, "ck_task_change_log_as_role");
        assertThat(names(AsRole.values())).isEqualTo(expected);
        // 单独点名 GOVERNOR：它是「治理者代操作」的痕迹，漏了会让四眼原则的审计链断掉
        assertThat(expected).contains("GOVERNOR");
    }

    /**
     * 从迁移文件里取某个约束的 {@code IN (...)} 列表。
     *
     * @param resource       迁移文件在测试类路径上的位置
     * @param constraintName 约束名（如 {@code ck_task_type}）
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
        try (InputStream in = TaskEnumConsistencyTest.class.getClassLoader().getResourceAsStream(resource)) {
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

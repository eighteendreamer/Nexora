package com.nexora.requirement.domain.model;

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
 * 枚举与库层 {@code CHECK ... IN (...)} 的一致性（M07 的枚举守卫）。
 *
 * <h2>⚠️ 为什么读迁移文件而不是抄一份常量</h2>
 * <p>把 {@code ('EPIC','STORY','SUBTASK')} 抄进测试，测的只是「枚举 == 我抄的那份副本」——
 * 迁移改了、副本没改，照样全绿。<strong>那是在测记性，不是在测一致性。</strong>
 *
 * <h2>★ 最有价值的一条：四眼原则的跨文件守卫</h2>
 * <p>{@code ck_requirement_approved_required} 规定「{@code status} 属于
 * {APPROVED, IN_PROGRESS, DONE} 时 {@code approved_at} 必须非空」。
 * 领域层用 {@link RequirementStatus#requiresApprovalStamp()} 表达同一条规则。
 * <strong>两边一旦漂移，四眼原则就静默失效</strong>：
 * <ul>
 *   <li>库层多一个状态而枚举没跟 → 那个状态可以通过<b>未经批准</b>的路径进入，库层也不拦；</li>
 *   <li>枚举多一个状态而库层没跟 → 领域层要求批准时间，但库层不校验，
 *       一旦某条写路径漏填就进库了。</li>
 * </ul>
 * 这两种漂移都<strong>不会让任何编译或单测失败</strong>，只能靠这条比对。
 */
class RequirementEnumConsistencyTest {

    /** 需求主表（含类型、状态、四眼约束）。 */
    private static final String V700 =
            "db/migration/requirement/V700__requirement_core_tables.sql";

    /** 协作痕迹（含附件状态与变更类型）。 */
    private static final String V701 =
            "db/migration/requirement/V701__requirement_collaboration.sql";

    /** 模板表（{@code default_type} 是同一个 {@link RequirementType} 的第二处落列）。 */
    private static final String V702 = "db/migration/requirement/V702__requirement_template.sql";

    /** 匹配 {@code IN ( ... )}（含 {@code NOT IN}），跨行也匹配。 */
    private static final Pattern IN_LIST = Pattern.compile("IN\\s*\\(([^)]*)\\)");

    /** 匹配 {@code 'XXX'}。 */
    private static final Pattern QUOTED = Pattern.compile("'([^']*)'");

    @Test
    @DisplayName("RequirementType 的取值集合 == ck_requirement_type 的 IN 列表")
    void 需求类型与库层一致() {
        assertThat(names(RequirementType.values()))
                .isEqualTo(inList(V700, "ck_requirement_type"));
    }

    @Test
    @DisplayName("RequirementStatus 的取值集合 == ck_requirement_status 的 IN 列表（8 个）")
    void 需求状态与库层一致() {
        assertThat(names(RequirementStatus.values()))
                .isEqualTo(inList(V700, "ck_requirement_status"));
    }

    @Test
    @DisplayName("AttachmentStatus 的取值集合 == ck_requirement_attachment_status 的 IN 列表")
    void 附件状态与库层一致() {
        assertThat(names(AttachmentStatus.values()))
                .isEqualTo(inList(V701, "ck_requirement_attachment_status"));
    }

    @Test
    @DisplayName("ChangeType 的取值集合 == ck_requirement_change_log_type 的 IN 列表")
    void 变更类型与库层一致() {
        assertThat(names(ChangeType.values()))
                .isEqualTo(inList(V701, "ck_requirement_change_log_type"));
    }

    @Test
    @DisplayName("⚠️ 模板表的 default_type 用的是同一个枚举（第二处落列不能漏）")
    void 模板默认类型与库层一致() {
        // 同一个枚举落在两个列上。只测主表会漏掉模板：有人给枚举加值、改了主表 CHECK、
        // 忘了改模板 CHECK → 用模板建需求时 500。
        assertThat(names(RequirementType.values()))
                .isEqualTo(inList(V702, "ck_requirement_template_type"));
    }

    @Test
    @DisplayName("★ 四眼原则：requiresApprovalStamp() 的集合 == ck_requirement_approved_required 的 NOT IN 列表")
    void 四眼原则与库层一致() {
        Set<String> dbRequiresApproval = inList(V700, "ck_requirement_approved_required");
        Set<String> domainRequiresApproval =
                Arrays.stream(RequirementStatus.values())
                        .filter(RequirementStatus::requiresApprovalStamp)
                        .map(Enum::name)
                        .collect(Collectors.toCollection(LinkedHashSet::new));

        assertThat(domainRequiresApproval)
                .as("领域层与库层的「必须已批准」集合必须逐字相同")
                .isEqualTo(dbRequiresApproval);
        // 顺带钉住内容本身：这三条是四眼原则的落点，不能悄悄变多或变少
        assertThat(dbRequiresApproval)
                .containsExactlyInAnyOrder("APPROVED", "IN_PROGRESS", "DONE");
    }

    @Test
    @DisplayName("⚠️ 终态只有 CANCELLED —— DONE 不是终态（可以 reopen 回 IN_PROGRESS）")
    void 终态只有取消() {
        assertThat(
                        Arrays.stream(RequirementStatus.values())
                                .filter(RequirementStatus::isTerminal)
                                .toList())
                .containsExactly(RequirementStatus.CANCELLED);
    }

    @Test
    @DisplayName("只读状态是 DONE 与 CANCELLED（评论/附件仍可查看）")
    void 只读状态有两个() {
        assertThat(
                        Arrays.stream(RequirementStatus.values())
                                .filter(RequirementStatus::readOnly)
                                .toList())
                .containsExactlyInAnyOrder(
                        RequirementStatus.DONE, RequirementStatus.CANCELLED);
    }

    @Test
    @DisplayName("isPostDraft() 对 DRAFT 为 false，其余为 true（「提交后必须有关联项目」的判据）")
    void 提交后判据() {
        assertThat(RequirementStatus.DRAFT.isPostDraft()).isFalse();
        assertThat(
                        Arrays.stream(RequirementStatus.values())
                                .filter(status -> status != RequirementStatus.DRAFT)
                                .allMatch(RequirementStatus::isPostDraft))
                .isTrue();
    }

    /**
     * 从迁移文件里取某个约束的 {@code IN (...)} 列表（{@code NOT IN} 同样匹配）。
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
                RequirementEnumConsistencyTest.class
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

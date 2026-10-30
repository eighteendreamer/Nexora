package com.nexora.project.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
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
 * 枚举 / 值对象与库层 {@code CHECK} 约束的一致性（M06 的枚举守卫）。
 *
 * <h2>为什么 M06 需要这份守卫</h2>
 * <p>M06 有 <strong>六条「同一条业务规则在库层与领域层各写一遍」</strong>：
 * <ul>
 *   <li>项目编码 {@code ^[A-Z][A-Z0-9]{1,9}$}（{@code ProjectCode.FORMAT} 与
 *       {@code ck_project_code_format}）；</li>
 *   <li>标签编码 {@code ^[a-z][a-z0-9_-]{1,63}$}（与项目编码<strong>大小写相反</strong>）；</li>
 *   <li>标签颜色 {@code ^#[0-9A-Fa-f]{6}$}；</li>
 *   <li>文档链接协议白名单 {@code ^https?://}（这是本模块唯一会输出成可点击链接的数据）；</li>
 *   <li>三条「状态 ⇔ 时间戳」双向条件（归档 / 迭代关闭 / 里程碑完成 / 成员离开）；</li>
 *   <li>成员离开原因的<strong>豁免式</strong>约束（{@code ACTIVE} 时豁免）。</li>
 * </ul>
 * 任一处漂移的方向只有两种：领域层松、库层严 ⇒ 用户拿到 <strong>500</strong>；
 * 领域层严、库层松 ⇒ 合法输入被 400。前者是本类要挡的主要风险。
 *
 * <h2>★ 探针等价必须先扣掉「归一」</h2>
 * <p>{@link ProjectCode} 与 {@link LabelColor} 都在构造时<strong>归一</strong>
 * （去空白 + 转大写），而库层正则看到的是归一后的值。因此探针必须是
 * <strong>已经归一过</strong>的输入——否则 {@code "nex"} 会被判成「领域放行、库层拒绝」，
 * 而那不是漂移，是归一在生效。归一本身单独用一条断言钉住（见「归一」小节）。
 *
 * <h2>★ 一条刻意不对称：库层放行 {@code http://}，领域层拒绝它</h2>
 * <p>{@code ck_project_doc_link_url_scheme} 只做协议前缀白名单，{@code http://} 能过；
 * {@link DocLinkUrl} 额外要求「有主机」。方向是<strong>领域更严</strong>——
 * 拒绝得早是 400，反过来（库层严、领域松）才是 500。这个不对称被显式钉住，
 * 以免有人「顺手」把值对象放宽到与库层同宽。
 */
class ProjectEnumConsistencyTest {

    /** 项目主表 + 项目成员表。 */
    private static final String V600 = "db/migration/project/V600__project_core_tables.sql";

    /** 迭代表 + 里程碑表。 */
    private static final String V601 = "db/migration/project/V601__project_cycle_and_milestone.sql";

    /** 标签表 + 视图表 + 文档链接表。 */
    private static final String V602 = "db/migration/project/V602__project_label_view_doclink.sql";

    /** 按版本升序——顺序即语义，后出现的定义覆盖先出现的。 */
    private static final List<String> MIGRATIONS = List.of(V600, V601, V602);

    /** 匹配 {@code IN ( ... )}（含 {@code NOT IN}），跨行也匹配。 */
    private static final Pattern IN_LIST = Pattern.compile("IN\\s*\\(([^)]*)\\)");

    /** 匹配 {@code 'XXX'}。 */
    private static final Pattern QUOTED = Pattern.compile("'([^']*)'");

    /** 匹配 {@code ~ '正则'} / {@code ~* '正则'}。 */
    private static final Pattern REGEX_LITERAL = Pattern.compile("~\\*?\\s*'([^']*)'");

    /** 匹配 {@code = 'XXX'}。 */
    private static final Pattern EQUALS_LITERAL = Pattern.compile("=\\s*'([^']*)'");

    /** 匹配 {@code >= N}。 */
    private static final Pattern GREATER_EQUAL_INT = Pattern.compile(">=\\s*(\\d+)");

    private static final String OPERATOR = "tester";

    // ------------------------------------------------------------ 编码 / 颜色 / 协议

    @Test
    @DisplayName("★ ProjectCode 正则与 ck_project_code_format 逐串一致")
    void 项目编码与库层一致() {
        Pattern db = regexOf("ck_project_code_format");

        assertProbesAgree(
                "ck_project_code_format",
                db,
                value -> accepts(() -> new ProjectCode(value)),
                List.of(
                        // 合法：2–10 位、大写开头
                        "AB",
                        "A1",
                        "NEX",
                        "NEXORA2026",
                        "ABCDEFGHIJ",
                        // 长度边界（1 位与 11 位都不行）
                        "A",
                        "ABCDEFGHIJK",
                        // 必须以大写字母开头
                        "1AB",
                        "9",
                        // 只允许大写字母与数字
                        "NEX-1",
                        "NEX_1",
                        "N EX",
                        "NÉX",
                        ""));

        // 归一（去空白 + 转大写）发生在入库之前，库层只会看到归一后的值。
        // 这一条必须与上面的探针分开：把 "nex" 放进探针列表会得到假红。
        assertThat(ProjectCode.normalize("  nex  ")).isEqualTo("NEX");
        assertThat(new ProjectCode("  nex  ").value()).isEqualTo("NEX");
        assertThat(db.matcher(new ProjectCode("nex").value()).matches())
                .as("归一后的值必须能被库层正则接受")
                .isTrue();
    }

    @Test
    @DisplayName("★ LabelCode 正则与 ck_project_label_code_format 逐串一致（与项目编码大小写相反）")
    void 标签编码与库层一致() {
        Pattern db = regexOf("ck_project_label_code_format");

        assertProbesAgree(
                "ck_project_label_code_format",
                db,
                value -> accepts(() -> new LabelCode(value)),
                List.of(
                        "hi",
                        "p0",
                        "bug_fix",
                        "high-priority",
                        "a".repeat(64),
                        // 长度边界（1 位与 65 位都不行）
                        "a",
                        "a".repeat(65),
                        // 必须小写字母开头
                        "A",
                        "1abc",
                        "_abc",
                        "-abc",
                        // 只允许小写字母 / 数字 / 下划线 / 连字符
                        "High",
                        "a b",
                        "a.b"));

        // 与项目编码的大小写方向相反是刻意的：编码面向 URL 查询参数与前端本地键。
        // 两条正则的「开头字符类」必须不同，否则就是抄错了其中一条。
        assertThat(regexOf("ck_project_label_code_format").pattern())
                .as("标签编码小写开头、项目编码大写开头——两条规则刻意相反")
                .isNotEqualTo(regexOf("ck_project_code_format").pattern());
    }

    @Test
    @DisplayName("★ LabelColor 正则与 ck_project_label_color_format 逐串一致，且归一为大写")
    void 标签颜色与库层一致() {
        Pattern db = regexOf("ck_project_label_color_format");

        assertProbesAgree(
                "ck_project_label_color_format",
                db,
                value -> accepts(() -> new LabelColor(value)),
                List.of(
                        "#1F6FEB",
                        "#1f6feb",
                        "#000000",
                        "#FFFFFF",
                        // 位数不对
                        "#12345",
                        "#1234567",
                        // 缺 #
                        "1F6FEB",
                        // 非十六进制
                        "#GGGGGG",
                        "red",
                        // 带 alpha 通道（库层列宽 16 也不放行）
                        "#1f6feb80",
                        ""));

        // 库层允许大小写，值对象归一为大写——两者对同一输入都放行，只是存储形态统一
        assertThat(new LabelColor("#1f6feb").value()).isEqualTo("#1F6FEB");
        assertThat(new LabelColor("#1f6feb").value())
                .as("归一后的值仍必须被库层接受")
                .matches(db.pattern());
    }

    @Test
    @DisplayName("★ DocLinkUrl 协议白名单与 ck_project_doc_link_url_scheme 一致（库层 ~* 大小写不敏感）")
    void 文档链接协议与库层一致() {
        String literal = regexLiteral("ck_project_doc_link_url_scheme");
        assertThat(literal)
                .as("库层用 ~* 前缀匹配，没有结尾锚点")
                .isEqualTo("^https?://");
        // ⚠️ PostgreSQL 的 ~ 是「包含匹配」（search），对应 Java 的 find() 而不是 matches()。
        // 其余约束的正则自带 ^...$，两种调用等价；这条没有 $，用 matches() 会把
        // http://example.com/a 判成「库层拒绝」，从而得出与事实相反的结论。
        Pattern db = Pattern.compile(literal, Pattern.CASE_INSENSITIVE);

        for (String probe : List.of(
                "http://example.com/a",
                "https://example.com/a?b=1",
                "HTTP://EXAMPLE.COM",
                "Https://example.com")) {
            assertThat(db.matcher(probe).find()).as("库层必须放行 %s", probe).isTrue();
            assertThat(accepts(() -> new DocLinkUrl(probe)))
                    .as("库层放行的协议，值对象也必须放行：%s", probe)
                    .isTrue();
        }

        for (String probe : List.of(
                "ftp://example.com",
                "file:///etc/passwd",
                "javascript:alert(1)",
                "data:text/html;base64,eA==",
                "//example.com",
                "/relative/path")) {
            assertThat(db.matcher(probe).find()).as("库层必须拒绝 %s", probe).isFalse();
            assertThat(accepts(() -> new DocLinkUrl(probe)))
                    .as("库层拒绝的输入，值对象也必须拒绝：%s", probe)
                    .isFalse();
        }

        // ★ 刻意不对称：库层只认协议前缀，http:// 能过；值对象额外要求有主机。
        // 方向是「领域更严」——拒绝得早是 400，反过来才是 500。
        assertThat(db.matcher("http://").find())
                .as("库层前缀白名单确实放行 http://")
                .isTrue();
        assertThat(accepts(() -> new DocLinkUrl("http://")))
                .as("值对象必须拒绝没有主机的地址（点了不知道去哪，也常被用来绕过前缀校验）")
                .isFalse();
    }

    // ------------------------------------------------------------ 状态集合

    @Test
    @DisplayName("ProjectStatus 的取值集合 == ck_project_status 的 IN 列表（两态）")
    void 项目状态与库层一致() {
        assertThat(names(ProjectStatus.values())).isEqualTo(inList("ck_project_status"));
        assertThat(inList("ck_project_status"))
                .as("只有两态：PLANNED / COMPLETED / SUSPENDED 都被否决过（见 ProjectStatus 类注释）")
                .containsExactlyInAnyOrder("ACTIVE", "ARCHIVED");
        assertThat(ProjectStatus.ARCHIVED.readOnly()).isTrue();
        assertThat(ProjectStatus.ACTIVE.readOnly()).isFalse();
    }

    @Test
    @DisplayName("★ 归档双向条件：库层要求的那个状态 == ProjectStatus.readOnly() 为真的状态")
    void 归档双向条件与库层一致() {
        String archivedStatus = singleEqualsLiteral("ck_project_archived_consistency");
        assertThat(ProjectStatus.valueOf(archivedStatus).readOnly())
                .as(
                        "ck_project_archived_consistency 是 (status = '%s') = (archived_at IS NOT NULL)，"
                                + "领域层的「只读」判定必须落在同一个状态上，否则归档后仍可写",
                        archivedStatus)
                .isTrue();

        // 正向：archive() 必须同时置状态与时间
        Project archived = 项目().archive(OPERATOR);
        assertThat(archived.status()).isEqualTo(ProjectStatus.ARCHIVED);
        assertThat(archived.archivedAt()).isNotNull();
        assertThat(archived.unarchive(OPERATOR).status()).isEqualTo(ProjectStatus.ACTIVE);

        // 反向一：ACTIVE 却带归档时间
        assertThatThrownBy(() -> 项目(ProjectStatus.ACTIVE, Instant.now()))
                .as("库层是双向等价：ACTIVE 带 archived_at 会被拒绝，领域层也必须拒绝")
                .isInstanceOf(NexoraException.class);

        // 反向二：ARCHIVED 却没有归档时间
        assertThatThrownBy(() -> 项目(ProjectStatus.ARCHIVED, null))
                .as("ARCHIVED 没有 archived_at 同样自相矛盾")
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("ProjectRole 的取值集合 == ck_project_member_role 的 IN 列表，且等级是严格全序")
    void 项目角色与库层一致() {
        assertThat(names(ProjectRole.values())).isEqualTo(inList("ck_project_member_role"));
        assertThat(inList("ck_project_member_role"))
                .as("固定三角色（决策 D9：自定义项目角色会让「它能干什么」无解）")
                .containsExactlyInAnyOrder("OWNER", "MEMBER", "VIEWER");

        // 等级必须两两不同：新增一个与既有角色同级的角色，
        // 「至少负责人」这类判定会把它一起放行（越权），且不报错。
        for (ProjectRole a : ProjectRole.values()) {
            for (ProjectRole b : ProjectRole.values()) {
                boolean sameLevel = a.atLeast(b) && b.atLeast(a);
                assertThat(sameLevel)
                        .as("角色 %s 与 %s 的等级必须不同，否则 atLeast 无法区分它们", a, b)
                        .isEqualTo(a == b);
            }
        }
        assertThat(ProjectRole.OWNER.atLeast(ProjectRole.VIEWER)).isTrue();
        assertThat(ProjectRole.VIEWER.atLeast(ProjectRole.OWNER)).isFalse();
    }

    @Test
    @DisplayName("MemberStatus 的取值集合 == ck_project_member_status 的 IN 列表")
    void 成员状态与库层一致() {
        assertThat(names(MemberStatus.values())).isEqualTo(inList("ck_project_member_status"));
        assertThat(inList("ck_project_member_status"))
                .as("INACTIVE 不删行（保留「曾经是谁」），因此只有两态")
                .containsExactlyInAnyOrder("ACTIVE", "INACTIVE");
    }

    @Test
    @DisplayName("CycleStatus 的取值集合 == ck_project_cycle_status，且终态 == 关闭一致性放行的状态")
    void 迭代状态与库层一致() {
        assertThat(names(CycleStatus.values())).isEqualTo(inList("ck_project_cycle_status"));

        Set<String> terminal =
                Arrays.stream(CycleStatus.values())
                        .filter(CycleStatus::terminal)
                        .map(Enum::name)
                        .collect(Collectors.toCollection(LinkedHashSet::new));
        assertThat(terminal).containsExactly("COMPLETED");

        // 库层 ck_project_cycle_closed_consistency 是 (status = 'COMPLETED') = (closed_at IS NOT NULL)。
        // 它放行的那个状态必须恰好是领域层的终态集合——否则「关闭」与「终态」是两件事。
        assertThat(equalsLiterals("ck_project_cycle_closed_consistency"))
                .as("关闭一致性约束里的状态必须等于 CycleStatus 的终态集合")
                .isEqualTo(terminal);
    }

    @Test
    @DisplayName("★ 迭代关闭双向条件与 ck_project_cycle_closed_consistency 一致")
    void 迭代关闭双向条件与库层一致() {
        ProjectCycle planned = 迭代();
        assertThat(planned.status()).isEqualTo(CycleStatus.PLANNED);
        assertThat(planned.closedAt()).isNull();

        ProjectCycle completed = planned.activate(OPERATOR).complete(OPERATOR);
        assertThat(completed.status()).isEqualTo(CycleStatus.COMPLETED);
        assertThat(completed.closedAt()).isNotNull();

        // COMPLETED 是终态：不可回退（与里程碑刻意不同）
        assertThatThrownBy(() -> completed.reopen(OPERATOR))
                .isInstanceOf(NexoraException.class);

        // 反向：COMPLETED 无关闭时间 / 非 COMPLETED 带关闭时间
        assertThatThrownBy(() -> 迭代(CycleStatus.COMPLETED, null))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> 迭代(CycleStatus.PLANNED, Instant.now()))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★ 里程碑 COMPLETED 可回退，迭代 COMPLETED 不可——同一字面量、相反语义")
    void 里程碑状态与库层一致且回退语义相反() {
        assertThat(names(MilestoneStatus.values())).isEqualTo(inList("ck_project_milestone_status"));
        assertThat(inList("ck_project_milestone_status"))
                .as("OPEN / COMPLETED（没有 IN_PROGRESS：里程碑是目标节点，不是工作流）")
                .containsExactlyInAnyOrder("OPEN", "COMPLETED");

        // 两条约束都是「状态 ⇔ 时间戳」的双向等价，但回退语义刻意相反
        assertThat(equalsLiterals("ck_project_milestone_completed_consistency"))
                .containsExactly("COMPLETED");

        ProjectMilestone done = 里程碑().complete(OPERATOR);
        assertThat(done.status()).isEqualTo(MilestoneStatus.COMPLETED);
        assertThat(done.completedAt()).isNotNull();
        assertThat(done.reopen(OPERATOR).status())
                .as("里程碑允许回退：禁止回退会让人不敢点完成")
                .isEqualTo(MilestoneStatus.OPEN);

        assertThat(CycleStatus.COMPLETED.terminal())
                .as("迭代是时间盒，关闭即事实——同一个 COMPLETED 字面量在两侧语义相反")
                .isTrue();

        // 反向：COMPLETED 无完成时间 / 非 COMPLETED 带完成时间
        assertThatThrownBy(() -> 里程碑(MilestoneStatus.COMPLETED, null))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> 里程碑(MilestoneStatus.OPEN, Instant.now()))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("ViewLayout 的取值集合 == ck_project_view_layout 的 IN 列表（五种）")
    void 视图布局与库层一致() {
        assertThat(names(ViewLayout.values())).isEqualTo(inList("ck_project_view_layout"));
        assertThat(inList("ck_project_view_layout"))
                .as("布局是一等属性（独立列而非塞进 filter_json），因此必须被库层约束")
                .containsExactlyInAnyOrder("LIST", "BOARD", "CALENDAR", "TIMELINE", "TABLE");
    }

    // ------------------------------------------------------------ 成员离开

    @Test
    @DisplayName("★ 成员离开双向条件与 ck_project_member_left_consistency 一致")
    void 成员离开双向条件与库层一致() {
        String leftStatus = singleEqualsLiteral("ck_project_member_left_consistency");
        assertThat(MemberStatus.valueOf(leftStatus))
                .as("库层要求的那个状态必须是 INACTIVE")
                .isEqualTo(MemberStatus.INACTIVE);

        ProjectMember removed = 成员().remove(MemberLeftReason.REMOVED, null, OPERATOR);
        assertThat(removed.status()).isEqualTo(MemberStatus.INACTIVE);
        assertThat(removed.leftAt()).isNotNull();
        assertThat(removed.leftReason()).isEqualTo(MemberLeftReason.REMOVED);

        // 重新加入必须把离开字段一起清空，否则 status = ACTIVE 与 leftAt != null 并存
        ProjectMember rejoined = removed.rejoin(ProjectRole.MEMBER, null, null, OPERATOR);
        assertThat(rejoined.status()).isEqualTo(MemberStatus.ACTIVE);
        assertThat(rejoined.leftAt()).isNull();
        assertThat(rejoined.leftReason()).isNull();

        // 反向：ACTIVE 带离开时间 / INACTIVE 无离开时间
        assertThatThrownBy(() -> 成员(MemberStatus.ACTIVE, Instant.now(), null))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> 成员(MemberStatus.INACTIVE, null, MemberLeftReason.REMOVED))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★ 离开原因的豁免状态 == ck_project_member_left_reason 里放行的那个状态")
    void 离开原因豁免与库层一致() {
        Set<String> dbExemptStatus = equalsLiterals("ck_project_member_left_reason");
        assertThat(dbExemptStatus)
                .as("库层写成 member_status = 'ACTIVE' OR left_reason IN (...)，豁免状态只能有一个")
                .containsExactly(MemberStatus.ACTIVE.name());

        assertThat(inList("ck_project_member_left_reason"))
                .as("库层认可的离开原因必须恰好是 MemberLeftReason 的取值")
                .isEqualTo(names(MemberLeftReason.values()));
        assertThat(inList("ck_project_member_left_reason"))
                .as("DISABLED 保留但第一阶段不使用（决策 D36）")
                .containsExactlyInAnyOrder("RESIGNED", "REMOVED", "DISABLED");

        // 两侧同向：豁免状态可以不带原因，非豁免状态必须带
        assertThatCode(() -> 成员(MemberStatus.ACTIVE, null, null))
                .as("ACTIVE 在库层豁免 left_reason，领域层也必须允许为空")
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> 成员(MemberStatus.INACTIVE, Instant.now(), null))
                .as("INACTIVE 不在豁免列表里，领域层必须拒绝空的离开原因")
                .isInstanceOf(NexoraException.class);
    }

    // ------------------------------------------------------------ 部门快照

    @Test
    @DisplayName("★ 部门快照「要么都有、要么都没有」与 ck_project_member_department_pair 一致")
    void 部门快照成对与库层一致() {
        String block = latestBlock("ck_project_member_department_pair");
        assertThat(block)
                .as("库层约束的两侧都必须是 IS NULL——写成 (a IS NULL) = (b IS NULL)")
                .contains("department_id IS NULL")
                .contains("department_path IS NULL");

        // 只有一个值 ⇒ 没有快照（不是「半个快照」）：半个快照会让部门子树过滤静默失效
        assertThat(DepartmentRef.of(null, "/1/5/")).isNull();
        assertThat(DepartmentRef.of(5L, null)).isNull();
        assertThat(DepartmentRef.of(5L, "  ")).isNull();
        assertThat(DepartmentRef.of(5L, "/1/5/")).isNotNull();

        // 路径必须首尾带斜杠：'/1/5' 会同时匹配 '/1/5/' 与 '/1/50/'（跨部门越权）
        assertThatThrownBy(() -> new DepartmentRef(5L, "/1/5"))
                .isInstanceOf(NexoraException.class);
        assertThat(new DepartmentRef(5L, "/1/5/").contains(5L)).isTrue();
        assertThat(new DepartmentRef(5L, "/1/5/").contains(50L)).isFalse();
    }

    // ------------------------------------------------------------ 排序序号

    @Test
    @DisplayName("排序序号 ≥ 0 与 ck_project_*_sort_order 一致（标签的同类校验只在领域层）")
    void 排序序号非负与库层一致() {
        for (String constraint :
                List.of("ck_project_milestone_sort_order", "ck_project_doc_link_sort_order")) {
            assertThat(greaterEqualInt(constraint)).as("%s 的下界", constraint).isZero();
        }

        assertThatThrownBy(() -> 里程碑(MilestoneStatus.OPEN, null, -1))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> 标签(-1)).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> 文档链接(-1)).isInstanceOf(NexoraException.class);
        assertThatCode(() -> 里程碑(MilestoneStatus.OPEN, null, 0)).doesNotThrowAnyException();

        // 标签表没有对应的库层约束：领域层的校验比库层更严，方向安全（400 而不是 500）
        assertThat(latestBlock("ck_project_label_code_format"))
                .as("标签表的 CHECK 里没有 sort_order，这是刻意的——领域层是唯一防线")
                .doesNotContain("sort_order");
    }

    // ------------------------------------------------------------ 夹具

    private static Project 项目() {
        return Project.create(
                1L,
                2L,
                new ProjectCode("NEX"),
                new ProjectName("Nexora 平台"),
                null,
                null,
                null,
                null,
                OPERATOR);
    }

    /**
     * 直接构造项目（用于制造自相矛盾的状态组合）。
     *
     * @param status     状态
     * @param archivedAt 归档时间
     * @return 项目
     */
    private static Project 项目(ProjectStatus status, Instant archivedAt) {
        Instant now = Instant.now();
        return new Project(
                null, 1L, 2L, new ProjectCode("NEX"), new ProjectName("Nexora 平台"),
                null, status, null, null, null, archivedAt,
                archivedAt == null ? null : OPERATOR, now, OPERATOR, now, OPERATOR, 0L);
    }

    private static ProjectCycle 迭代() {
        return 迭代(CycleStatus.PLANNED, null);
    }

    /**
     * 直接构造迭代（用于制造自相矛盾的状态组合）。
     *
     * @param status   状态
     * @param closedAt 关闭时间
     * @return 迭代
     */
    private static ProjectCycle 迭代(CycleStatus status, Instant closedAt) {
        Instant now = Instant.now();
        return new ProjectCycle(
                null, 1L, 2L, "Sprint 1", null, status,
                new DateRange(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 14)),
                closedAt, now, OPERATOR, now, OPERATOR);
    }

    private static ProjectMilestone 里程碑() {
        return 里程碑(MilestoneStatus.OPEN, null);
    }

    /**
     * 直接构造里程碑（用于制造自相矛盾的状态组合）。
     *
     * @param status      状态
     * @param completedAt 完成时间
     * @return 里程碑
     */
    private static ProjectMilestone 里程碑(MilestoneStatus status, Instant completedAt) {
        return 里程碑(status, completedAt, 0);
    }

    private static ProjectMilestone 里程碑(MilestoneStatus status, Instant completedAt, int sort) {
        Instant now = Instant.now();
        return new ProjectMilestone(
                null, 1L, 2L, "M1", null, status, null, completedAt, sort,
                now, OPERATOR, now, OPERATOR);
    }

    private static ProjectLabel 标签(int sort) {
        Instant now = Instant.now();
        return new ProjectLabel(
                null, 1L, 2L, new LabelCode("p0"), "P0", null, sort,
                now, OPERATOR, now, OPERATOR);
    }

    private static ProjectDocLink 文档链接(int sort) {
        Instant now = Instant.now();
        return new ProjectDocLink(
                null, 1L, 2L, "设计稿", new DocLinkUrl("https://example.com/doc"), sort,
                now, OPERATOR, now, OPERATOR);
    }

    private static ProjectMember 成员() {
        return ProjectMember.join(
                1L, 2L, 100L, "user-1", ProjectRole.OWNER, null, OPERATOR);
    }

    /**
     * 直接构造成员（用于制造自相矛盾的状态组合）。
     *
     * @param status     状态
     * @param leftAt     离开时间
     * @param leftReason 离开原因
     * @return 成员
     */
    private static ProjectMember 成员(
            MemberStatus status, Instant leftAt, MemberLeftReason leftReason) {
        Instant now = Instant.now();
        return new ProjectMember(
                null, 1L, 2L, 100L, "user-1", ProjectRole.MEMBER, status, null,
                now, leftAt, leftReason, now, OPERATOR, now, OPERATOR);
    }

    // ------------------------------------------------------------ 解析

    /**
     * 逐个探针断言「领域层判定 == 库层正则判定」。
     *
     * <p>⚠️ 只用 {@code matches()} 是<strong>因为这里的正则都自带 {@code ^...$}</strong>
     * （{@link #regexOf} 会断言这一点）。PostgreSQL 的 {@code ~} 是包含匹配，
     * 对没有结尾锚点的正则必须改用 {@code find()}，否则结论会反过来。
     *
     * @param constraintName 约束名
     * @param db             库层正则
     * @param domain         领域层判定
     * @param probes         探针（<strong>必须是已归一的输入</strong>）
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
     * 取 {@code IN (...)} 列表。
     *
     * @param constraintName 约束名
     * @return 字符串值集合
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
     * 取全部 {@code = 'XXX'} 字面量。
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
     * 取唯一的 {@code = 'XXX'} 字面量。
     *
     * @param constraintName 约束名
     * @return 字面量
     */
    private static String singleEqualsLiteral(String constraintName) {
        Set<String> values = equalsLiterals(constraintName);
        assertThat(values)
                .as("%s 里应恰好有一个状态字面量", constraintName)
                .hasSize(1);
        return values.iterator().next();
    }

    /**
     * 取 {@code ~ '正则'} 的字面量（不要求锚点）。
     *
     * @param constraintName 约束名
     * @return 正则字面量
     */
    private static String regexLiteral(String constraintName) {
        Matcher literal = REGEX_LITERAL.matcher(latestBlock(constraintName));
        assertThat(literal.find())
                .as("%s 不是「列 ~ '正则'」形态，解析器需要更新", constraintName)
                .isTrue();
        return literal.group(1);
    }

    /**
     * 取 {@code ~ '正则'} 并编译，同时断言自带锚点。
     *
     * @param constraintName 约束名
     * @return 库层正则
     */
    private static Pattern regexOf(String constraintName) {
        String regex = regexLiteral(constraintName);
        assertThat(regex)
                .as("%s 的正则必须自带锚点，否则 ~ 会变成包含匹配", constraintName)
                .startsWith("^")
                .endsWith("$");
        return Pattern.compile(regex);
    }

    /**
     * 取 {@code >= N} 的整数。
     *
     * @param constraintName 约束名
     * @return 下界
     */
    private static int greaterEqualInt(String constraintName) {
        Matcher matcher = GREATER_EQUAL_INT.matcher(latestBlock(constraintName));
        assertThat(matcher.find())
                .as("%s 里没有 >= N 形态", constraintName)
                .isTrue();
        return Integer.parseInt(matcher.group(1));
    }

    /**
     * 截取某个约束<strong>最后一次</strong>定义的语句块。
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
                ProjectEnumConsistencyTest.class.getClassLoader().getResourceAsStream(resource)) {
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

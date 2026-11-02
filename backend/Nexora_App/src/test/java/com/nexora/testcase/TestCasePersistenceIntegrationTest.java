package com.nexora.testcase;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.AbstractIntegrationTest;
import com.nexora.testcase.domain.model.SuitePath;
import com.nexora.testcase.domain.model.TestCase;
import com.nexora.testcase.domain.model.TestCaseAttachment;
import com.nexora.testcase.domain.model.TestCaseChangeLog;
import com.nexora.testcase.domain.model.TestCaseCode;
import com.nexora.testcase.domain.model.TestCaseLink;
import com.nexora.testcase.domain.model.TestCaseStatus;
import com.nexora.testcase.domain.model.TestCaseStep;
import com.nexora.testcase.domain.model.TestCaseStepList;
import com.nexora.testcase.domain.model.TestCaseVersion;
import com.nexora.testcase.domain.model.TestProject;
import com.nexora.testcase.domain.model.TestSuite;
import com.nexora.testcase.domain.model.VersionNo;
import com.nexora.testcase.domain.repository.TestCaseAttachmentRepository;
import com.nexora.testcase.domain.repository.TestCaseChangeLogRepository;
import com.nexora.testcase.domain.repository.TestCaseLinkRepository;
import com.nexora.testcase.domain.repository.TestCaseRepository;
import com.nexora.testcase.domain.repository.TestCaseStepRepository;
import com.nexora.testcase.domain.repository.TestCaseTagRepository;
import com.nexora.testcase.domain.repository.TestCaseVersionRepository;
import com.nexora.testcase.domain.repository.TestProjectRepository;
import com.nexora.testcase.domain.repository.TestSuiteRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * M09 持久化层集成测试。
 *
 * <p>验证「领域层 + 迁移脚本 + 仓储实现」三者接得上。重点覆盖
 * <strong>不报错的静默故障</strong>（{@code MEMORY.md} §2.2 的四类）：
 *
 * <table border="1">
 *   <caption>四类静默故障与对应用例</caption>
 *   <tr><th>类别</th><th>用例</th></tr>
 *   <tr><td>数据写不进</td><td>{@link #jsonb往返含引号与换行}（jsonb 列）、
 *       {@link #标签替换含去重}（复合主键）</td></tr>
 *   <tr><td>查询返回空</td><td>{@link #前缀查询返回整棵子树}（likeLeft 方向）、
 *       {@link #按需求反查用例}（部分索引）</td></tr>
 *   <tr><td>约束误拦</td><td>{@link #detachFromSuite只置空套件列}</td></tr>
 *   <tr><td>跨租户隔离</td><td>{@link #跨租户互不可见}</td></tr>
 * </table>
 *
 * <p><strong>★ 本类刻意<u>不用</u>类级 {@code @Transactional}</strong>
 * （与 M07 / M08 的持久化测试不同）：
 * 本类的用例大量断言「影响行数」与「跨语句可见性」，而这两件事在
 * 类级回滚事务 + MyBatis / 原生 {@code JdbcTemplate} 混用时<strong>会出现假失败</strong>
 * ——失败信息指向一个不存在的实现缺陷（MEMORY 记录的「集成测试的两个高频误报」之一）。
 *
 * <p>因此本类改为<strong>每条语句自动提交 + {@code @BeforeEach} 清理</strong>：
 * 数据在同一个连接上立刻可见，断言的是真实行为。
 * 代价是「用例失败时会留下数据」，但 {@code @BeforeEach} 会清掉——
 * 而「断言的东西不是真实行为」的代价更大。
 */
class TestCasePersistenceIntegrationTest extends AbstractIntegrationTest {

    /** 本类专用租户，避免与其它测试的数据互相干扰。 */
    private static final long TENANT = 9_900_001L;

    /** 另一个租户，用于跨租户隔离断言。 */
    private static final long OTHER_TENANT = 9_900_002L;

    /** M06 项目标识（{@code test_project.project_id} 刻意不建外键）。 */
    private static final long PROJECT = 99_000_001L;

    /** 另一个 M06 项目。 */
    private static final long OTHER_PROJECT = 99_000_002L;

    @Autowired
    private TestProjectRepository testProjectRepository;

    @Autowired
    private TestSuiteRepository testSuiteRepository;

    @Autowired
    private TestCaseRepository testCaseRepository;

    @Autowired
    private TestCaseStepRepository stepRepository;

    @Autowired
    private TestCaseVersionRepository versionRepository;

    @Autowired
    private TestCaseChangeLogRepository changeLogRepository;

    @Autowired
    private TestCaseTagRepository tagRepository;

    @Autowired
    private TestCaseLinkRepository linkRepository;

    @Autowired
    private TestCaseAttachmentRepository attachmentRepository;

    @Autowired
    private com.nexora.testcase.domain.service.TestCaseCodePolicy codePolicy;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void 清理本租户的测试数据() {
        // ⚠️ **删除顺序不可颠倒**（fk_test_suite_test_project 没有 ON DELETE CASCADE）：
        //    ① 用例（它的子表由 ON DELETE CASCADE 一并清理）
        //    ② 套件（子套件由 fk_test_suite_parent 级联）
        //    ③ 测试项目
        //    顺序颠倒会得到 foreign key constraint violated——
        //    而那发生在 @BeforeEach 里，表现为「整个测试类全部 ERROR」
        //    而不是一条失败，很容易被误读成「被测代码坏了」。
        //
        //    这与 TestSuiteCommandService.delete 的「两步走」是同一个约束
        //    （03-database-design.md §3.3）。
        for (long tenant : new long[] {TENANT, OTHER_TENANT}) {
            jdbcTemplate.update("DELETE FROM project.test_case WHERE tenant_id = ?", tenant);
            jdbcTemplate.update("DELETE FROM project.test_suite WHERE tenant_id = ?", tenant);
            jdbcTemplate.update("DELETE FROM project.test_project WHERE tenant_id = ?", tenant);
            // ⚠️ 表名是 testcase_seq（**没有下划线**）——与 task_seq / requirement_seq 的
            //    命名风格不同。写错它会得到 relation does not exist
            jdbcTemplate.update(
                    "DELETE FROM project.testcase_seq WHERE tenant_id = ?", tenant);
        }
        defaultTestProjectId = null;
        codeSeq = 0;
    }

    // ── 一、两步插入与聚合重建 ─────────────────────────────────────────

    @Test
    @DisplayName("套件两步插入：path 回填正确，且不留占位行")
    void 套件两步插入回填() {
        TestProject testProject = newTestProject("登录模块测试");
        TestSuite root = testSuiteRepository.insert(TestSuite.create(
                TENANT, PROJECT, testProject.id(), null, SuitePath.placeholder(), 0,
                "根套件", 10, "tester", Instant.now()));

        assertThat(root.id()).isPositive();
        assertThat(root.path().value())
                .as("第二步必须把 '/0/' 换成 '/<id>/'")
                .isEqualTo("/" + root.id() + "/");
        assertThat(root.depth()).isZero();

        // 从库里读回来必须能重建聚合——这一步会走全部不变式校验
        TestSuite loaded = testSuiteRepository.findById(TENANT, root.id()).orElseThrow();
        assertThat(loaded.path().value()).isEqualTo("/" + root.id() + "/");
        assertThat(loaded.path().depth()).isEqualTo(loaded.depth());

        TestSuite child = testSuiteRepository.insert(TestSuite.create(
                TENANT, PROJECT, testProject.id(), root.id(),
                SuitePath.placeholder(), 1, "子套件", 20, "tester", Instant.now()));
        assertThat(child.path().value())
                .as("子套件的路径 = 父路径 + 自身 id + '/'")
                .isEqualTo("/" + root.id() + "/" + child.id() + "/");

        // 第二步漏执行会留下 path = '/0/' 的行——它是**可被巡检发现**的异常
        Integer pending = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM project.test_suite WHERE tenant_id = ? AND path = '/0/'",
                Integer.class, TENANT);
        assertThat(pending).as("不应残留占位路径的行").isZero();
    }

    // ── 二、jsonb 往返（M04 事故的那一类）────────────────────────────

    @Test
    @DisplayName("jsonb 往返：快照含引号 / 换行 / 中文都能原样读回")
    void jsonb往返含引号与换行() {
        TestCase testCase = insertCase("jsonb 往返", null);
        // ⚠️ 内容刻意包含：双引号、反斜杠、换行、制表符、中文
        //    ——M04 曾因「jsonb 列用 varchar 写」导致**功能从交付起就是坏的**，
        //       而它不报错（PostgreSQL 静默拒绝）
        String snapshot = "{\"title\":\"含 \\\"引号\\\" 的标题\","
                + "\"description\":\"第一行\\n第二行\\t制表\","
                + "\"precondition\":\"账号 admin / 密码 P@ss\\\\word\","
                + "\"中文\":\"中文值\"}";

        versionRepository.append(TestCaseVersion.append(
                TENANT, testCase.id(), VersionNo.of(1), snapshot,
                "首次版本", "tester", Instant.now()));

        TestCaseVersion loaded = versionRepository
                .findByVersionNo(TENANT, testCase.id(), VersionNo.of(1))
                .orElseThrow();
        // ⚠️ **不能用字符串相等断言 jsonb**：PostgreSQL 的 jsonb 会
        //    ① 去掉键值对之间的空白、② **重排键的顺序**（它按长度 + 字节序存储）。
        //    直接比字符串会得到「expected: {"title":"..."} but was: {"title": "..."}」——
        //    那是**存储格式**的差异，不是数据丢失。
        //    正确的断言是**语义相等**：让数据库自己比两个 jsonb 值。
        Boolean sameAsJsonb = jdbcTemplate.queryForObject(
                "SELECT ?::jsonb = ?::jsonb", Boolean.class, snapshot, loaded.snapshot());
        assertThat(sameAsJsonb)
                .as("jsonb 必须原样往返（语义相等）——含引号、反斜杠、换行、制表符、中文")
                .isTrue();
        // 同时逐项确认关键内容真的在（防「两个值都被解析成了空对象」这种假绿）
        assertThat(loaded.snapshot())
                .contains("含 \\\"引号\\\" 的标题")
                .contains("第一行\\n第二行\\t制表")
                .contains("P@ss\\\\word")
                .contains("中文值");
        // 顺带断言库层真的把它当 jsonb（而不是 varchar）
        String columnType = jdbcTemplate.queryForObject(
                "SELECT data_type FROM information_schema.columns"
                        + " WHERE table_schema = 'project' AND table_name = 'test_case_version'"
                        + " AND column_name = 'snapshot'",
                String.class);
        assertThat(columnType).as("snapshot 必须是 jsonb 而不是 varchar").isEqualTo("jsonb");
    }

    @Test
    @DisplayName("jsonb 拒绝非法 JSON（库层是最后一道防线）")
    void jsonb拒绝非法内容() {
        TestCase testCase = insertCase("jsonb 非法", null);
        // 这条断言证明「库层真的在管 jsonb」——若列被建成 varchar，
        // 非法 JSON 会被接受，而缺陷要等到前端解析时才暴露
        assertThat(org.junit.jupiter.api.Assertions.assertThrows(
                RuntimeException.class,
                () -> jdbcTemplate.update(
                        "INSERT INTO project.test_case_version"
                                + " (tenant_id, test_case_id, version_no, snapshot, created_by)"
                                + " VALUES (?, ?, ?, ?::jsonb, 'tester')",
                        TENANT, testCase.id(), 99, "{这不是合法 JSON")))
                .isNotNull();
    }

    // ── 三、前缀查询（likeLeft 方向）──────────────────────────────────

    @Test
    @DisplayName("前缀查询返回整棵子树（likeLeft 方向写反会静默返回空集）")
    void 前缀查询返回整棵子树() {
        TestProject testProject = newTestProject("树测试");
        TestSuite root = testSuiteRepository.insert(TestSuite.create(
                TENANT, PROJECT, testProject.id(), null, SuitePath.placeholder(), 0,
                "根", 10, "tester", Instant.now()));
        TestSuite child = testSuiteRepository.insert(TestSuite.create(
                TENANT, PROJECT, testProject.id(), root.id(), SuitePath.placeholder(), 1,
                "子", 10, "tester", Instant.now()));
        // 相邻编号的干扰项：id 以 root.id() 为前缀但**不是**它的后代
        TestSuite sibling = testSuiteRepository.insert(TestSuite.create(
                TENANT, PROJECT, testProject.id(), null, SuitePath.placeholder(), 0,
                "干扰", 20, "tester", Instant.now()));

        List<TestSuite> subtree = testSuiteRepository.findSubtree(
                TENANT, root.path().descendantPrefix(), true);
        assertThat(subtree).extracting(TestSuite::id)
                .as("子树必须含自身与后代，且**不含**兄弟节点")
                .containsExactlyInAnyOrder(root.id(), child.id());
        assertThat(subtree).extracting(TestSuite::id).doesNotContain(sibling.id());

        assertThat(testSuiteRepository.subtreeHeight(TENANT, root.path()))
                .as("根 → 子 共 2 层，高度 = 最深后代深度 − 根深度 = 1")
                .isEqualTo(1);
    }

    @Test
    @DisplayName("⚠️ updatePathPrefix：整棵子树重写 path 与 depth，且**排除被移动节点自身**")
    void 批量重写子树路径与深度() {
        // 用例 48/49/50 的落点。这是「一次移动」里最危险的一条 SQL：
        // 前缀替换若写成 like '%/12/%'、或漏了 excludeId，会把**兄弟节点**或
        // **被移动节点自身**一起改掉 —— 而移动仍然「成功」，只是树结构被悄悄改坏。
        // 更隐蔽的是「漏了 depthDelta」：path 对了、depth 没变，读回来时
        // SuitePath.depth() 与列 depth 不一致，环检测与树深校验全部失效。
        TestProject testProject = newTestProject("移动重写");
        TestSuite r1 = 建套件(testProject, null, 0, "R1");
        TestSuite a = 建套件(testProject, r1.id(), 1, "A");
        TestSuite a1 = 建套件(testProject, a.id(), 2, "A1");
        TestSuite r2 = 建套件(testProject, null, 0, "R2");
        TestSuite b = 建套件(testProject, r2.id(), 1, "B");

        assertThat(testSuiteRepository.subtreeHeight(TENANT, a.path()))
                .as("A 有一层后代 → 高度 1（策略据此判断移动后是否超深）")
                .isEqualTo(1);

        // ⚠️ `subtreeSize` 是**另一个问题**（`09-test-plan` 用例 45 的规模上限）：
        //    高度答「会不会超树深」，节点数答「这条批量 UPDATE 要改多少行」。
        assertThat(testSuiteRepository.subtreeSize(TENANT, a.path()))
                .as("A 的子树 = A 自己 + A1 = 2（**含自己**）")
                .isEqualTo(2);
        // ⚠️ 成对锚点（这条防的是「拿 height 当 size」那种偷懒实现）：
        //    叶子的 height = 0 而 size = 1 —— 用 height 代替 size 会把
        //    「999 个节点的扁平子树」算成 0，规模上限形同虚设。
        assertThat(testSuiteRepository.subtreeHeight(TENANT, a1.path()))
                .as("叶子没有后代 ⇒ 高度 0")
                .isZero();
        assertThat(testSuiteRepository.subtreeSize(TENANT, a1.path()))
                .as("叶子仍是 1 个节点 —— 与高度 0 是**两个口径**")
                .isEqualTo(1);

        // 把 A 移到 B 下：newDepth = B.depth + 1 = 2 → delta = +1
        SuitePath newPath = SuitePath.childOf(b.path(), a.id());
        int affected = testSuiteRepository.updatePathPrefix(
                TENANT, a.path().descendantPrefix(), newPath.descendantPrefix(), 1, a.id());

        assertThat(affected).as("affectedCount = 被一并移动的后代数，只有 A1").isEqualTo(1);

        TestSuite a1After = testSuiteRepository.findById(TENANT, a1.id()).orElseThrow();
        assertThat(a1After.path().value())
                .as("后代 path 必须换成新前缀 + 自身 id")
                .isEqualTo(newPath.value() + a1.id() + "/");
        assertThat(a1After.depth()).as("depth 按 delta 重算（漏了它 path 对、depth 错）").isEqualTo(3);

        // 被移动节点自身**不参与**批量更新 —— 它由 moveTo + updateWithVersion 单独更新
        TestSuite aAfter = testSuiteRepository.findById(TENANT, a.id()).orElseThrow();
        assertThat(aAfter.path().value())
                .as("excludeId 生效：A 自己没被批量改写")
                .isEqualTo("/" + r1.id() + "/" + a.id() + "/");
        assertThat(aAfter.depth()).isEqualTo(1);

        // 旧父、新父、兄弟都不该被波及
        assertThat(testSuiteRepository.findById(TENANT, r1.id()).orElseThrow().path().value())
                .as("旧父 R1 不受影响")
                .isEqualTo("/" + r1.id() + "/");
        assertThat(testSuiteRepository.findById(TENANT, b.id()).orElseThrow().path().value())
                .as("新父 B 不受影响")
                .isEqualTo("/" + r2.id() + "/" + b.id() + "/");
    }

    /** 建一个套件（两步插入由仓储完成）。 */
    private TestSuite 建套件(TestProject testProject, Long parentId, int depth, String name) {
        return testSuiteRepository.insert(TestSuite.create(
                TENANT, PROJECT, testProject.id(), parentId, SuitePath.placeholder(), depth,
                name, 10, "tester", Instant.now()));
    }

    // ── 四、detachFromSuite（约束误拦的那一类）──────────────────────

    @Test
    @DisplayName("detachFromSuite 只置空 test_suite_id，不清空其它列")
    void detachFromSuite只置空套件列() {
        TestProject testProject = newTestProject("退回未分组");
        TestSuite suite = testSuiteRepository.insert(TestSuite.create(
                TENANT, PROJECT, testProject.id(), null, SuitePath.placeholder(), 0,
                "套件", 10, "tester", Instant.now()));
        // ⚠️ 用例的 test_project_id 必须与套件的**一致**：
        //    fk_test_case_suite 是复合外键 (test_suite_id, test_project_id)，
        //    两者不一致时插入会被拒（Key (test_suite_id, test_project_id) is not present）
        TestCase testCase = insertCase(
                TENANT, PROJECT, testProject.id(), "被摘出的用例", suite.id());
        String titleBefore = testCase.title();
        String descBefore = testCase.description();

        // ⚠️ 这条用例守的是一个**真实的实现陷阱**：
        //    updateByQuery(ignoreNulls=true) 不会把 null 放进 SET 子句
        //    （「置空」静默无效），而 ignoreNulls=false 会把**实体上所有**
        //    null 字段写成 NULL（标题、状态、描述全部被清掉）。
        //    因此这个动作**只能**用原生 SQL 表达。
        int affected = testCaseRepository.detachFromSuite(
                TENANT, suite.id(), "tester", Instant.now());
        assertThat(affected).isEqualTo(1);

        TestCase reloaded = testCaseRepository.findById(TENANT, testCase.id()).orElseThrow();
        assertThat(reloaded.testSuiteId()).as("套件关联被置空").isNull();
        assertThat(reloaded.title())
                .as("标题**不得**被清空——ignoreNulls=false 的写法会把这里变成 null")
                .isEqualTo(titleBefore);
        assertThat(reloaded.description())
                .as("描述**不得**被清空")
                .isEqualTo(descBefore);
        assertThat(reloaded.status()).isEqualTo(TestCaseStatus.DRAFT);
        assertThat(reloaded.version())
                .as("批量置空应递增乐观锁版本，否则并发的「改这条用例」会带着旧版本成功")
                .isEqualTo(1L);
    }

    // ── 五、跨租户隔离 ────────────────────────────────────────────────

    @Test
    @DisplayName("跨租户互不可见（所有读取都带 tenant_id）")
    void 跨租户互不可见() {
        TestCase mine = insertCase("我的用例", null);
        TestProject otherProject = newTestProject(OTHER_TENANT, OTHER_PROJECT, "别人的测试项目");
        TestCase theirs = insertCase(
                OTHER_TENANT, OTHER_PROJECT, otherProject.id(), "别人的用例", null);

        assertThat(testCaseRepository.findById(TENANT, theirs.id()))
                .as("按 id 直查也必须带租户——不带会读到别人的数据且不报错")
                .isEmpty();
        assertThat(testCaseRepository.findById(OTHER_TENANT, mine.id())).isEmpty();
        assertThat(testCaseRepository.findById(TENANT, mine.id())).isPresent();

        // 列表也要隔离
        assertThat(testCaseRepository.list(query(TENANT, PROJECT, 1, 100)).items())
                .extracting(TestCase::id).containsExactly(mine.id());
        assertThat(testCaseRepository.list(query(OTHER_TENANT, OTHER_PROJECT, 1, 100)).items())
                .extracting(TestCase::id).containsExactly(theirs.id());
    }

    // ── 六、乐观锁 ────────────────────────────────────────────────────

    @Test
    @DisplayName("乐观锁：版本匹配才更新，且版本自增 1")
    void 乐观锁() {
        TestCase testCase = insertCase("乐观锁", null);
        assertThat(testCase.version()).isZero();

        // 第一次更新：期望版本 0 → 成功，库里的版本变成 1
        TestCase loaded = testCaseRepository.findById(TENANT, testCase.id()).orElseThrow();
        loaded.updateBasicInfo(
                new com.nexora.testcase.domain.model.TestCaseEditor(
                        Set.of(com.nexora.testcase.domain.model.TestCaseEditor.FIELD_TITLE),
                        "改过的标题", null, null, null, null, null),
                "tester", Instant.now());
        assertThat(testCaseRepository.updateWithVersion(loaded)).isPresent();
        assertThat(testCaseRepository.findById(TENANT, testCase.id()).orElseThrow().version())
                .isEqualTo(1L);

        // 第二次：拿一份**副本**（版本 1），然后让库里的版本**背着手涨到 6**，
        // 再用手上那份（还是版本 1）去更新 → 0 行。
        // ⚠️ 关键：**涨完之后不能重新读**——那会拿到最新版本，
        //    于是「过期副本」这个前提就不成立了，测试会变成「乐观锁不生效」的假绿
        TestCase stale = testCaseRepository.findById(TENANT, testCase.id()).orElseThrow();
        assertThat(stale.version()).as("副本手上的版本").isEqualTo(1L);
        jdbcTemplate.update("UPDATE project.test_case SET version = 6 WHERE id = ?", stale.id());
        assertThat(testCaseRepository.findById(TENANT, testCase.id()).orElseThrow().version())
                .as("确认库里的版本确实被涨到了 6")
                .isEqualTo(6L);
        stale.updateBasicInfo(
                new com.nexora.testcase.domain.model.TestCaseEditor(
                        Set.of(com.nexora.testcase.domain.model.TestCaseEditor.FIELD_TITLE),
                        "又一次", null, null, null, null, null),
                "tester", Instant.now());
        assertThat(testCaseRepository.updateWithVersion(stale))
                .as("手上是版本 1、库里是版本 6 —— 必须返回 empty，"
                        + "调用方据此抛 409，而不是静默覆盖别人的修改")
                .isEmpty();
    }

    // ── 七、步骤整体替换 ──────────────────────────────────────────────

    @Test
    @DisplayName("步骤整体替换：序号连续、按 stepNo 读回、旧步骤被清掉")
    void 步骤整体替换() {
        TestCase testCase = insertCase("步骤替换", null);
        TestCaseStepList first = TestCaseStepList.of(List.of(
                TestCaseStep.of(1, "打开登录页", null, "显示登录表单"),
                TestCaseStep.of(2, "输入错误密码", "wrong-pwd", "提示密码错误")));
        stepRepository.replaceAll(TENANT, testCase.id(), first);
        assertThat(stepRepository.countByTestCase(TENANT, testCase.id())).isEqualTo(2);

        TestCase loaded = testCaseRepository.findById(TENANT, testCase.id()).orElseThrow();
        assertThat(loaded.steps().steps()).extracting(s -> s.stepNo().value())
                .as("仓储必须**装配步骤**——不装配会让 canActivate() 恒为 false，"
                        + "而返回的聚合看起来完全合法")
                .containsExactly(1, 2);

        // 换成 1 步：旧的 2 步必须被清掉（不是追加）
        TestCaseStepList second = TestCaseStepList.of(
                List.of(TestCaseStep.of(1, "只有一步", null, "完成")));
        stepRepository.replaceAll(TENANT, testCase.id(), second);
        assertThat(stepRepository.countByTestCase(TENANT, testCase.id()))
                .as("整组替换：旧步骤必须被删除，否则会变成追加")
                .isEqualTo(1);

        Map<Long, Integer> counts = stepRepository.countByTestCases(
                TENANT, List.of(testCase.id()));
        assertThat(counts).containsEntry(testCase.id(), 1);
    }

    // ── 八、标签（复合主键 + 去重）──────────────────────────────────

    @Test
    @DisplayName("标签替换：去重后写入，重复的 labelId 不会撞复合主键")
    void 标签替换含去重() {
        TestCase testCase = insertCase("标签", null);
        int written = tagRepository.replaceAll(TENANT, testCase.id(), List.of(11L, 12L, 11L));
        assertThat(written)
                .as("重复的 labelId 必须被去重——否则 (test_case_id, label_id) 复合主键冲突，"
                        + "而用户看到的是「保存失败」这种没有信息量的错误")
                .isEqualTo(2);
        assertThat(tagRepository.findLabelIds(TENANT, testCase.id()))
                .containsExactlyInAnyOrder(11L, 12L);

        // 空集合 = 清空（**不是**「没有变化」）
        tagRepository.replaceAll(TENANT, testCase.id(), List.of());
        assertThat(tagRepository.findLabelIds(TENANT, testCase.id()))
                .as("空集合必须真的清空——把它当成「没有变化」跳过会让用户删不掉标签且不报错")
                .isEmpty();
    }

    // ── 九、变更记录只追加 ───────────────────────────────────────────

    @Test
    @DisplayName("变更记录只追加：appendAll 按序写入且可倒序读回")
    void 变更记录只追加() {
        TestCase testCase = insertCase("变更记录", null);
        changeLogRepository.appendAll(List.of(
                TestCaseChangeLog.append(TENANT, testCase.id(),
                        com.nexora.testcase.domain.model.ChangeType.CREATED,
                        null, null, null, "tester", Instant.parse("2026-09-30T01:00:00Z")),
                TestCaseChangeLog.append(TENANT, testCase.id(),
                        com.nexora.testcase.domain.model.ChangeType.UPDATED,
                        "title", "旧", "新", "tester", Instant.parse("2026-09-30T02:00:00Z"))));

        var page = changeLogRepository.listByTestCase(TENANT, testCase.id(), 1, 20);
        assertThat(page.total()).isEqualTo(2);
        assertThat(page.items()).extracting(TestCaseChangeLog::changeType)
                .as("按 created_at 倒序：最新的在前")
                .containsExactly(
                        com.nexora.testcase.domain.model.ChangeType.UPDATED,
                        com.nexora.testcase.domain.model.ChangeType.CREATED);
    }

    // ── 十、附件与链接 ───────────────────────────────────────────────

    @Test
    @DisplayName("附件登记：storageKey 为空且状态 PENDING（本阶段只登记元数据）")
    void 附件登记() {
        TestCase testCase = insertCase("附件", null);
        TestCaseAttachment saved = attachmentRepository.insert(TestCaseAttachment.register(
                TENANT, testCase.id(), "登录截图.png", 2048, "image/png",
                "tester", Instant.now()));
        assertThat(saved.id()).isPositive();
        assertThat(saved.storageKey()).as("本阶段不上传，storageKey 应为空").isNull();
        assertThat(saved.uploadStatus().name()).isEqualTo("PENDING");

        TestCaseAttachment loaded =
                attachmentRepository.findById(TENANT, saved.id()).orElseThrow();
        assertThat(loaded.fileName()).isEqualTo("登录截图.png");
        assertThat(loaded.fileSize()).isEqualTo(2048);
        assertThat(attachmentRepository.countByTestCase(TENANT, testCase.id())).isEqualTo(1);
    }

    @Test
    @DisplayName("外部链接：整体替换（先删后插）")
    void 外部链接整体替换() {
        TestCase testCase = insertCase("链接", null);
        linkRepository.insert(TestCaseLink.create(
                TENANT, testCase.id(), "设计稿", "https://example.com/design",
                10, "tester", Instant.now()));
        linkRepository.insert(TestCaseLink.create(
                TENANT, testCase.id(), "脑图", "HTTPS://EXAMPLE.COM/MINDMAP",
                20, "tester", Instant.now()));

        assertThat(linkRepository.countByTestCase(TENANT, testCase.id())).isEqualTo(2);
        assertThat(linkRepository.listByTestCase(TENANT, testCase.id()))
                .extracting(TestCaseLink::sortOrder)
                .as("按 sortOrder 升序")
                .containsExactly(10, 20);
        assertThat(linkRepository.listByTestCase(TENANT, testCase.id()).get(1).url())
                .as("**scheme 段**被归一化为小写（RFC 3986：scheme 不区分大小写，"
                        + "而库层的 ck_test_case_link_url_scheme 的 ~ 区分大小写）。"
                        + "⚠️ host 与 path **刻意不动**——path 在 RFC 3986 里是"
                        + "**大小写敏感**的，把它一并小写会改变资源标识")
                .isEqualTo("https://EXAMPLE.COM/MINDMAP");

        linkRepository.deleteByTestCase(TENANT, testCase.id());
        assertThat(linkRepository.countByTestCase(TENANT, testCase.id())).isZero();
    }

    // ── 十一、库层约束（最后一道防线）──────────────────────────────

    @Test
    @DisplayName("库层 CHECK 拒绝非法枚举值（绕过领域层也写不进去）")
    void 库层拒绝非法枚举() {
        TestCase testCase = insertCase("库层约束", null);
        // ⚠️ **先确认这条 UPDATE 真的会命中一行**：
        //    PostgreSQL 只对**匹配 WHERE 的行**求值 CHECK 约束——
        //    命中 0 行时约束根本不会被求值，于是「断言抛异常」的用例会**静默通过**。
        //    而 0 行最常见的成因是「插入没有回填主键」（id 为 null）。
        //    加这一条断言，缺陷会在**它自己的位置**暴露，而不是伪装成「约束没生效」。
        Long id = testCase.id();
        assertThat(id)
                .as("插入必须回填主键——id 为 null 会让下面的 UPDATE 命中 0 行，"
                        + "而 0 行时 CHECK 不求值，本用例会静默通过")
                .isNotNull();
        assertThat(jdbcTemplate.update(
                "UPDATE project.test_case SET status = 'DRAFT' WHERE id = ?", id))
                .as("用合法值先确认 id 命中一行")
                .isEqualTo(1);

        assertThat(org.junit.jupiter.api.Assertions.assertThrows(
                RuntimeException.class,
                () -> jdbcTemplate.update(
                        "UPDATE project.test_case SET status = 'NOT_A_STATUS' WHERE id = ?",
                        id)))
                .as("ck_test_case_status 必须拦住它——领域层是第一道防线，库层是最后一道。"
                        + "若这里不抛，说明库层约束缺失，而领域层被绕过时数据就坏了")
                .isNotNull();
    }

    @Test
    @DisplayName("唯一约束：同租户内 code 不可重复")
    void 唯一约束() {
        TestProject testProject = newTestProject("唯一约束");
        TestCase first = insertCaseWithCode(testProject.id(), "TC990001", "第一个");
        assertThat(first.id()).isNotNull();
        // ⚠️ 必须用**同一个** code 再插一次。用 nextCode() 递增出来的编码
        //    永远不会重复，于是这条测试会变成「唯一约束存在吗」的假绿
        assertThat(org.junit.jupiter.api.Assertions.assertThrows(
                RuntimeException.class,
                () -> insertCaseWithCode(testProject.id(), "TC990001", "第二个")))
                .as("uk_test_case_code 必须拦住它——应用层的 existsByCode 只为给出可读的 409，"
                        + "并发下「先查后插」会漏")
                .isNotNull();
        // 不同编码可以插入（确认拒绝的是重复而不是「插入本身被拒」）
        assertThat(insertCaseWithCode(testProject.id(), "TC990002", "第三个").id()).isNotNull();
    }

    // ── 十二、按需求 / 任务反查（部分索引）──────────────────────────

    @Test
    @DisplayName("按需求反查用例（M13 覆盖率报表的取数路径）")
    void 按需求反查用例() {
        TestCase first = insertCase("覆盖 R1 的用例一", null);
        TestCase second = insertCase("覆盖 R1 的用例二", null);
        insertCase("无关用例", null);
        first.linkRequirement(777L, "tester", Instant.now());
        second.linkRequirement(777L, "tester", Instant.now());
        testCaseRepository.updateWithVersion(first);
        testCaseRepository.updateWithVersion(second);

        assertThat(testCaseRepository.countByRequirement(TENANT, 777L))
                .as("M13 覆盖率报表的分子取数路径，必须走 idx_test_case_by_requirement")
                .isEqualTo(2);
        assertThat(testCaseRepository.findByRequirement(TENANT, 777L, 50))
                .extracting(TestCase::id)
                .containsExactlyInAnyOrder(first.id(), second.id());
        assertThat(testCaseRepository.countByRequirement(TENANT, 888L)).isZero();
    }

    // ── 十三、编码生成（无其它测试覆盖这条路径）────────────────────

    @Test
    @DisplayName("编码生成：从 1 开始、逐次递增、租户间独立、不跳号")
    void 编码生成() {
        // ⚠️ 这条路径此前**没有任何测试覆盖**——而它是「创建用例」的必经之路
        //    （TestCaseCommandService.create 的第一行就是 codePolicy.next(tenantId)）。
        //    它的实现是 INSERT ... ON CONFLICT DO UPDATE ... RETURNING，
        //    写错表名或列名会让**每一次创建用例都失败**，而编译与启动都不报错。
        assertThat(codePolicy.next(TENANT).value())
                .as("首次创建自动建立计数行，序号从 1 开始")
                .isEqualTo("TC000001");
        assertThat(codePolicy.next(TENANT).value()).isEqualTo("TC000002");
        assertThat(codePolicy.next(TENANT).value()).isEqualTo("TC000003");
        assertThat(codePolicy.next(OTHER_TENANT).value())
                .as("租户间独立——共用计数器会让不同租户的编码互相跳号")
                .isEqualTo("TC000001");
        assertThat(codePolicy.next(TENANT).value())
                .as("不跳号：别的租户取号不影响本租户的连续递增")
                .isEqualTo("TC000004");

        // 库层真的落了一条计数行（而不是每次都从内存里算）。
        // ⚠️ 语义是「**最后发出的号**」而不是「下一个待发号」：
        //    SQL 是 INSERT ... VALUES (?, 1) ON CONFLICT DO UPDATE SET next_seq = next_seq + 1
        //    RETURNING next_seq —— 首次调用走 INSERT 分支并返回 1，
        //    因此发了 4 个号之后 next_seq = 4
        Long nextSeq = jdbcTemplate.queryForObject(
                "SELECT next_seq FROM project.testcase_seq WHERE tenant_id = ?",
                Long.class, TENANT);
        assertThat(nextSeq).as("next_seq 记录的是最后发出的号").isEqualTo(4L);
    }

    // ── 辅助方法 ─────────────────────────────────────────────────────

    /** 本类默认测试项目（懒建：只有真的需要时才插一行）。 */
    private Long defaultTestProjectId;

    /** 编码序号（每个用例重置，避免与清理逻辑耦合）。 */
    private int codeSeq;

    private TestProject newTestProject(String name) {
        return newTestProject(TENANT, PROJECT, name);
    }

    private TestProject newTestProject(long tenantId, long projectId, String name) {
        return testProjectRepository.insert(TestProject.create(
                tenantId, projectId, name, null, "tester", Instant.now()));
    }

    /**
     * 插一条用例（使用本类默认的测试项目，必要时懒建它）。
     *
     * @param title   标题
     * @param suiteId 套件标识，可为 {@code null}
     * @return 用例
     */
    private TestCase insertCase(String title, Long suiteId) {
        if (defaultTestProjectId == null) {
            defaultTestProjectId = newTestProject("默认测试项目").id();
        }
        return insertCase(TENANT, PROJECT, defaultTestProjectId, title, suiteId);
    }

    private TestCase insertCase(
            long tenantId, long projectId, long testProjectId, String title, Long suiteId) {
        return insertCaseWithCode(tenantId, projectId, testProjectId, nextCode(), title, suiteId);
    }

    /**
     * 用**指定编码**插一条用例（唯一约束的用例需要它）。
     *
     * @param testProjectId 测试项目标识
     * @param code          用例编码
     * @param title         标题
     * @return 用例
     */
    private TestCase insertCaseWithCode(long testProjectId, String code, String title) {
        return insertCaseWithCode(TENANT, PROJECT, testProjectId, code, title, null);
    }

    private TestCase insertCaseWithCode(
            long tenantId, long projectId, long testProjectId, String code, String title,
            Long suiteId) {
        return testCaseRepository.insert(TestCase.create(
                tenantId, projectId, testProjectId, suiteId,
                new TestCaseCode(code),
                title, "描述：" + title, "前置条件", "预期结果", "P0",
                "tester", Instant.now()));
    }

    private String nextCode() {
        return String.format("TC%06d", ++codeSeq);
    }

    private TestCaseRepository.TestCaseQuery query(
            long tenantId, long projectId, int page, int pageSize) {
        return new TestCaseRepository.TestCaseQuery(
                tenantId, projectId, null, null, false, null, null,
                false, List.of(projectId), page, pageSize);
    }
}

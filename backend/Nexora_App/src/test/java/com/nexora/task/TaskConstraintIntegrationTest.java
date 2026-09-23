package com.nexora.task;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.AbstractIntegrationTest;
import com.nexora.task.domain.model.AsRole;
import com.nexora.task.domain.model.ChangeType;
import com.nexora.task.domain.model.TaskStatus;
import com.nexora.task.domain.model.TaskType;
import com.nexora.task.domain.model.UploadStatus;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * M08 库层约束集成测试：验证 {@code V800}–{@code V802} 的 CHECK / UNIQUE 真的在拦。
 *
 * <p><strong>为什么这些约束值得单独测</strong>：领域层与库层是<strong>两道防线</strong>
 * （库层是兜底）。领域层被绕过时（运维直连库、未来某个写路径忘了调领域方法），
 * 库层必须拦住——而「约束写错了」这件事<strong>不会让任何构建失败</strong>，
 * 只会让非法数据静默落库，等到报表口径对不上时才发现。
 *
 * <p><strong>本类整体退出外层事务</strong>（{@code NOT_SUPPORTED}）：
 * 每个断言都会制造一次<strong>失败的语句</strong>，在同一个事务里执行后续语句会
 * 全部报「当前事务已被中止」。退出事务后每条语句各自提交 / 回滚，
 * 断言之间互不影响；代价是数据不自动回滚，因此 {@link BeforeEach} 必须清理。
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class TaskConstraintIntegrationTest extends AbstractIntegrationTest {

    private static final long TENANT = 9_850_001L;

    private static final long PROJECT = 98_500_001L;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void 清理() {
        jdbcTemplate.update("DELETE FROM project.task WHERE tenant_id = ?", TENANT);
    }

    // ── 树结构约束 ───────────────────────────────────────────────────

    @Test
    @DisplayName("ck_task_depth_parent：parent_id 与 depth 必须双向蕴含")
    void 深度与父必须一致() {
        // 先造一个真实的父，避免断言被 fk_task_parent 抢先触发
        // （否则测试会「因为另一个约束失败」而通过——一个假阳性）
        long parentId = insertAndReturnId("TASK900000");
        // 有父却 depth = 0
        assertThatThrownBy(() -> insertTask(
                "TASK900001", parentId, 0, "TODO", "TASK", null, "/1/"))
                .isInstanceOf(DataIntegrityViolationException.class);
        // 无父却 depth = 1
        assertThatThrownBy(() -> insertTask(
                "TASK900002", null, 1, "TODO", "TASK", null, "/1/"))
                .isInstanceOf(DataIntegrityViolationException.class);
        // 一致时通过
        assertThat(insertTask("TASK900003", null, 0, "TODO", "TASK", null, "/1/"))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("ck_task_depth_range：树深上限为 2")
    void 树深上限() {
        long parentId = insertAndReturnId("TASK900011");
        assertThatThrownBy(() -> insertTask(
                "TASK900010", parentId, 3, "TODO", "TASK", null, "/1/2/3/4/"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("ck_task_self_parent：父不能是自身")
    void 父不能是自身() {
        // 直接插 parent_id = id 会先撞 fk_task_parent（父行还不存在），
        // 因此先插一行合法的根，再 UPDATE 成「自己是自己的父」
        long id = insertAndReturnId("TASK900020");
        assertThatThrownBy(() -> jdbcTemplate.update(
                "UPDATE project.task SET parent_id = id, depth = 1 WHERE id = ?", id))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("ck_task_path_format：路径必须首尾带斜杠，但允许占位值 /0/")
    void 路径格式() {
        // 用「合法编码 + 非法路径」的组合，避免断言被 ck_task_code_format 抢先触发
        String[][] cases = {
            {"TASK900200", "1/2/"},
            {"TASK900201", "/1/2"},
            {"TASK900202", "/a/1/"},
            {"TASK900203", "//1/"},
        };
        for (String[] row : cases) {
            assertThatThrownBy(() -> insertTask(
                    row[0], null, 0, "TODO", "TASK", null, row[1]))
                    .as("非法路径应被库层拒绝：%s", row[1])
                    .isInstanceOf(DataIntegrityViolationException.class);
        }
        // ★ 占位值 /0/ 必须**被允许**：它是两步插入的中间态。
        //   若库层拒绝它，创建任务的第一步就会失败
        assertThat(insertTask("TASK900030", null, 0, "TODO", "TASK", null, "/0/"))
                .as("占位路径 /0/ 是合法的中间态").isEqualTo(1);
    }

    // ── 取值约束 ────────────────────────────────────────────────────

    @Test
    @DisplayName("ck_task_status / ck_task_type：非法枚举名被拒")
    void 非法枚举名被拒() {
        assertThatThrownBy(() -> insertTask(
                "TASK900040", null, 0, "ARCHIVED", "TASK", null, "/1/"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insertTask(
                "TASK900041", null, 0, "TODO", "EPIC", null, "/1/"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("ck_task_verified_only_for_bug：非 Bug 不能进 VERIFIED / REOPENED")
    void 只有缺陷可验证() {
        // 若漏掉这条，一个 TASK 可以进入 VERIFIED，而
        // 「VERIFIED ⇒ 有 verified_by」的 CHECK 仍成立 → 没有任何一层会报错
        assertThatThrownBy(() -> insertTask(
                "TASK900050", null, 0, "VERIFIED", "TASK", Instant.now(), "/1/"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insertTask(
                "TASK900051", null, 0, "REOPENED", "TASK", null, "/1/"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("ck_task_completed_consistency：DONE/VERIFIED 必须有 completed_at")
    void 完成必须有完成时间() {
        assertThatThrownBy(() -> insertTask(
                "TASK900060", null, 0, "DONE", "TASK", null, "/1/"))
                .isInstanceOf(DataIntegrityViolationException.class);
        // 反过来：非完成态不能有 completed_at
        assertThatThrownBy(() -> insertTask(
                "TASK900061", null, 0, "TODO", "TASK", Instant.now(), "/1/"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(insertTask("TASK900062", null, 0, "DONE", "TASK", Instant.now(), "/1/"))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("ck_task_cancelled_consistency / _reason：取消必须有时间与理由")
    void 取消必须有时间与理由() {
        // 取消但没有 cancelled_at
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO project.task (tenant_id, project_id, code, title, task_type,"
                        + " status, path, depth, cancelled_reason, version, created_at, updated_at)"
                        + " VALUES (?, ?, 'TASK900070', '标题', 'TASK', 'CANCELLED', '/1/', 0,"
                        + " '理由', 0, now(), now())",
                TENANT, PROJECT))
                .isInstanceOf(DataIntegrityViolationException.class);
        // 有时间但没有理由（理由为空白也算没有）
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO project.task (tenant_id, project_id, code, title, task_type,"
                        + " status, path, depth, cancelled_at, cancelled_reason, version,"
                        + " created_at, updated_at)"
                        + " VALUES (?, ?, 'TASK900071', '标题', 'TASK', 'CANCELLED', '/1/', 0,"
                        + " now(), '   ', 0, now(), now())",
                TENANT, PROJECT))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("ck_task_title_not_blank：标题不能是空白")
    void 标题不能空白() {
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO project.task (tenant_id, project_id, code, title, task_type,"
                        + " status, path, depth, version, created_at, updated_at)"
                        + " VALUES (?, ?, 'TASK900080', '   ', 'TASK', 'TODO', '/1/', 0, 0,"
                        + " now(), now())",
                TENANT, PROJECT))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("uk_task_code：同租户内编码唯一")
    void 编码租户内唯一() {
        assertThat(insertTask("TASK900090", null, 0, "TODO", "TASK", null, "/1/")).isEqualTo(1);
        assertThatThrownBy(() -> insertTask("TASK900090", null, 0, "TODO", "TASK", null, "/2/"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    // ── 协作表的约束 ─────────────────────────────────────────────────

    @Test
    @DisplayName("ck_task_work_log_hours：单条工时必须在 (0, 24]")
    void 工时上限() {
        long taskId = insertAndReturnId("TASK900100");
        assertThatThrownBy(() -> insertWorkLog(taskId, "0"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insertWorkLog(taskId, "24.01"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(insertWorkLog(taskId, "24")).as("24 是闭区间上界").isEqualTo(1);
    }

    @Test
    @DisplayName("ck_task_change_log_field：FIELD 必须有 field_name，其它类型必须没有")
    void 变更记录字段名双向蕴含() {
        long taskId = insertAndReturnId("TASK900110");
        // FIELD 但没有 field_name
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO project.task_change_log (tenant_id, task_id, change_type,"
                        + " operator_id, as_role, changed_at)"
                        + " VALUES (?, ?, 'FIELD', 'system', 'MEMBER', now())",
                TENANT, taskId))
                .isInstanceOf(DataIntegrityViolationException.class);
        // STATUS 却带了 field_name
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO project.task_change_log (tenant_id, task_id, change_type,"
                        + " field_name, operator_id, as_role, changed_at)"
                        + " VALUES (?, ?, 'STATUS', 'status', 'system', 'MEMBER', now())",
                TENANT, taskId))
                .isInstanceOf(DataIntegrityViolationException.class);
        // ck_task_change_log_as_role：非法身份名被拒
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO project.task_change_log (tenant_id, task_id, change_type,"
                        + " field_name, operator_id, as_role, changed_at)"
                        + " VALUES (?, ?, 'FIELD', 'title', 'system', 'NONE', now())",
                TENANT, taskId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("ck_task_comment_deleted_consistency：软删除的两个字段同生共死")
    void 评论软删除一致性() {
        long taskId = insertAndReturnId("TASK900120");
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO project.task_comment (tenant_id, task_id, content, deleted_at)"
                        + " VALUES (?, ?, '内容', now())",
                TENANT, taskId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("ck_task_attachment_size / _key_format：大小上限与「键不是 URL」")
    void 附件约束() {
        long taskId = insertAndReturnId("TASK900130");
        // 超过 100MB 的库层绝对上限
        assertThatThrownBy(() -> insertAttachment(taskId, 104857601L,
                "tenant/1/a.pdf"))
                .isInstanceOf(DataIntegrityViolationException.class);
        // storage_key 含 ':'（即可能是一个带签名的 URL → 凭据持久化）
        assertThatThrownBy(() -> insertAttachment(taskId, 1024L,
                "https://oss.example.com/a.pdf?sig=x"))
                .isInstanceOf(DataIntegrityViolationException.class);
        // 含 '..' 的键
        assertThatThrownBy(() -> insertAttachment(taskId, 1024L, "tenant/../a.pdf"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(insertAttachment(taskId, 1024L, "tenant/1/a.pdf")).isEqualTo(1);
    }

    @Test
    @DisplayName("外键：子表随任务物理删除级联清理")
    void 级联删除() {
        long taskId = insertAndReturnId("TASK900140");
        insertWorkLog(taskId, "1");
        jdbcTemplate.update(
                "INSERT INTO project.task_requirement_link (tenant_id, task_id, requirement_id)"
                        + " VALUES (?, ?, 1)", TENANT, taskId);
        jdbcTemplate.update(
                "INSERT INTO project.task_label (tenant_id, task_id, label_id)"
                        + " VALUES (?, ?, 1)", TENANT, taskId);

        jdbcTemplate.update("DELETE FROM project.task WHERE id = ?", taskId);
        assertThat(countRows("project.task_work_log", taskId)).isZero();
        assertThat(countRows("project.task_requirement_link", taskId)).isZero();
        assertThat(countRows("project.task_label", taskId)).isZero();
    }

    // ── 枚举取值集合 == 库层 CHECK（09-test-plan.md §3.5）─────────────────

    @Test
    @DisplayName("枚举取值集合与库层 CHECK 的 IN 列表逐字一致")
    void 枚举与库层约束一致() {
        assertConstraintCovers("ck_task_status", TaskStatus.values());
        assertConstraintCovers("ck_task_type", TaskType.values());
        assertConstraintCovers("ck_task_change_log_type", ChangeType.values());
        assertConstraintCovers("ck_task_change_log_as_role", AsRole.values());
        assertConstraintCovers("ck_task_attachment_status", UploadStatus.values());
    }

    /**
     * 断言某个 CHECK 约束的定义覆盖了给定枚举的<strong>全部</strong>取值。
     *
     * <p>这是 {@code 09-test-plan.md} §3.5 要求的「枚举与库层约束一致」的可执行化：
     * 枚举加一个值而库层 CHECK 没同步时，写入会在运行期以「约束违反」失败——
     * 那是一个<strong>只在特定路径上出现</strong>的失败；这条断言让它在构建期就暴露。
     *
     * @param constraintName 约束名（{@code pg_constraint.conname}）
     * @param values         枚举取值
     */
    private <E extends Enum<E>> void assertConstraintCovers(
            String constraintName, E[] values) {
        // conname 在库内不保证全局唯一，因此取列表并断言「恰好一条」——
        // 这同时也防住了「约束名撞车」这种静默问题
        List<String> definitions = jdbcTemplate.queryForList(
                "SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conname = ?",
                String.class, constraintName);
        assertThat(definitions).as("约束 %s 应唯一存在", constraintName).hasSize(1);
        String definition = definitions.get(0);
        for (E value : values) {
            assertThat(definition)
                    .as("库层约束 %s 应包含枚举值 %s", constraintName, value.name())
                    .contains("'" + value.name() + "'");
        }
    }

    // ── 辅助 ─────────────────────────────────────────────────────────

    /**
     * 插入一行任务（用于触发约束）。
     *
     * <p><strong>{@code completedAt} 必须用 {@link Timestamp} 而不是 {@code Instant}</strong>：
     * pgjdbc 的 {@code setObject(int, Object)} <strong>无法推断 {@code java.time.Instant}
     * 的 SQL 类型</strong>（报「无法推测实例 java.time.Instant 的 SQL 类型」），
     * Spring 把它翻译成 {@code BadSqlGrammarException}——看起来像 SQL 写错了。
     * 生产代码走 MyBatis（它有 {@code Instant} 的 TypeHandler），不受影响；
     * 只有裸 {@code JdbcTemplate} 调用需要注意这一点。
     *
     * @param code        任务编码
     * @param parentId    父任务；{@code null} 为根
     * @param depth       深度
     * @param status      状态
     * @param taskType    类型
     * @param completedAt 完成时间；{@code null} 表示无
     * @param path        物化路径
     * @return 影响行数
     */
    private int insertTask(
            String code, Long parentId, int depth, String status, String taskType,
            Instant completedAt, String path) {
        return jdbcTemplate.update(
                "INSERT INTO project.task (tenant_id, project_id, code, title, task_type,"
                        + " status, parent_id, depth, path, completed_at, version,"
                        + " created_at, updated_at)"
                        + " VALUES (?, ?, ?, '约束验证', ?, ?, ?, ?, ?, ?, 0, now(), now())",
                TENANT, PROJECT, code, taskType, status, parentId, depth, path,
                completedAt == null ? null : Timestamp.from(completedAt));
    }

    private long insertAndReturnId(String code) {
        Long id = jdbcTemplate.queryForObject(
                "INSERT INTO project.task (tenant_id, project_id, code, title, task_type,"
                        + " status, path, depth, version, created_at, updated_at)"
                        + " VALUES (?, ?, ?, '约束验证', 'TASK', 'TODO', '/1/', 0, 0, now(), now())"
                        + " RETURNING id",
                Long.class, TENANT, PROJECT, code);
        assertThat(id).isNotNull();
        return id;
    }

    private int insertWorkLog(long taskId, String hours) {
        return jdbcTemplate.update(
                "INSERT INTO project.task_work_log (tenant_id, task_id, employee_id,"
                        + " work_date, hours, version, created_at, updated_at)"
                        + " VALUES (?, ?, 1, CURRENT_DATE, " + hours + ", 0, now(), now())",
                TENANT, taskId);
    }

    private int insertAttachment(long taskId, long fileSize, String storageKey) {
        return jdbcTemplate.update(
                "INSERT INTO project.task_attachment (tenant_id, task_id, file_name,"
                        + " file_size, storage_key, upload_status, created_at, updated_at)"
                        + " VALUES (?, ?, 'a.pdf', ?, ?, 'PENDING', now(), now())",
                TENANT, taskId, fileSize, storageKey);
    }

    private int countRows(String table, long taskId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM " + table + " WHERE task_id = ?", Integer.class, taskId);
        return count == null ? 0 : count;
    }
}

package com.nexora.task;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.AbstractIntegrationTest;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.task.domain.TaskErrorCode;
import com.nexora.task.domain.model.AsRole;
import com.nexora.task.domain.model.AttachmentFileName;
import com.nexora.task.domain.model.ChangeSet;
import com.nexora.task.domain.model.ChangeType;
import com.nexora.task.domain.model.CommentContent;
import com.nexora.task.domain.model.ReplaceResult;
import com.nexora.task.domain.model.StorageKey;
import com.nexora.task.domain.model.Task;
import com.nexora.task.domain.model.TaskAttachment;
import com.nexora.task.domain.model.TaskChangeLog;
import com.nexora.task.domain.model.TaskCode;
import com.nexora.task.domain.model.TaskComment;
import com.nexora.task.domain.model.TaskEditor;
import com.nexora.task.domain.model.TaskMutation;
import com.nexora.task.domain.model.TaskPath;
import com.nexora.task.domain.model.TaskPriority;
import com.nexora.task.domain.model.TaskQuery;
import com.nexora.task.domain.model.TaskReason;
import com.nexora.task.domain.model.TaskStatus;
import com.nexora.task.domain.model.TaskTitle;
import com.nexora.task.domain.model.TaskType;
import com.nexora.task.domain.model.TaskVisibility;
import com.nexora.task.domain.model.TaskWorkLog;
import com.nexora.task.domain.model.UploadStatus;
import com.nexora.task.domain.model.WorkHours;
import com.nexora.task.domain.repository.TaskAttachmentRepository;
import com.nexora.task.domain.repository.TaskChangeLogRepository;
import com.nexora.task.domain.repository.TaskCodeGenerator;
import com.nexora.task.domain.repository.TaskCommentRepository;
import com.nexora.task.domain.repository.TaskLabelRepository;
import com.nexora.task.domain.repository.TaskRepository;
import com.nexora.task.domain.repository.TaskRequirementLinkRepository;
import com.nexora.task.domain.repository.TaskWorkLogRepository;
import com.nexora.task.domain.service.TaskCodePolicy;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * M08 持久化层集成测试。
 *
 * <p>验证「领域层 + 迁移脚本 + 仓储实现」三者接得上：两步插入回填、
 * 前缀替换、枚举 / 数值列往返、乐观锁的 null 清空、跨租户隔离、可见性过滤、
 * 软删除、计数查询不带 {@code ORDER BY}。
 *
 * <p><strong>★ 类级 {@code @Transactional} 的陷阱</strong>（本项目已踩过）：
 * 凡是要断言「影响行数」或依赖原生 {@code JdbcTemplate} 与 MyBatis 混用的用例，
 * 都要显式加 {@code @Transactional(propagation = NOT_SUPPORTED)} 退出外层事务；
 * 否则失败信息会指向一个不存在的实现缺陷（M07 的
 * {@code RequirementPersistenceIntegrationTest#前缀替换影响子树} 留了完整记录）。
 */
@Transactional
class TaskPersistenceIntegrationTest extends AbstractIntegrationTest {

    /** 本类专用租户，避免与其它测试的数据互相干扰。 */
    private static final long TENANT = 9_800_001L;

    /** 另一个租户，用于跨租户隔离断言。 */
    private static final long OTHER_TENANT = 9_800_002L;

    /** 本类专用项目（{@code project.task} 刻意不建到 {@code project.project} 的外键）。 */
    private static final long PROJECT = 98_000_001L;

    /** 员工标识（负责人 / 报告人 / 工时归属）。 */
    private static final long EMPLOYEE = 9_801_001L;

    @Autowired
    private TaskRepository taskRepository;

    @Autowired
    private TaskCommentRepository commentRepository;

    @Autowired
    private TaskAttachmentRepository attachmentRepository;

    @Autowired
    private TaskWorkLogRepository workLogRepository;

    @Autowired
    private TaskChangeLogRepository changeLogRepository;

    @Autowired
    private TaskRequirementLinkRepository requirementLinkRepository;

    @Autowired
    private TaskLabelRepository labelRepository;

    @Autowired
    private TaskCodeGenerator codeGenerator;

    @Autowired
    private TaskCodePolicy taskCodePolicy;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void 清理本租户的任务数据() {
        // 子表由 ON DELETE CASCADE 一并清理（评论 / 附件 / 变更记录 / 关联 / 工时）。
        // 不清理会在重跑时撞 uk_task_code（本类用固定编码），
        // 而报出来的错是「唯一键冲突」——很难联想到是「上次运行没清干净」
        jdbcTemplate.update("DELETE FROM project.task WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM project.task WHERE tenant_id = ?", OTHER_TENANT);
        jdbcTemplate.update("DELETE FROM project.task_seq WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM project.task_seq WHERE tenant_id = ?", OTHER_TENANT);
    }

    // ── 一、两步插入与聚合重建 ─────────────────────────────────────────

    @Test
    @DisplayName("两步插入：id 与 path 回填正确，且不留占位行")
    void 两步插入回填() {
        Task root = taskRepository.insert(newTask("TASK000001", "根任务", null, 0, TaskType.TASK));
        assertThat(root.id()).isNotNull();
        assertThat(root.path().value()).isEqualTo("/" + root.id() + "/");
        assertThat(root.path().lastSegment()).isEqualTo(String.valueOf(root.id()));
        assertThat(root.path().isPlaceholder()).isFalse();

        // 从库里读回来必须能重建聚合——这一步会走全部不变式校验
        // （「末段 = 自身 id」「path.depth() == depth」）
        Task loaded = taskRepository.findById(TENANT, root.id()).orElseThrow();
        assertThat(loaded.depth()).isZero();
        assertThat(loaded.path().depth()).isZero();
        assertThat(loaded.title().value()).isEqualTo("根任务");
        assertThat(loaded.status()).isEqualTo(TaskStatus.TODO);
        assertThat(loaded.taskType()).isEqualTo(TaskType.TASK);
        assertThat(loaded.version()).isZero();

        Task child = taskRepository.insert(
                newTask("TASK000002", "子任务", root.id(), 1, TaskType.TASK));
        assertThat(child.path().value())
                .isEqualTo("/" + root.id() + "/" + child.id() + "/");
        assertThat(child.path().depth()).isEqualTo(1);
        assertThat(child.subtreePrefix()).endsWith("/");

        assertThat(taskRepository.countChildren(TENANT, root.id())).isEqualTo(1);
        assertThat(taskRepository.subtreeHeight(TENANT, root.path())).isEqualTo(1);
        assertThat(taskRepository.findChildren(TENANT, root.id()))
                .extracting(Task::id).containsExactly(child.id());
        assertThat(taskRepository.findSubtree(TENANT, root.subtreePrefix(), false))
                .extracting(Task::id).containsExactly(child.id());
        assertThat(taskRepository.findSubtree(TENANT, root.subtreePrefix(), true))
                .extracting(Task::id).containsExactlyInAnyOrder(root.id(), child.id());

        // 第二步漏执行会留下 path = '/0/' 的行——它是**可被巡检发现**的异常
        Integer pending = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM project.task WHERE tenant_id = ? AND path = '/0/'",
                Integer.class, TENANT);
        assertThat(pending).as("不应残留占位路径的行").isZero();
    }

    @Test
    @DisplayName("插入时子任务深度与父不一致应被拒（领域层先于库层）")
    void 子任务深度必须等于父深度加一() {
        Task root = taskRepository.insert(newTask("TASK000003", "根", null, 0, TaskType.TASK));
        // 领域层：Task 的构造器要求 (parentId == null) ⟺ (depth == 0)
        assertThatThrownBy(() -> newTask("TASK000004", "错深度", root.id(), 0, TaskType.TASK))
                .isInstanceOf(NexoraException.class)
                .extracting(ex -> ((NexoraException) ex).getErrorCode())
                .isEqualTo(TaskErrorCode.TASK_PATH_INVALID);
    }

    // ── 二、前缀替换（尾斜杠防误命中 + version 递增）─────────────────────

    /**
     * 前缀替换必须：① 命中整棵子树；② 不误伤编号相邻的兄弟；③ 递增 version。
     *
     * <p><strong>必须退出外层事务</strong>：本方法走原生 {@code JdbcTemplate}
     * （{@code moveSubtree} 用 {@code substring(path from n)}，QueryWrapper 表达不了），
     * 与类级 {@code @Transactional} 混用会让「影响行数」断言失真。
     */
    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("前缀替换：命中子树、不误伤相邻编号、递增 version")
    void 前缀替换影响子树() {
        // 构造：根 9800970，兄弟 98009700 / 980097000（编号相邻），98009700 下挂 98009701。
        // 「编号相邻」是刻意的：不带尾斜杠的前缀 '/9800970/98009700' 会同时命中
        // '/9800970/98009700/' 与 '/9800970/980097000/' —— 正是要防的误伤。
        // 用 9_800_xxx 段的 id 而不是小 id，避免与 bigserial 已分配的值撞主键
        // （序列不受回滚影响，跑得多了小 id 迟早会被真实数据占用）
        //
        // ★ 路径的**末段必须等于自身 id**（聚合构造器与库层的共同要求），
        //   因此路径用完整 id 拼接，不能写成「好看的短编号」
        insertRaw(9_800_970L, "/9800970/", null);
        insertRaw(9_800_9700L, "/9800970/98009700/", 9_800_970L);
        insertRaw(9_800_97000L, "/9800970/980097000/", 9_800_970L);
        insertRaw(9_800_9701L, "/9800970/98009700/98009701/", 9_800_9700L);

        // 子树查询：带尾斜杠命中 childA 与它的后代，但**不含**编号相邻的 childB
        assertThat(taskRepository.findSubtree(TENANT, "/9800970/98009700/", true))
                .extracting(Task::id)
                .containsExactlyInAnyOrder(9_800_9700L, 9_800_9701L)
                .doesNotContain(9_800_97000L);
        // 不带尾斜杠必须失败，而不是静默多查/改坏数据。
        // findSubtree 收的是裸 String，只能由仓储自己的 assertTrailingSlash 兜底
        // （它抛 IllegalArgumentException，见 TaskRepositoryImpl）。
        assertThatThrownBy(() -> taskRepository.findSubtree(TENANT, "/9800970/98009700", true))
                .isInstanceOf(IllegalArgumentException.class);
        // moveSubtree 收的是 TaskPath，非法串在**值对象构造时**就被拒（NexoraException
        // / TASK_PATH_INVALID）——比 assertTrailingSlash 更早，属于纵深防御的第二层
        assertThatThrownBy(() -> new TaskPath("/9800970/98009700"))
                .isInstanceOf(NexoraException.class)
                .extracting(e -> ((NexoraException) e).getErrorCode())
                .isEqualTo(TaskErrorCode.TASK_PATH_INVALID);

        // 子树高度：childA 之下还有一层
        assertThat(taskRepository.subtreeHeight(TENANT, new TaskPath("/9800970/98009700/")))
                .isEqualTo(1);

        // 把 childA 提升为根：oldPrefix '/9800970/98009700/'、newPrefix '/98009700/'、
        // depthDelta = 新深度(0) − 旧深度(1) = −1。
        // 后代 98009701 的 path 变 '/98009700/98009701/'、depth 由 2 变 1——两者必须自洽，
        // 否则聚合重建时会因「path.depth() != depth」而拒绝
        int moved = taskRepository.moveSubtree(
                TENANT, new TaskPath("/9800970/98009700/"), new TaskPath("/98009700/"),
                -1, 9_800_9700L);
        assertThat(moved).as("只有 98009701 被一并移动").isEqualTo(1);

        Task movedChild = taskRepository.findById(TENANT, 9_800_9701L).orElseThrow();
        assertThat(movedChild.path().value()).isEqualTo("/98009700/98009701/");
        assertThat(movedChild.depth()).as("depth 与 path 必须自洽").isEqualTo(1);
        assertThat(movedChild.version()).as("批量写必须递增 version").isEqualTo(1);

        Task sibling = taskRepository.findById(TENANT, 9_800_97000L).orElseThrow();
        assertThat(sibling.path().value())
                .as("编号相邻的兄弟不应被误伤（尾斜杠的作用）")
                .isEqualTo("/9800970/980097000/");
        assertThat(sibling.version()).isZero();
    }

    // ── 三、枚举与数值列往返 ──────────────────────────────────────────

    @Test
    @DisplayName("状态流转与乐观锁：枚举列往返，旧版本更新被拒")
    void 状态流转与乐观锁() {
        Task bug = taskRepository.insert(newTask("TASK000010", "缺陷", null, 0, TaskType.BUG));
        long version0 = bug.version();

        // TODO → IN_PROGRESS（先校验后副作用由聚合保证）
        TaskMutation started = bug.start("system", Instant.now());
        assertThat(taskRepository.update(started.task(), version0)).isTrue();
        Task loaded = taskRepository.findById(TENANT, bug.id()).orElseThrow();
        assertThat(loaded.status()).as("枚举名往返").isEqualTo(TaskStatus.IN_PROGRESS);
        assertThat(loaded.version()).isEqualTo(version0 + 1);

        // 乐观锁：拿旧版本再更新一次必须失败（而不是覆盖别人的修改）
        assertThat(taskRepository.update(started.task(), version0)).isFalse();
        // 用当前版本更新成功
        TaskMutation submitted = loaded.submitReview("system", Instant.now());
        assertThat(taskRepository.update(submitted.task(), loaded.version())).isTrue();

        Task review = taskRepository.findById(TENANT, bug.id()).orElseThrow();
        assertThat(review.status()).isEqualTo(TaskStatus.REVIEW);
        TaskMutation completed = review.complete("system", Instant.now());
        assertThat(taskRepository.update(completed.task(), review.version())).isTrue();

        Task done = taskRepository.findById(TENANT, bug.id()).orElseThrow();
        assertThat(done.status()).isEqualTo(TaskStatus.DONE);
        assertThat(done.completedAt()).as("DONE 必须落 completed_at").isNotNull();

        // DONE → VERIFIED（仅 Bug），verified_by 是员工标识
        TaskMutation verified = done.verify(EMPLOYEE + 1, "system", Instant.now());
        assertThat(taskRepository.update(verified.task(), done.version())).isTrue();
        Task verifiedRow = taskRepository.findById(TENANT, bug.id()).orElseThrow();
        assertThat(verifiedRow.status()).isEqualTo(TaskStatus.VERIFIED);
        assertThat(verifiedRow.verifiedByEmployeeId()).isEqualTo(EMPLOYEE + 1);
        assertThat(verifiedRow.verifiedAt()).isNotNull();
    }

    /**
     * {@code reopen} 会把 {@code completed_at} <strong>清空</strong>——
     * 这是 {@code ignoreNulls = false} 的验证点：若仓储用 {@code ignoreNulls = true}
     * 跳过 null 字段，「清空」会变成静默无效操作，而库层
     * {@code ck_task_completed_consistency} 会拒绝该行（报约束违反）。
     */
    @Test
    @DisplayName("reopen 清空 completed_at（ignoreNulls=false 的验证点）")
    void 重新打开清空完成时间() {
        Task bug = driveToDone("TASK000020", TaskType.BUG);
        TaskMutation reopened =
                bug.reopen(new TaskReason("回归失败"), "system", Instant.now());
        assertThat(taskRepository.update(reopened.task(), bug.version())).isTrue();

        Task row = taskRepository.findById(TENANT, bug.id()).orElseThrow();
        assertThat(row.status()).isEqualTo(TaskStatus.REOPENED);
        assertThat(row.completedAt()).as("重新打开必须清空 completed_at").isNull();
        assertThat(row.reopenedAt()).isNotNull();
        assertThat(row.reopenReason()).isEqualTo("回归失败");

        // REOPENED → IN_PROGRESS 后 reopenedAt / reopenReason 保留（历史事实，单向蕴含）
        TaskMutation started = row.start("system", Instant.now());
        assertThat(taskRepository.update(started.task(), row.version())).isTrue();
        Task again = taskRepository.findById(TENANT, bug.id()).orElseThrow();
        assertThat(again.status()).isEqualTo(TaskStatus.IN_PROGRESS);
        assertThat(again.reopenedAt()).as("重新打开是历史事实，不随流转消失").isNotNull();
        assertThat(again.reopenReason()).isEqualTo("回归失败");
    }

    @Test
    @DisplayName("cancel 写入 cancelled_at 与理由（枚举 + 文本列往返）")
    void 取消写入时间与理由() {
        Task task = taskRepository.insert(newTask("TASK000030", "要取消", null, 0, TaskType.TASK));
        TaskMutation cancelled =
                task.cancel(new TaskReason("需求变更"), "system", Instant.now());
        assertThat(taskRepository.update(cancelled.task(), task.version())).isTrue();

        Task row = taskRepository.findById(TENANT, task.id()).orElseThrow();
        assertThat(row.status()).isEqualTo(TaskStatus.CANCELLED);
        assertThat(row.cancelledAt()).isNotNull();
        assertThat(row.cancelledReason()).isEqualTo("需求变更");
        assertThat(row.isReadOnly()).isTrue();
        assertThat(row.allowedActions()).as("终态没有任何动作").isEmpty();
    }

    @Test
    @DisplayName("数值列往返：estimated_hours / hours 精度为 2 位")
    void 数值列往返() {
        // estimated_hours numeric(7,2)：写入 3.5 应读回 3.50（不是 3.5 也不是 4）
        Task task = Task.create(
                TENANT, PROJECT, new TaskCode("TASK000040"), new TaskTitle("含预估"),
                null, TaskType.TECHNICAL_DEBT, new TaskPriority("HIGH"), null, 0,
                null, EMPLOYEE, null, null, new BigDecimal("3.5"), "system", EMPLOYEE);
        Task saved = taskRepository.insert(task);
        Task row = taskRepository.findById(TENANT, saved.id()).orElseThrow();
        assertThat(row.taskType()).as("task_type 枚举往返").isEqualTo(TaskType.TECHNICAL_DEBT);
        assertThat(row.priority().code()).as("priority 是 M04 字典 code").isEqualTo("HIGH");
        assertThat(row.estimatedHours()).isEqualByComparingTo("3.50");
        assertThat(row.estimatedHours().scale()).as("numeric(7,2) 的标度").isEqualTo(2);
        assertThat(row.reporterEmployeeId()).isEqualTo(EMPLOYEE);

        // 工时 numeric(5,2) 与合计（派生值，不落列）
        workLogRepository.insert(TaskWorkLog.create(
                TENANT, saved.id(), EMPLOYEE, LocalDate.now(),
                new WorkHours(new BigDecimal("1.25")), "上午", "system"));
        workLogRepository.insert(TaskWorkLog.create(
                TENANT, saved.id(), EMPLOYEE, LocalDate.now(),
                new WorkHours(new BigDecimal("2.5")), "下午", "system"));
        assertThat(workLogRepository.sumByTask(TENANT, saved.id()))
                .as("合计是派生值，永远与明细一致")
                .isEqualByComparingTo("3.75");
        assertThat(workLogRepository.listByTask(TENANT, saved.id(), 1, 20).total()).isEqualTo(2);
    }

    @Test
    @DisplayName("⚠️ 预估工时上限 10000 必须能落库（回归：V800 的 numeric(6,2) 只到 9999.99）")
    void 预估工时上限可落库() {
        // 领域层 EstimatedHours 与 ck_task_estimated_hours 都允许 10000（闭区间），
        // 而 V800 的 numeric(6,2) 只有 4 位整数 → 10000 需要 5 位 → PostgreSQL 报
        //   ERROR: numeric field overflow
        //   DETAIL: A field with precision 6, scale 2 must round to an absolute value less than 10^4.
        // 这条用例在 V803 之前是**红**的（500 而非 400：领域层已放行，库层才炸），
        // 现在作为回归守卫 —— 谁把列改回 (6,2) 它会立刻报红。
        Task task = Task.create(
                TENANT, PROJECT, new TaskCode("TASK000041"), new TaskTitle("预估一万"),
                null, TaskType.TASK, new TaskPriority("HIGH"), null, 0,
                null, EMPLOYEE, null, null, new BigDecimal("10000"), "system", EMPLOYEE);

        Task saved = taskRepository.insert(task);
        Task row = taskRepository.findById(TENANT, saved.id()).orElseThrow();

        assertThat(row.estimatedHours())
                .as("上限是业务规则的一部分，必须真的存得进去")
                .isEqualByComparingTo("10000");
        assertThat(row.estimatedHours().scale()).as("标度仍是 2 位").isEqualTo(2);
    }

    @Test
    @DisplayName("updateBasicInfo：PATCH 语义与变更集（含脱敏的 description）")
    void 更新基本信息() {
        Task task = taskRepository.insert(newTask("TASK000050", "原标题", null, 0, TaskType.TASK));
        TaskEditor editor = new TaskEditor(
                Set.of(TaskEditor.FIELD_TITLE, TaskEditor.FIELD_DESCRIPTION,
                        TaskEditor.FIELD_ESTIMATED_HOURS, TaskEditor.FIELD_DUE_DATE),
                "新标题", "新描述", null, null, null, null,
                LocalDate.now().plusDays(3), new BigDecimal("8"));
        TaskMutation mutation = task.updateBasicInfo(editor, "system", Instant.now());
        assertThat(taskRepository.update(mutation.task(), task.version())).isTrue();

        Task row = taskRepository.findById(TENANT, task.id()).orElseThrow();
        assertThat(row.title().value()).isEqualTo("新标题");
        assertThat(row.description()).isEqualTo("新描述");
        assertThat(row.estimatedHours()).isEqualByComparingTo("8.00");
        assertThat(row.dueDate()).isEqualTo(LocalDate.now().plusDays(3));

        // 变更集：描述只记「变了」（两个值都是 null，避免长文本被截断后误导）
        List<ChangeSet.FieldChange> changes = mutation.changeSet().changes();
        assertThat(changes).extracting(ChangeSet.FieldChange::fieldName)
                .containsExactlyInAnyOrder("title", "description", "estimatedHours", "dueDate");
        assertThat(changes.stream()
                .filter(c -> c.fieldName().equals("description"))
                .findFirst().orElseThrow().oldValue()).isNull();

        // 空变更不写库（PATCH 传了但值没变）
        TaskEditor noop = new TaskEditor(
                Set.of(TaskEditor.FIELD_TITLE), "新标题", null, null, null, null, null, null, null);
        TaskMutation empty = row.updateBasicInfo(noop, "system", Instant.now());
        assertThat(empty.changeSet().isEmpty()).isTrue();
        assertThat(changeLogRepository.append(
                TENANT, row.id(), empty.changeSet(), "system", EMPLOYEE,
                AsRole.MEMBER, Instant.now()))
                .as("空变更集不写任何行").isZero();
    }

    // ── 四、跨租户隔离与可见性 ────────────────────────────────────────

    @Test
    @DisplayName("跨租户隔离：换租户查不到、数不到")
    void 跨租户隔离() {
        Task task = taskRepository.insert(newTask("TASK000060", "隔离", null, 0, TaskType.TASK));
        // 库层不阻止别的租户用同一个编码（唯一键是 tenant_id + code）
        assertThat(taskRepository.findById(OTHER_TENANT, task.id())).isEmpty();
        assertThat(taskRepository.findByIdVisible(
                OTHER_TENANT, task.id(), TaskVisibility.unrestricted(null))).isEmpty();
        assertThat(taskRepository.countByProject(OTHER_TENANT, PROJECT, null)).isZero();
        assertThat(taskRepository.existsByProjectAndCode(
                OTHER_TENANT, PROJECT, "TASK000060")).isFalse();
        // 本租户能查到
        assertThat(taskRepository.existsByProjectAndCode(TENANT, PROJECT, "TASK000060")).isTrue();
    }

    @Test
    @DisplayName("可见性四分支：unrestricted / ofProjects / truncatedToSelf / none")
    void 可见性分支() {
        Task assigned = taskRepository.insert(Task.create(
                TENANT, PROJECT, new TaskCode("TASK000070"), new TaskTitle("我负责的"),
                null, TaskType.TASK, null, null, 0, EMPLOYEE, EMPLOYEE, null, null, null,
                "system", EMPLOYEE));
        // 与自己**完全无关**的任务：负责人与报告人都不是 EMPLOYEE——
        // 否则「我相关的」分支会把它也捞出来，测不出分支的边界
        long stranger = EMPLOYEE + 100;
        Task other = taskRepository.insert(Task.create(
                TENANT, PROJECT, new TaskCode("TASK000071"), new TaskTitle("别人的"),
                null, TaskType.TASK, null, null, 0, stranger, stranger, null, null, null,
                "system", stranger));

        // 分支 A：不受限 → 本租户全部
        assertThat(idsOf(TaskVisibility.unrestricted(EMPLOYEE)))
                .containsExactlyInAnyOrder(assigned.id(), other.id());

        // 分支 B：项目在可见集合里 → 两条都能看到
        assertThat(idsOf(TaskVisibility.ofProjects(List.of(PROJECT), EMPLOYEE)))
                .containsExactlyInAnyOrder(assigned.id(), other.id());

        // 分支 B 的「我相关的」两个 OR 分支：项目不可见，但我是负责人/报告人 → 仍能看到
        assertThat(idsOf(TaskVisibility.ofProjects(List.of(999_999L), EMPLOYEE)))
                .as("我是负责人或报告人时，即使项目不可见也应看到")
                .containsExactly(assigned.id());

        // 受限且项目集合为空 → 1 = 0（看得少，不是看得多）
        assertThat(idsOf(TaskVisibility.ofProjects(List.of(), EMPLOYEE)))
                .containsExactly(assigned.id());
        assertThat(idsOf(TaskVisibility.ofProjects(List.of(), null)))
                .as("没有「我相关的」分支时退化为 1 = 0")
                .isEmpty();

        // 分支 C：截断 → 去掉项目分支，只留「我相关的」
        assertThat(idsOf(TaskVisibility.truncatedToSelf(EMPLOYEE)))
                .containsExactly(assigned.id());

        // 不可见任何任务
        assertThat(idsOf(TaskVisibility.none())).isEmpty();

        // mine 过滤：只看我相关的（同样来自可见性里的员工标识）
        TaskQuery mine = new TaskQuery(
                List.of(), List.of(), List.of(), null, null, null, null, null, null, null,
                true, 1, 20);
        assertThat(taskRepository.listVisible(
                TENANT, mine, TaskVisibility.unrestricted(EMPLOYEE))
                .items())
                .extracting(Task::id).containsExactly(assigned.id());
    }

    @Test
    @DisplayName("列表查询：计数与列表同源、过滤条件生效、分页一致")
    void 列表查询与计数() {
        taskRepository.insert(newTask("TASK000080", "甲", null, 0, TaskType.TASK));
        Task bug = taskRepository.insert(newTask("TASK000081", "乙", null, 0, TaskType.BUG));
        taskRepository.insert(newTask("TASK000082", "丙", null, 0, TaskType.TASK));

        // 计数查询不带 ORDER BY（M05 的 O-26 教训）——带排序会被 PostgreSQL 拒绝
        assertThat(taskRepository.countByProject(TENANT, PROJECT, null)).isEqualTo(3);
        assertThat(taskRepository.countByProject(TENANT, PROJECT, TaskStatus.TODO)).isEqualTo(3);
        assertThat(taskRepository.countByProject(TENANT, PROJECT, TaskStatus.DONE)).isZero();

        TaskQuery byType = new TaskQuery(
                List.of(), List.of(TaskType.BUG), List.of(), null, null, null, null, null,
                null, null, false, 1, 20);
        var slice = taskRepository.listVisible(
                TENANT, byType, TaskVisibility.unrestricted(null));
        assertThat(slice.total()).isEqualTo(1);
        assertThat(slice.items()).extracting(Task::id).containsExactly(bug.id());

        // 关键字搜索走 ILIKE（大小写不敏感）
        TaskQuery keyword = new TaskQuery(
                List.of(), List.of(), List.of(), null, null, null, null, "乙", null, null,
                false, 1, 20);
        assertThat(taskRepository.listVisible(
                TENANT, keyword, TaskVisibility.unrestricted(null)).items())
                .extracting(Task::id).containsExactly(bug.id());

        // 分页：total 是过滤后的总数，items 是当前页
        TaskQuery page = new TaskQuery(
                List.of(), List.of(), List.of(), null, null, null, null, null, null, null,
                false, 2, 2);
        var second = taskRepository.listVisible(TENANT, page, TaskVisibility.unrestricted(null));
        assertThat(second.total()).as("total 与条目数来自同一组条件").isEqualTo(3);
        assertThat(second.items()).hasSize(1);
        assertThat(second.pageNumber()).isEqualTo(2);
    }

    // ── 五、协作痕迹：评论 / 附件 / 变更记录 / 关联 / 工时 ────────────────

    @Test
    @DisplayName("评论：软删除后仍占位（total 含它），findById 也能区分「已删除」")
    void 评论软删除() {
        Task task = taskRepository.insert(newTask("TASK000090", "评论宿主", null, 0, TaskType.TASK));
        TaskComment top = commentRepository.insert(TaskComment.create(
                TENANT, task.id(), new CommentContent("顶层评论"), null, "system"));
        commentRepository.insert(TaskComment.create(
                TENANT, task.id(), new CommentContent("一级回复"), top.id(), "system"));

        assertThat(commentRepository.listByTask(TENANT, task.id(), 1, 20).total()).isEqualTo(2);

        // 软删除：影响 1 行；重复删除返回 0（而不是覆盖删除时间）
        assertThat(commentRepository.softDelete(TENANT, top.id(), "system", Instant.now()))
                .isEqualTo(1);
        assertThat(commentRepository.softDelete(TENANT, top.id(), "system", Instant.now()))
                .as("重复删除必须返回 0 行（调用方映射为 409）")
                .isZero();

        // ★ O-34：已删除的行**仍出现在列表**（作为占位），total 不减少。
        //   本条断言的方向在 O-34 修复时被有意反转——原实现断言 isEqualTo(1)。
        //   理由见 04-api-contract.md §6.1：「total 含被删除的评论
        //   （软删除的评论仍占位——否则回复的上下文会断裂）」。
        var page = commentRepository.listByTask(TENANT, task.id(), 1, 20);
        assertThat(page.total())
                .as("占位行计入 total（O-34）")
                .isEqualTo(2);
        assertThat(page.items())
                .as("被删的顶层评论仍要在列表里，且带删除标记")
                .hasSize(2)
                // ⚠️⚠️ 必须用 Objects.equals，**不能**写 `comment.id() == top.id()`
                //    （2026-10-05 修正）：
                //    TaskComment.id 是**装箱的 `Long`**，而 `==` 比的是**引用**。
                //    JVM 的 `Long` 缓存只覆盖 −128..127 ——
                //    因此这条断言在 id ≤ 127 时**碰巧通过**（同一个缓存对象），
                //    一旦序列越过 127 就**永久失败**。
                //    ⚠️ 实测：project.task_comment_id_seq.last_value = 136 时开始失败。
                //    **它此前一直是「假绿」** —— 通过的原因不是逻辑对，而是 id 还小。
                .filteredOn(comment -> java.util.Objects.equals(comment.id(), top.id()))
                .singleElement()
                .satisfies(comment -> {
                    assertThat(comment.isDeleted()).isTrue();
                    assertThat(comment.deletedAt()).isNotNull();
                });

        // findById 也能读到它，且带删除标记（用于区分 404 与 409）
        TaskComment deleted = commentRepository.findById(TENANT, top.id()).orElseThrow();
        assertThat(deleted.isDeleted()).isTrue();
        assertThat(deleted.deletedBy()).isEqualTo("system");
    }

    @Test
    @DisplayName("附件：状态流转、计数、物理删除")
    void 附件状态与删除() {
        Task task = taskRepository.insert(newTask("TASK000100", "附件宿主", null, 0, TaskType.TASK));
        TaskAttachment pending = attachmentRepository.insert(TaskAttachment.create(
                TENANT, task.id(), new AttachmentFileName("设计稿.pdf"), 1024L,
                "application/pdf", new StorageKey("tenant/98/task/1/uuid.pdf"),
                20 * 1024 * 1024L, "system"));
        assertThat(pending.uploadStatus()).as("upload_status 枚举往返").isEqualTo(UploadStatus.PENDING);
        assertThat(pending.isDownloadable()).isFalse();
        assertThat(attachmentRepository.countByTask(TENANT, task.id())).isEqualTo(1);

        assertThat(attachmentRepository.updateStatus(TENANT, pending.id(), UploadStatus.READY))
                .isEqualTo(1);
        TaskAttachment ready = attachmentRepository.findById(TENANT, pending.id()).orElseThrow();
        assertThat(ready.uploadStatus()).isEqualTo(UploadStatus.READY);
        assertThat(ready.isDownloadable()).isTrue();
        assertThat(ready.storageKey().value()).isEqualTo("tenant/98/task/1/uuid.pdf");
        assertThat(ready.updatedAt()).isAfterOrEqualTo(ready.createdAt());

        assertThat(attachmentRepository.listByTask(TENANT, task.id())).hasSize(1);
        // 物理删除（与评论的软删除刻意不同）
        assertThat(attachmentRepository.delete(TENANT, pending.id())).isEqualTo(1);
        assertThat(attachmentRepository.findById(TENANT, pending.id())).isEmpty();
    }

    @Test
    @DisplayName("变更记录：只追加、分类映射正确、按时间倒序")
    void 变更记录分类映射() {
        Task task = taskRepository.insert(newTask("TASK000110", "变更宿主", null, 0, TaskType.TASK));
        ChangeSet changeSet = new ChangeSet(List.of(
                new ChangeSet.FieldChange("status", "TODO", "IN_PROGRESS"),
                new ChangeSet.FieldChange("title", "旧", "新"),
                new ChangeSet.FieldChange("parentId", null, "5"),
                new ChangeSet.FieldChange("requirementIds", null, null)));

        assertThat(changeLogRepository.append(
                TENANT, task.id(), changeSet, "system", EMPLOYEE, AsRole.MEMBER, Instant.now()))
                .isEqualTo(4);

        var page = changeLogRepository.listByTask(TENANT, task.id(), 1, 20);
        assertThat(page.total()).isEqualTo(4);
        List<TaskChangeLog> logs = page.items();
        // 分类映射：status → STATUS、parentId → HIERARCHY、requirementIds → LINK、其它 → FIELD
        assertThat(logs).extracting(TaskChangeLog::changeType)
                .containsExactlyInAnyOrder(
                        ChangeType.STATUS, ChangeType.FIELD, ChangeType.HIERARCHY, ChangeType.LINK);
        // 只有 FIELD 携带 field_name（库层 ck_task_change_log_field 是双向蕴含）
        assertThat(logs.stream()
                .filter(l -> l.changeType() != ChangeType.FIELD)
                .allMatch(l -> l.fieldName() == null)).isTrue();
        assertThat(logs.stream()
                .filter(l -> l.changeType() == ChangeType.FIELD)
                .allMatch(l -> "title".equals(l.fieldName()))).isTrue();
        // as_role 枚举往返
        assertThat(logs).extracting(TaskChangeLog::asRole).containsOnly(AsRole.MEMBER);
    }

    @Test
    @DisplayName("需求关联与标签：整体替换返回差集，反向查询可用")
    void 关联整体替换() {
        Task task = taskRepository.insert(newTask("TASK000120", "关联宿主", null, 0, TaskType.TASK));

        assertThat(requirementLinkRepository.requirementIdsOf(TENANT, task.id())).isEmpty();
        ReplaceResult first = requirementLinkRepository.replace(
                TENANT, task.id(), List.of(11L, 12L), "system");
        assertThat(first.added()).containsExactly(11L, 12L);
        assertThat(first.removed()).isEmpty();
        assertThat(requirementLinkRepository.requirementIdsOf(TENANT, task.id()))
                .containsExactlyInAnyOrder(11L, 12L);

        // 整体替换：12 保留、11 摘掉、13 新挂
        ReplaceResult second = requirementLinkRepository.replace(
                TENANT, task.id(), List.of(12L, 13L), "system");
        assertThat(second.removed()).containsExactly(11L);
        assertThat(second.added()).containsExactly(13L);
        assertThat(requirementLinkRepository.requirementIdsOf(TENANT, task.id()))
                .containsExactlyInAnyOrder(12L, 13L);

        // 反向查询（M09 / M13 从需求侧问）
        assertThat(requirementLinkRepository.taskIdsOfRequirement(TENANT, 13L))
                .containsExactly(task.id());
        assertThat(requirementLinkRepository.taskIdsOfRequirement(TENANT, 11L)).isEmpty();

        // 重复入参必须去重（库层 uk_task_requirement_link 会拒绝重复行）
        ReplaceResult dup = requirementLinkRepository.replace(
                TENANT, task.id(), List.of(21L, 21L), "system");
        assertThat(dup.added()).containsExactly(21L);
        assertThat(requirementLinkRepository.requirementIdsOf(TENANT, task.id()))
                .containsExactly(21L);

        // 标签关联同形
        assertThat(labelRepository.labelIdsOf(TENANT, task.id())).isEmpty();
        ReplaceResult labels = labelRepository.replace(TENANT, task.id(), List.of(7L), "system");
        assertThat(labels.added()).containsExactly(7L);
        assertThat(labelRepository.taskIdsOfLabel(TENANT, 7L)).containsExactly(task.id());
        assertThat(labelRepository.replace(TENANT, task.id(), List.of(), "system").removed())
                .containsExactly(7L);
        assertThat(labelRepository.labelIdsOf(TENANT, task.id())).isEmpty();
    }

    @Test
    @DisplayName("工时：乐观锁更新、删除、合计")
    void 工时更新与删除() {
        Task task = taskRepository.insert(newTask("TASK000130", "工时宿主", null, 0, TaskType.TASK));
        TaskWorkLog log = workLogRepository.insert(TaskWorkLog.create(
                TENANT, task.id(), EMPLOYEE, LocalDate.now(),
                new WorkHours(new BigDecimal("2")), "初稿", "system"));
        assertThat(log.version()).isZero();
        assertThat(workLogRepository.sumByTask(TENANT, task.id())).isEqualByComparingTo("2.00");

        TaskWorkLog updated = log.update(
                LocalDate.now(), new WorkHours(new BigDecimal("5.5")), null, "system", Instant.now());
        assertThat(workLogRepository.update(updated, log.version())).isTrue();
        assertThat(workLogRepository.update(updated, log.version()))
                .as("旧版本再更新必须失败").isFalse();

        TaskWorkLog row = workLogRepository.findById(TENANT, log.id()).orElseThrow();
        assertThat(row.hours().value()).isEqualByComparingTo("5.50");
        assertThat(row.note()).as("note 传 null 表示清空（ignoreNulls=false）").isNull();
        assertThat(row.version()).isEqualTo(1);

        assertThat(workLogRepository.delete(TENANT, log.id())).isEqualTo(1);
        assertThat(workLogRepository.findById(TENANT, log.id())).isEmpty();
        assertThat(workLogRepository.sumByTask(TENANT, task.id()))
                .as("无明细时合计为 0，而不是 null").isEqualByComparingTo("0");
    }

    // ── 六、编码生成 ─────────────────────────────────────────────────

    @Test
    @DisplayName("编码生成：同一事务内连续取号不重复（本地缓存回归）")
    void 编码生成格式() {
        // ★ 本用例同时是「MyBatis 本地缓存」的回归测试：
        //   类级 @Transactional 让两次调用共用同一个 SqlSession，而 @Select 默认
        //   useCache=true、CacheKey 只由「语句 id + SQL + 参数」决定——
        //   若 TaskSeqMapper.nextSeq 没有 flushCache = TRUE，
        //   第二次调用会命中本地缓存并返回 1（而不是 2），
        //   表现为「同一事务里创建父子任务时编码重复」
        assertThat(codeGenerator.nextTaskSeq(TENANT)).isEqualTo(1L);
        assertThat(codeGenerator.nextTaskSeq(TENANT))
                .as("同一事务内连续取号必须递增（不能被本地缓存短路）")
                .isEqualTo(2L);
        // 端口与策略的装配（ModuleConfiguration.taskCodePolicy）
        assertThat(taskCodePolicy.next(TENANT).value()).isEqualTo("TASK000003");
        // 每个租户独立计数
        assertThat(codeGenerator.nextTaskSeq(OTHER_TENANT)).isEqualTo(1L);
    }

    @Test
    void 项目概览按租户项目隔离并区分完成取消与逾期() {
        driveToDone("TASK000901", TaskType.TASK);
        Task bug = driveToDone("TASK000902", TaskType.BUG);
        assertThat(taskRepository.update(
                bug.verify(EMPLOYEE + 1, "system", Instant.now()).task(), bug.version())).isTrue();
        Task cancelled = taskRepository.insert(newTask("TASK000903", "取消", null, 0, TaskType.TASK));
        assertThat(taskRepository.update(cancelled.cancel(
                new TaskReason("需求取消"), "system", Instant.now()).task(), cancelled.version())).isTrue();
        taskRepository.insert(newTask("TASK000904", "逾期", null, 0, TaskType.TASK));
        jdbcTemplate.update("UPDATE project.task SET due_date = CURRENT_DATE - 1, assignee_employee_id = ?"
                + " WHERE tenant_id = ? AND project_id = ?", EMPLOYEE, TENANT, PROJECT);
        Task today = taskRepository.insert(newTask("TASK000905", "今日", null, 0, TaskType.TASK));
        jdbcTemplate.update("UPDATE project.task SET due_date = CURRENT_DATE WHERE tenant_id = ? AND id = ?",
                TENANT, today.id());
        taskRepository.insert(newTask("TASK000906", "无期限", null, 0, TaskType.TASK));

        var result = taskRepository.overviewByProject(TENANT, PROJECT);
        assertThat(result.total()).isEqualTo(6);
        assertThat(result.completed()).isEqualTo(2);
        assertThat(result.overdue()).isEqualTo(1);
        assertThat(result.assignees()).containsExactlyInAnyOrder(
                new TaskRepository.AssigneeOverviewRow(EMPLOYEE, 4, 2, 1),
                new TaskRepository.AssigneeOverviewRow(null, 2, 0, 0));
        var empty = new TaskRepository.TaskOverviewRows(0, 0, 0, List.of());
        assertThat(taskRepository.overviewByProject(OTHER_TENANT, PROJECT)).isEqualTo(empty);
        assertThat(taskRepository.overviewByProject(TENANT, PROJECT + 1)).isEqualTo(empty);
    }

    // ── 辅助 ─────────────────────────────────────────────────────────

    private Task newTask(String code, String title, Long parentId, int depth, TaskType type) {
        return Task.create(
                TENANT, PROJECT, new TaskCode(code), new TaskTitle(title), null,
                type, null, parentId, depth, null, EMPLOYEE, null, null, null,
                "system", EMPLOYEE);
    }

    /** 把任务一路推到 {@code DONE}（Bug，走完整流转）。 */
    private Task driveToDone(String code, TaskType type) {
        Task task = taskRepository.insert(newTask(code, "推进到完成", null, 0, type));
        Task current = task;
        for (TaskStatus target : List.of(
                TaskStatus.IN_PROGRESS, TaskStatus.REVIEW, TaskStatus.DONE)) {
            TaskMutation mutation = switch (target) {
                case IN_PROGRESS -> current.start("system", Instant.now());
                case REVIEW -> current.submitReview("system", Instant.now());
                case DONE -> current.complete("system", Instant.now());
                default -> throw new IllegalStateException("不支持的目标状态：" + target);
            };
            assertThat(taskRepository.update(mutation.task(), current.version())).isTrue();
            current = taskRepository.findById(TENANT, current.id()).orElseThrow();
        }
        return current;
    }

    private List<Long> idsOf(TaskVisibility visibility) {
        return taskRepository.listVisible(
                TENANT, TaskQuery.inProject(PROJECT, 1, 50), visibility).items().stream()
                .map(Task::id)
                .toList();
    }

    /**
     * 直接插一行（绕过聚合，用于构造受控的物化路径）。
     *
     * <p><strong>深度必须从路径推导</strong>，不能写死：聚合构造器要求
     * 「{@code parentId == null} ⟺ {@code depth == 0}」且「{@code path.depth() == depth}」，
     * 库层 {@code ck_task_depth_parent} 是同一条规则。
     *
     * @param id       任务标识
     * @param path     物化路径（形如 {@code /1/2/}）
     * @param parentId 父任务标识；根为 {@code null}
     */
    private void insertRaw(long id, String path, Long parentId) {
        int depth = (int) path.chars().filter(c -> c == '/').count() - 2;
        jdbcTemplate.update(
                "INSERT INTO project.task"
                        + " (id, tenant_id, project_id, code, title, task_type, status,"
                        + " path, depth, parent_id, version, created_at, updated_at)"
                        + " VALUES (?, ?, ?, ?, ?, 'TASK', 'TODO', ?, ?, ?, 0, now(), now())",
                id, TENANT, PROJECT, "TASK" + String.format("%06d", id % 1_000_000L),
                "路径验证 " + id, path, depth, parentId);
    }
}

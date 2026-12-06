package com.nexora.task.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.task.domain.TaskErrorCode;
import com.nexora.task.domain.service.TaskStatusPolicy;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * 任务（聚合根，<strong>7 态状态机的主体</strong>）。
 *
 * <p>它是 M08 的主体。层级结构（{@code parentId} / {@code path} / {@code depth}）
 * <strong>在同一个聚合内</strong>，但父子是<strong>聚合间引用</strong>而不是「树聚合」：
 * 树的不变式（环、树深、同项目）由
 * {@link com.nexora.task.domain.service.TaskHierarchyPolicy}
 * 在命令服务的事务内强制。
 *
 * <p><strong>状态机：先校验状态，再产生副作用</strong>——这是本类最重要的纪律。
 * 每个流转方法的结构<strong>不可调换</strong>：
 *
 * <pre>
 * public TaskMutation complete(String operator, Instant now) {
 *     TaskStatus target = requireTransition(TaskStatus.DONE);   // ① 状态机校验（不通过直接抛，无任何副作用）
 *     ...                                                       // ② 其它单行不变式校验
 *     return mutate(...);                                       // ③ 校验通过才产生副作用
 * }
 * </pre>
 *
 * <p><strong>为什么聚合自己校验，而不只靠应用层的 Policy</strong>（双重保险）：
 * 应用层的 Policy 调用给出<strong>明确的失败原因</strong>；聚合的自校验防止
 * <strong>新增的命令服务忘记调用 Policy</strong>。领域对象是最后一道防线，
 * 它自己不允许进入非法状态。因此本类持有一个静态的策略实例——
 * 领域对象必须能在没有任何注入的情况下自校验。策略无状态，两个实例行为完全一致。
 *
 * <p><strong>跨聚合不变式不在本类</strong>：层级（环 / 树深 / 同项目）、
 * 关联需求与标签、负责人是否项目成员——这些都要查别的聚合或别的模块，
 * 由命令服务在调用本类的流转方法<strong>之前</strong>用对应策略完成。
 *
 * <p><strong>{@code projectId} 不可变</strong>（{@code 02-domain-model.md} §2.1）：
 * 项目决定<strong>可见性</strong>、<strong>标签集合</strong>、<strong>迭代集合</strong>、
 * <strong>项目角色</strong>。换项目意味着这四样全部要重新校验，
 * 而「重新校验」在并发下无法原子完成（校验完 A 项目、写入前用户被移出 B 项目）。
 * <strong>不支持换项目</strong>比「支持但偶尔出错」好。
 *
 * <p><strong>两个标识空间必须分开</strong>：{@code assigneeEmployeeId} /
 * {@code reporterEmployeeId} 是<strong>员工标识</strong>（M02 的 {@code employee.id}），
 * 用于「我负责的 / 我提的」过滤与四眼原则比对；{@code createdBy} / {@code updatedBy}
 * 是<strong>账号标识</strong>（审计字段，可能是 {@code system}）。
 * 若拿 {@code createdBy} 与「当前操作人的员工 id」比对，会<strong>永不相等或错误相等</strong>，
 * 而这类错误不会报错，只表现为「四眼原则失效」。
 *
 * <p><strong>{@code version} 的语义</strong>：它是<strong>加载时的版本</strong>，
 * 由仓储在 SQL 里做 {@code version = version + 1}。聚合本身不递增它——
 * 递增后如果事务回滚，内存里的版本与库里的不一致，而调用方通常还会继续用这个对象。
 *
 * <p><strong>刻意不在本聚合上的字段</strong>：{@code organizationId}
 * （归属 = 项目的归属，单一真相）、{@code childCount} / {@code commentCount} /
 * {@code actualHours}（派生计数会漂移，用查询算）。
 *
 * @param id                     主键，未持久化时为 {@code null}
 * @param tenantId               租户标识（隔离第一维，必须为正数）
 * @param projectId              项目归属（<strong>恒非空且不可变</strong>）
 * @param code                   任务编码（租户内唯一，后端生成）
 * @param title                  标题
 * @param description            描述（Markdown 纯文本），可为 {@code null}，≤ 20000 字符
 * @param taskType               类型（<strong>仅 {@code TODO} 时可改</strong>）
 * @param status                 状态
 * @param priority               优先级（M04 {@code PRIORITY} 字典的 item code），可为 {@code null}
 * @param parentId               父任务；{@code null} = 根
 * @param path                   物化路径（{@code /12/45/}，首尾都有斜杠，末段是自身 id）
 * @param depth                  深度（0-based，根 = 0）
 * @param assigneeEmployeeId     负责人（必须是项目 ACTIVE 成员），可为 {@code null}
 * @param reporterEmployeeId     报告人（创建时默认 = 创建者；<strong>创建后不可改</strong>），可为 {@code null}
 * @param cycleId                所属迭代（M06），可为 {@code null}
 * @param dueDate                截止日期，可为 {@code null}
 * @param estimatedHours         预估工时，可为 {@code null}
 * @param completedAt            完成时间；{@code status ∈ {DONE, VERIFIED}} 时非空，{@code reopen} 时清空
 * @param cancelledAt            取消时间；{@code status = CANCELLED} 时非空
 * @param cancelledReason        取消理由；{@code status = CANCELLED} 时非空
 * @param reopenedAt             重新打开时间（<strong>历史事实</strong>：{@code REOPENED → IN_PROGRESS} 后保留）
 * @param reopenReason           重新打开理由；{@code REOPENED} 时非空
 * @param verifiedAt             确认修复时间；{@code status = VERIFIED} 时非空（Bug 专属）
 * @param verifiedByEmployeeId   确认修复的人（Bug 专属）；<strong>四眼原则</strong>：≠ 负责人
 * @param version                乐观锁版本（加载时的值）
 * @param createdAt              创建时间
 * @param createdBy              创建人（<strong>账号标识</strong>），可为 {@code null}
 * @param updatedAt              更新时间
 * @param updatedBy              更新人（账号标识），可为 {@code null}
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record Task(
        Long id,
        long tenantId,
        long projectId,
        TaskCode code,
        TaskTitle title,
        String description,
        TaskType taskType,
        TaskStatus status,
        TaskPriority priority,
        Long parentId,
        TaskPath path,
        int depth,
        Long assigneeEmployeeId,
        Long reporterEmployeeId,
        Long cycleId,
        LocalDate dueDate,
        BigDecimal estimatedHours,
        Instant completedAt,
        Instant cancelledAt,
        String cancelledReason,
        Instant reopenedAt,
        String reopenReason,
        Instant verifiedAt,
        Long verifiedByEmployeeId,
        long version,
        Instant createdAt,
        String createdBy,
        Instant updatedAt,
        String updatedBy,
        String severity,
        String resolution,
        String environment,
        String reproductionSteps,
        Integer storyPoints) {

    /** 描述最大长度，与库层 {@code task.description varchar(20000)} 一致。 */
    public static final int MAX_DESCRIPTION_LENGTH = 20000;

    /** 复现环境最大长度。 */
    public static final int MAX_ENVIRONMENT_LENGTH = 128;

    /** 复现步骤最大长度。 */
    public static final int MAX_REPRODUCTION_STEPS_LENGTH = 10000;

    /** 故事点上限。 */
    public static final int MAX_STORY_POINTS = 1000;

    /** 允许的缺陷严重程度。 */
    public static final Set<String> ALLOWED_SEVERITIES =
            Set.of("BLOCKER", "CRITICAL", "MAJOR", "MINOR", "TRIVIAL");

    /** 允许的解决结论。 */
    public static final Set<String> ALLOWED_RESOLUTIONS =
            Set.of("FIXED", "WONT_FIX", "DUPLICATE", "CANNOT_REPRODUCE", "BY_DESIGN", "DONE");

    /** 变更记录里的状态字段名（命令服务据此把 change_type 映射为 {@code STATUS}）。 */
    private static final String FIELD_STATUS = "status";

    /**
     * 状态机策略实例。
     *
     * <p>领域对象必须能在<strong>没有任何注入</strong>的情况下自校验——它是
     * 「新增的命令服务忘了调用 Policy」时的最后一道防线。
     */
    private static final TaskStatusPolicy STATUS_POLICY = new TaskStatusPolicy();

    /**
     * 构造任务并校验<strong>单行内可判定</strong>的不变式。
     *
     * <p>需要跨行（编码唯一、父任务存在）或需要跨聚合 / 跨模块
     * （树深、环、同项目、负责人是否项目成员、迭代归属、关联需求可写）
     * 的规则分别由仓储与领域服务承担。
     *
     * <p><strong>关于物化路径的中间态</strong>：创建走「两步插入」，
     * 第一步的 {@code path} 是占位值 {@code /0/}，此时
     * 「{@code path.depth() == depth}」与「末段 = 自身 id」都<strong>还不成立</strong>。
     * 因此这两条只在路径<strong>不是占位值</strong>时校验；第二步回填后由
     * {@link #withPersistedIdentity(long, TaskPath)} 重新构造并校验。
     *
     * @throws NexoraException 违反不变式
     */
    public Task {
        Objects.requireNonNull(code, "任务编码不能为空");
        Objects.requireNonNull(title, "任务标题不能为空");
        Objects.requireNonNull(taskType, "任务类型不能为空");
        Objects.requireNonNull(status, "任务状态不能为空");
        Objects.requireNonNull(path, "任务路径不能为空");

        if (tenantId <= 0) {
            // 不支持平台级任务：任务必然属于某个租户（03-database-design.md §2.1）。
            // 库层也没有 DEFAULT 0——给默认值会让「忘了带租户」静默落成平台级数据
            throw new NexoraException(
                    ErrorCode.TENANT_REQUIRED,
                    "任务必须归属某个租户（tenantId > 0），实际：" + tenantId);
        }
        if (projectId <= 0) {
            // 库层 task.project_id NOT NULL + ck_task_project_positive：任务必然属于一个项目
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "任务必须归属某个项目（projectId > 0），实际：" + projectId);
        }
        if (description != null && description.length() > MAX_DESCRIPTION_LENGTH) {
            throw new NexoraException(
                    TaskErrorCode.TASK_DESCRIPTION_TOO_LONG,
                    "任务描述长度不能超过 " + MAX_DESCRIPTION_LENGTH
                            + "，实际：" + description.length());
        }
        if (depth < 0) {
            throw new NexoraException(
                    TaskErrorCode.TASK_PATH_INVALID, "深度不能为负数：" + depth);
        }
        if ((parentId == null) != (depth == 0)) {
            // 双向蕴含：两个字段必须一致，否则「读代码的人不知道该信哪个」
            // （库层 ck_task_depth_parent 同一条规则）
            throw new NexoraException(
                    TaskErrorCode.TASK_PATH_INVALID,
                    "父任务与深度必须一致：parentId=" + parentId + "、depth=" + depth);
        }
        if (path.isPlaceholder()) {
            if (id != null) {
                // 占位路径配已分配的 id，说明「两步插入」的第二步漏执行了。
                // 这是**可被巡检发现**的异常（SELECT ... WHERE path = '/0/'），
                // 而不是静默的树节点消失
                throw new NexoraException(
                        TaskErrorCode.TASK_PATH_INVALID,
                        "占位路径 /0/ 不应出现在已持久化（id=" + id + "）的任务上");
            }
        } else {
            if (path.depth() != depth) {
                throw new NexoraException(
                        TaskErrorCode.TASK_PATH_INVALID,
                        "深度与路径段数不一致：depth=" + depth + "、path=" + path.value());
            }
            if (id != null && !path.lastSegment().equals(String.valueOf(id))) {
                throw new NexoraException(
                        TaskErrorCode.TASK_PATH_INVALID,
                        "路径末段必须等于自身 id：path=" + path.value() + "、id=" + id);
            }
        }
        requirePositiveOrNull(assigneeEmployeeId, "负责人");
        requirePositiveOrNull(reporterEmployeeId, "报告人");
        requirePositiveOrNull(cycleId, "迭代");
        requirePositiveOrNull(verifiedByEmployeeId, "确认人");

        // ── 状态与时间戳的一致性（与库层 CHECK 逐条对应）──────────────
        if ((status == TaskStatus.CANCELLED) != (cancelledAt != null)) {
            throw new NexoraException(
                    TaskErrorCode.TASK_STATUS_TRANSITION_INVALID,
                    "取消状态与取消时间必须同时成立或同时不成立，当前 status=" + status
                            + "、cancelledAt=" + cancelledAt);
        }
        if (status == TaskStatus.CANCELLED
                && (cancelledReason == null || cancelledReason.isBlank())) {
            throw new NexoraException(
                    TaskErrorCode.TASK_REASON_REQUIRED, "CANCELLED 状态必须有取消理由");
        }
        if (status.requiresCompletedStamp() != (completedAt != null)) {
            // **集合蕴含**（不是等值）：DONE 与 VERIFIED 都要求 completed_at 非空。
            // DONE 对 Bug 不是终态，但它同样代表「完成过」——库层
            // ck_task_completed_consistency 用的就是集合蕴含
            throw new NexoraException(
                    TaskErrorCode.TASK_STATUS_TRANSITION_INVALID,
                    "完成状态与完成时间必须同时成立或同时不成立，当前 status=" + status
                            + "、completedAt=" + completedAt);
        }
        if (status == TaskStatus.REOPENED
                && (reopenedAt == null || reopenReason == null || reopenReason.isBlank())) {
            // **单向蕴含**：REOPENED → IN_PROGRESS 之后 reopenedAt / reopenReason 保留，
            // 此时 status 已不是 REOPENED，所以这里只做单向检查
            throw new NexoraException(
                    TaskErrorCode.TASK_REASON_REQUIRED,
                    "REOPENED 状态必须有重新打开时间与理由");
        }
        boolean verifiedStamped = verifiedAt != null && verifiedByEmployeeId != null;
        if ((status == TaskStatus.VERIFIED) != verifiedStamped) {
            throw new NexoraException(
                    TaskErrorCode.TASK_STATUS_TRANSITION_INVALID,
                    "VERIFIED 状态与确认时间 / 确认人必须同时成立或同时不成立，当前 status="
                            + status + "、verifiedAt=" + verifiedAt
                            + "、verifiedBy=" + verifiedByEmployeeId);
        }
        if (status == TaskStatus.VERIFIED && !taskType.supportsVerification()) {
            throw new NexoraException(
                    TaskErrorCode.TASK_VERIFY_ONLY_FOR_BUG,
                    "只有缺陷任务可以进入 VERIFIED（当前类型：" + taskType + "）");
        }
        if (status == TaskStatus.REOPENED && !taskType.supportsVerification()) {
            throw new NexoraException(
                    TaskErrorCode.TASK_REOPEN_ONLY_FOR_BUG,
                    "只有缺陷任务可以进入 REOPENED（当前类型：" + taskType + "）");
        }
        if (version < 0) {
            throw new NexoraException(
                    TaskErrorCode.TASK_VERSION_CONFLICT, "乐观锁版本不能为负数：" + version);
        }
        severity = normalizeOption(severity, ALLOWED_SEVERITIES, "缺陷严重程度");
        resolution = normalizeOption(resolution, ALLOWED_RESOLUTIONS, "解决结论");
        environment = normalizeBounded(environment, MAX_ENVIRONMENT_LENGTH, "复现环境");
        reproductionSteps = normalizeBounded(
                reproductionSteps, MAX_REPRODUCTION_STEPS_LENGTH, "复现步骤");
        if (storyPoints != null && (storyPoints < 0 || storyPoints > MAX_STORY_POINTS)) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "故事点必须在 0 到 " + MAX_STORY_POINTS + " 之间，实际：" + storyPoints);
        }
    }

    /** 兼容旧 29 参构造。 */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public Task(
            Long id,
            long tenantId,
            long projectId,
            TaskCode code,
            TaskTitle title,
            String description,
            TaskType taskType,
            TaskStatus status,
            TaskPriority priority,
            Long parentId,
            TaskPath path,
            int depth,
            Long assigneeEmployeeId,
            Long reporterEmployeeId,
            Long cycleId,
            LocalDate dueDate,
            BigDecimal estimatedHours,
            Instant completedAt,
            Instant cancelledAt,
            String cancelledReason,
            Instant reopenedAt,
            String reopenReason,
            Instant verifiedAt,
            Long verifiedByEmployeeId,
            long version,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy) {
        this(id, tenantId, projectId, code, title, description, taskType, status, priority,
                parentId, path, depth, assigneeEmployeeId, reporterEmployeeId, cycleId, dueDate,
                estimatedHours, completedAt, cancelledAt, cancelledReason, reopenedAt,
                reopenReason, verifiedAt, verifiedByEmployeeId, version, createdAt, createdBy,
                updatedAt, updatedBy, null, null, null, null, null);
    }

    /**
     * 创建任务（{@code TODO}，版本 0）。
     *
     * <p><strong>路径用占位值 {@code /0/}</strong>：{@code path} 的末段必须等于自身 id，
     * 而 id 由序列在 {@code INSERT} 时生成，因此仓储走两步插入，拿到 id 后回填。
     * {@code depth} 则在创建时就确定——子任务的 depth 由父推得，
     * 与 {@code path} 的中间态无关（库层只约束「depth 与 parentId 是否为空一致」）。
     *
     * <p><strong>报告人默认 = 创建者</strong>（{@code 02-domain-model.md} §2.1）：
     * 「谁报的」在未指定时就是创建者。它是<strong>员工标识</strong>，
     * 而 {@code createdBy} 是账号标识——两者不同空间，因此不能互相推导。
     *
     * @param tenantId             租户标识
     * @param projectId            项目归属（恒非空）
     * @param code                 任务编码（由 {@code TaskCodePolicy} 生成）
     * @param title                标题
     * @param description          描述，可为 {@code null}
     * @param taskType             类型
     * @param priority             优先级，可为 {@code null}
     * @param parentId             父任务，可为 {@code null}
     * @param depth                深度（根为 0，子为父深度 + 1）
     * @param assigneeEmployeeId   负责人，可为 {@code null}
     * @param reporterEmployeeId   报告人，可为 {@code null}（为 {@code null} 时默认取创建者员工标识）
     * @param cycleId              迭代，可为 {@code null}
     * @param dueDate              截止日期，可为 {@code null}
     * @param estimatedHours       预估工时，可为 {@code null}
     * @param createdBy            创建人账号标识，可为 {@code null}
     * @param createdByEmployeeId  创建人员工标识，可为 {@code null}
     * @return 新任务
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static Task create(
            long tenantId,
            long projectId,
            TaskCode code,
            TaskTitle title,
            String description,
            TaskType taskType,
            TaskPriority priority,
            Long parentId,
            int depth,
            Long assigneeEmployeeId,
            Long reporterEmployeeId,
            Long cycleId,
            LocalDate dueDate,
            BigDecimal estimatedHours,
            String createdBy,
            Long createdByEmployeeId) {
        return create(
                tenantId, projectId, code, title, description, taskType, priority, parentId, depth,
                assigneeEmployeeId, reporterEmployeeId, cycleId, dueDate, estimatedHours,
                null, null, null, null, null, createdBy, createdByEmployeeId);
    }

    /** 创建任务（含缺陷属性与故事点）。 */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static Task create(
            long tenantId,
            long projectId,
            TaskCode code,
            TaskTitle title,
            String description,
            TaskType taskType,
            TaskPriority priority,
            Long parentId,
            int depth,
            Long assigneeEmployeeId,
            Long reporterEmployeeId,
            Long cycleId,
            LocalDate dueDate,
            BigDecimal estimatedHours,
            String severity,
            String resolution,
            String environment,
            String reproductionSteps,
            Integer storyPoints,
            String createdBy,
            Long createdByEmployeeId) {
        Instant now = Instant.now();
        Long reporter = reporterEmployeeId != null ? reporterEmployeeId : createdByEmployeeId;
        return new Task(
                null,
                tenantId,
                projectId,
                code,
                title,
                description,
                taskType,
                TaskStatus.TODO,
                priority,
                parentId,
                TaskPath.placeholder(),
                depth,
                assigneeEmployeeId,
                reporter,
                cycleId,
                dueDate,
                estimatedHours,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                0L,
                now,
                createdBy,
                now,
                createdBy,
                severity,
                resolution,
                environment,
                reproductionSteps,
                storyPoints);
    }

    /**
     * 回填持久化标识与物化路径（「两步插入」的第二步）。
     *
     * <p>仓储在 {@code INSERT ... RETURNING id} 之后调用本方法得到<strong>完整</strong>的
     * 聚合，再回填 {@code path}。返回新实例而不是改字段——聚合是不可变的。
     *
     * <p>回填后会<strong>重新执行全部不变式校验</strong>（构造器），因此
     * 「末段 = 自身 id」「{@code path.depth() == depth}」这两条在此时才第一次真正生效。
     *
     * @param persistedId 数据库生成的 id
     * @param newPath     回填后的路径（根为 {@code /id/}，子为父路径 + id + {@code /}）
     * @return 带完整标识的聚合
     * @throws NexoraException 路径与 id / depth 不一致
     */
    public Task withPersistedIdentity(long persistedId, TaskPath newPath) {
        if (newPath.isPlaceholder()) {
            throw new NexoraException(
                    TaskErrorCode.TASK_PATH_INVALID, "回填路径不能仍是占位值 /0/");
        }
        return new Task(
                persistedId, tenantId, projectId, code, title, description, taskType, status,
                priority, parentId, newPath, depth, assigneeEmployeeId, reporterEmployeeId,
                cycleId, dueDate, estimatedHours, completedAt, cancelledAt, cancelledReason,
                reopenedAt, reopenReason, verifiedAt, verifiedByEmployeeId, version,
                createdAt, createdBy, updatedAt, updatedBy,
                severity, resolution, environment, reproductionSteps, storyPoints);
    }

    // ── 7 态流转（每个方法：先校验状态 → 再校验其它不变式 → 最后产生副作用）──────

    /**
     * 开始（{@code TODO → IN_PROGRESS} 或 {@code REOPENED → IN_PROGRESS}）。
     *
     * <p>副作用：无（仅状态）。{@code REOPENED → IN_PROGRESS} 时
     * <strong>{@code reopenedAt} / {@code reopenReason} 保留</strong>——
     * 它们是历史事实（库层 {@code ck_task_reopened_consistency} 是单向蕴含，刻意如此）。
     *
     * @param operator 操作人账号标识
     * @param now      操作时间
     * @return 变更后的聚合 + 变更集
     * @throws NexoraException 状态非法
     */
    public TaskMutation start(String operator, Instant now) {
        TaskStatus target = requireTransition(TaskStatus.IN_PROGRESS);
        return mutate(
                b -> b.status(target).updatedAt(now).updatedBy(operator),
                List.of(new ChangeSet.FieldChange(FIELD_STATUS, status.name(), target.name())));
    }

    /**
     * 提交评审（{@code IN_PROGRESS → REVIEW}）。
     *
     * <p>副作用：无（仅状态）。
     *
     * @param operator 操作人账号标识
     * @param now      操作时间
     * @return 变更后的聚合 + 变更集
     * @throws NexoraException 状态非法
     */
    public TaskMutation submitReview(String operator, Instant now) {
        TaskStatus target = requireTransition(TaskStatus.REVIEW);
        return mutate(
                b -> b.status(target).updatedAt(now).updatedBy(operator),
                List.of(new ChangeSet.FieldChange(FIELD_STATUS, status.name(), target.name())));
    }

    /**
     * 完成（{@code REVIEW → DONE}）。
     *
     * <p>副作用：写 {@code completedAt}。对 Bug 而言 {@code DONE}
     * <strong>不是终态</strong>（可 {@code verify} / {@code reopen}），
     * 但 {@code completed_at} 此时必须有值（库层的集合蕴含）。
     *
     * @param operator 操作人账号标识
     * @param now      操作时间
     * @return 变更后的聚合 + 变更集
     * @throws NexoraException 状态非法
     */
    public TaskMutation complete(String operator, Instant now) {
        TaskStatus target = requireTransition(TaskStatus.DONE);
        List<ChangeSet.FieldChange> changes = new ArrayList<>();
        changes.add(new ChangeSet.FieldChange(FIELD_STATUS, status.name(), target.name()));
        changes.add(new ChangeSet.FieldChange("completedAt", null, String.valueOf(now)));
        return mutate(
                b -> b.status(target).completedAt(now).updatedAt(now).updatedBy(operator),
                changes);
    }

    /**
     * 打回（{@code REVIEW → IN_PROGRESS}）。
     *
     * <p>副作用：无（仅状态）。<strong>理由不落库</strong>——它只用于告知负责人
     * 「为什么被打回」，而「打回」这个事实本身由状态表达
     * （{@code 02-domain-model.md} §3.2 第 4 行的「副作用：无（打回）」）。
     *
     * <p><strong>理由必填</strong>：没有理由的打回等于一个更长的 {@code REVIEW}，
     * 负责人不知道该改什么。
     *
     * @param reason   打回理由（必填）
     * @param operator 操作人账号标识
     * @param now      操作时间
     * @return 变更后的聚合 + 变更集
     * @throws NexoraException 状态非法，或理由为空
     */
    public TaskMutation requestChanges(TaskReason reason, String operator, Instant now) {
        Objects.requireNonNull(reason, "打回理由不能为空");
        TaskStatus target = requireTransition(TaskStatus.IN_PROGRESS);
        return mutate(
                b -> b.status(target).updatedAt(now).updatedBy(operator),
                List.of(new ChangeSet.FieldChange(FIELD_STATUS, status.name(), target.name())));
    }

    /**
     * 取消（{@code TODO} / {@code IN_PROGRESS} / {@code REVIEW} / {@code REOPENED}
     * → {@code CANCELLED}，终态）。
     *
     * <p>副作用：写 {@code cancelledAt} + {@code cancelledReason}（必填）。
     *
     * <p><strong>注意 {@code DONE → CANCELLED} 被拒</strong>（{@code 02-domain-model.md} §3.3）：
     * {@code DONE} 不是「可取消」态；而 {@code REVIEW → CANCELLED} <strong>是允许的</strong>
     * ——两者不对称是刻意的（评审阶段还没投入实现，取消比完成更合理）。
     *
     * @param reason   取消理由（必填）
     * @param operator 操作人账号标识
     * @param now      操作时间
     * @return 变更后的聚合 + 变更集
     * @throws NexoraException 状态非法，或理由为空
     */
    public TaskMutation cancel(TaskReason reason, String operator, Instant now) {
        Objects.requireNonNull(reason, "取消理由不能为空");
        TaskStatus target = requireTransition(TaskStatus.CANCELLED);
        List<ChangeSet.FieldChange> changes = new ArrayList<>();
        changes.add(new ChangeSet.FieldChange(FIELD_STATUS, status.name(), target.name()));
        changes.add(new ChangeSet.FieldChange("cancelledReason", null, null));
        return mutate(
                b -> b.status(target)
                        .cancelledAt(now)
                        .cancelledReason(reason.value())
                        .updatedAt(now)
                        .updatedBy(operator),
                changes);
    }

    /**
     * 确认修复（{@code DONE → VERIFIED}，<strong>仅 Bug</strong>，终态）。
     *
     * <p>副作用：写 {@code verifiedAt} + {@code verifiedByEmployeeId}。
     *
     * <p><strong>四眼原则不在本方法内校验</strong>：它需要判定「确认人 ≠ 负责人」，
     * 而「同一条规则只能有一处实现」——判定在
     * {@link com.nexora.task.domain.service.TaskVerificationPolicy}，
     * 由命令服务在本方法<strong>之前</strong>调用。顺序仍是先校验后副作用。
     *
     * @param verifierEmployeeId 确认人的员工标识
     * @param operator           操作人账号标识
     * @param now                操作时间
     * @return 变更后的聚合 + 变更集
     * @throws NexoraException 状态非法、类型不是 Bug，或未指定确认人
     */
    public TaskMutation verify(Long verifierEmployeeId, String operator, Instant now) {
        if (verifierEmployeeId == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "确认修复必须指定确认人");
        }
        TaskStatus target = requireTransition(TaskStatus.VERIFIED);
        List<ChangeSet.FieldChange> changes = new ArrayList<>();
        changes.add(new ChangeSet.FieldChange(FIELD_STATUS, status.name(), target.name()));
        changes.add(new ChangeSet.FieldChange(
                "verifiedByEmployeeId", null, String.valueOf(verifierEmployeeId)));
        return mutate(
                b -> b.status(target)
                        .verifiedAt(now)
                        .verifiedByEmployeeId(verifierEmployeeId)
                        .updatedAt(now)
                        .updatedBy(operator),
                changes);
    }

    /**
     * 重新打开（{@code DONE → REOPENED}，<strong>仅 Bug</strong>）。
     *
     * <p>副作用：<strong>清空 {@code completedAt}</strong>
     * （库层 {@code ck_task_completed_consistency} 是集合蕴含：非
     * {@code DONE}/{@code VERIFIED} 就不能有完成时间），
     * 写 {@code reopenedAt} + {@code reopenReason}（必填）。
     *
     * <p>{@code REOPENED} 的<strong>全部价值</strong>就是「让回归失败这件事在状态上可见」
     * ——没有理由的 {@code REOPENED} 等于一个更长的 {@code IN_PROGRESS}
     * （{@code 02-domain-model.md} §2.4）。
     *
     * @param reason   重新打开理由（必填）
     * @param operator 操作人账号标识
     * @param now      操作时间
     * @return 变更后的聚合 + 变更集
     * @throws NexoraException 状态非法、类型不是 Bug，或理由为空
     */
    public TaskMutation reopen(TaskReason reason, String operator, Instant now) {
        Objects.requireNonNull(reason, "重新打开理由不能为空");
        TaskStatus target = requireTransition(TaskStatus.REOPENED);
        List<ChangeSet.FieldChange> changes = new ArrayList<>();
        changes.add(new ChangeSet.FieldChange(FIELD_STATUS, status.name(), target.name()));
        if (completedAt != null) {
            changes.add(new ChangeSet.FieldChange(
                    "completedAt", String.valueOf(completedAt), null));
        }
        changes.add(new ChangeSet.FieldChange("reopenReason", null, null));
        return mutate(
                b -> b.status(target)
                        .completedAt(null)
                        .reopenedAt(now)
                        .reopenReason(reason.value())
                        .updatedAt(now)
                        .updatedBy(operator),
                changes);
    }

    /**
     * 更新基本信息（{@code PATCH} 语义：<strong>未提供的字段不修改</strong>）。
     *
     * <p>变更集由<strong>本方法</strong>产生：逐字段比较当前值与 {@link TaskEditor}
     * 提供的值，只有真的变了才记一条。因此「打开详情页再保存」不会产生空变更记录
     * （{@link ChangeSet#isEmpty()} 为 {@code true} 时命令服务不写库）。
     *
     * <p><strong>描述只记「变了」</strong>：{@code description} 的
     * {@code oldValue} / {@code newValue} 都是 {@code null}——
     * 描述可能 20000 字符，写进 {@code varchar(512)} 会被截断，
     * 截断后的「旧值」比没有更误导。
     *
     * <p><strong>类型变更仅当 {@code status = TODO}</strong>（不变式 16）：
     * 类型决定状态机（{@code supportsVerification}），改了类型会让
     * 「已经走过的状态」与类型不一致。库层 CHECK 看不到「旧值」，
     * 因此这条<strong>只能由领域层</strong>保证。
     *
     * <p><strong>只读状态拒绝</strong>：{@code CANCELLED} / {@code VERIFIED}
     * 的任务所有写操作都返回 {@code TASK_STATUS_TRANSITION_INVALID}（409）。
     *
     * @param editor   修改意图（含「哪些字段被提供」）
     * @param operator 操作人账号标识
     * @param now      操作时间
     * @return 变更后的聚合 + 变更集
     * @throws NexoraException 任务处于只读状态，或非 {@code TODO} 时改类型
     */
    public TaskMutation updateBasicInfo(TaskEditor editor, String operator, Instant now) {
        requireNotReadOnly("更新基本信息");
        List<ChangeSet.FieldChange> changes = new ArrayList<>();
        Builder builder = new Builder(this);

        if (editor.isPresent(TaskEditor.FIELD_TITLE) && editor.title() != null) {
            TaskTitle candidate = new TaskTitle(editor.title());
            if (!candidate.equals(title)) {
                changes.add(new ChangeSet.FieldChange(
                        TaskEditor.FIELD_TITLE, title.value(), candidate.value()));
                builder.title(candidate);
            }
        }

        if (editor.isPresent(TaskEditor.FIELD_DESCRIPTION)
                && !Objects.equals(editor.description(), description)) {
            // 描述用「提供了且值变了」判定；两个值都记 null（脱敏）
            changes.add(new ChangeSet.FieldChange(TaskEditor.FIELD_DESCRIPTION, null, null));
            builder.description(editor.description());
        }

        if (editor.isPresent(TaskEditor.FIELD_PRIORITY)) {
            TaskPriority candidate =
                    editor.priority() == null ? null : new TaskPriority(editor.priority());
            if (!Objects.equals(candidate, priority)) {
                changes.add(new ChangeSet.FieldChange(
                        TaskEditor.FIELD_PRIORITY,
                        priority == null ? null : priority.code(),
                        candidate == null ? null : candidate.code()));
                builder.priority(candidate);
            }
        }

        if (editor.isPresent(TaskEditor.FIELD_TASK_TYPE) && editor.taskType() != null
                && editor.taskType() != taskType) {
            if (status != TaskStatus.TODO) {
                throw new NexoraException(
                        TaskErrorCode.TASK_TYPE_CHANGE_NOT_ALLOWED,
                        "只有 TODO 状态的任务可以修改类型（当前状态：" + status + "）");
            }
            changes.add(new ChangeSet.FieldChange(
                    TaskEditor.FIELD_TASK_TYPE, taskType.name(), editor.taskType().name()));
            builder.taskType(editor.taskType());
        }

        if (editor.isPresent(TaskEditor.FIELD_ASSIGNEE_EMPLOYEE_ID)
                && !Objects.equals(editor.assigneeEmployeeId(), assigneeEmployeeId)) {
            // 负责人变更是高危动作：命令服务需要额外写一条 highRisk 审计
            changes.add(new ChangeSet.FieldChange(
                    TaskEditor.FIELD_ASSIGNEE_EMPLOYEE_ID,
                    assigneeEmployeeId == null ? null : String.valueOf(assigneeEmployeeId),
                    editor.assigneeEmployeeId() == null
                            ? null : String.valueOf(editor.assigneeEmployeeId())));
            builder.assigneeEmployeeId(editor.assigneeEmployeeId());
        }

        if (editor.isPresent(TaskEditor.FIELD_CYCLE_ID)
                && !Objects.equals(editor.cycleId(), cycleId)) {
            changes.add(new ChangeSet.FieldChange(
                    TaskEditor.FIELD_CYCLE_ID,
                    cycleId == null ? null : String.valueOf(cycleId),
                    editor.cycleId() == null ? null : String.valueOf(editor.cycleId())));
            builder.cycleId(editor.cycleId());
        }

        if (editor.isPresent(TaskEditor.FIELD_DUE_DATE)
                && !Objects.equals(editor.dueDate(), dueDate)) {
            changes.add(new ChangeSet.FieldChange(
                    TaskEditor.FIELD_DUE_DATE,
                    dueDate == null ? null : String.valueOf(dueDate),
                    editor.dueDate() == null ? null : String.valueOf(editor.dueDate())));
            builder.dueDate(editor.dueDate());
        }

        if (editor.isPresent(TaskEditor.FIELD_ESTIMATED_HOURS)) {
            EstimatedHours candidate = editor.estimatedHours() == null
                    ? null : new EstimatedHours(editor.estimatedHours());
            BigDecimal candidateValue = candidate == null ? null : candidate.value();
            if (!Objects.equals(candidateValue, estimatedHours)) {
                changes.add(new ChangeSet.FieldChange(
                        TaskEditor.FIELD_ESTIMATED_HOURS,
                        estimatedHours == null ? null : estimatedHours.toPlainString(),
                        candidateValue == null ? null : candidateValue.toPlainString()));
                builder.estimatedHours(candidateValue);
            }
        }

        if (editor.isPresent(TaskEditor.FIELD_SEVERITY)) {
            String candidate = normalizeOption(editor.severity(), ALLOWED_SEVERITIES, "缺陷严重程度");
            if (!Objects.equals(candidate, severity)) {
                changes.add(new ChangeSet.FieldChange(TaskEditor.FIELD_SEVERITY, severity, candidate));
                builder.severity(candidate);
            }
        }

        if (editor.isPresent(TaskEditor.FIELD_RESOLUTION)) {
            String candidate = normalizeOption(editor.resolution(), ALLOWED_RESOLUTIONS, "解决结论");
            if (!Objects.equals(candidate, resolution)) {
                changes.add(new ChangeSet.FieldChange(TaskEditor.FIELD_RESOLUTION, resolution, candidate));
                builder.resolution(candidate);
            }
        }

        if (editor.isPresent(TaskEditor.FIELD_ENVIRONMENT)) {
            String candidate = normalizeBounded(
                    editor.environment(), MAX_ENVIRONMENT_LENGTH, "复现环境");
            if (!Objects.equals(candidate, environment)) {
                changes.add(new ChangeSet.FieldChange(
                        TaskEditor.FIELD_ENVIRONMENT, environment, candidate));
                builder.environment(candidate);
            }
        }

        if (editor.isPresent(TaskEditor.FIELD_REPRODUCTION_STEPS)) {
            String candidate = normalizeBounded(
                    editor.reproductionSteps(), MAX_REPRODUCTION_STEPS_LENGTH, "复现步骤");
            if (!Objects.equals(candidate, reproductionSteps)) {
                changes.add(new ChangeSet.FieldChange(
                        TaskEditor.FIELD_REPRODUCTION_STEPS, null, null));
                builder.reproductionSteps(candidate);
            }
        }

        if (editor.isPresent(TaskEditor.FIELD_STORY_POINTS)
                && !Objects.equals(editor.storyPoints(), storyPoints)) {
            changes.add(new ChangeSet.FieldChange(
                    TaskEditor.FIELD_STORY_POINTS,
                    storyPoints == null ? null : String.valueOf(storyPoints),
                    editor.storyPoints() == null ? null : String.valueOf(editor.storyPoints())));
            builder.storyPoints(editor.storyPoints());
        }

        return mutate(builder.updatedAt(now).updatedBy(operator), changes);
    }

    /**
     * 移动任务（改父）。
     *
     * <p><strong>层级校验不在本方法内</strong>：环检测 / 树深 / 跨项目需要看到父与子树，
     * 由 {@link com.nexora.task.domain.service.TaskHierarchyPolicy#checkMove}
     * 在命令服务里<strong>先</strong>执行；本方法只负责在校验通过后改字段。
     * 后代的 {@code path} 前缀替换由仓储的批量 SQL 完成（同一事务）。
     *
     * @param newParentId 新父 id，{@code null} 表示提升为根
     * @param newPath     新路径（根为 {@code /id/}，子为父路径 + id + {@code /}）
     * @param newDepth    新深度（根为 0）
     * @param operator    操作人账号标识
     * @param now         操作时间
     * @return 变更后的聚合 + 变更集
     * @throws NexoraException 任务处于只读状态，或新路径与父 / 深度不一致
     */
    public TaskMutation move(
            Long newParentId, TaskPath newPath, int newDepth, String operator, Instant now) {
        requireNotReadOnly("移动任务");
        Objects.requireNonNull(newPath, "新路径不能为空");
        if ((newParentId == null) != (newDepth == 0)) {
            throw new NexoraException(
                    TaskErrorCode.TASK_PATH_INVALID,
                    "新父与深度必须一致：newParentId=" + newParentId + "、newDepth=" + newDepth);
        }
        if (newPath.depth() != newDepth) {
            throw new NexoraException(
                    TaskErrorCode.TASK_PATH_INVALID,
                    "新深度与路径段数不一致：newDepth=" + newDepth + "、newPath=" + newPath.value());
        }
        List<ChangeSet.FieldChange> changes = new ArrayList<>();
        changes.add(new ChangeSet.FieldChange(
                "parentId", parentId == null ? null : String.valueOf(parentId),
                newParentId == null ? null : String.valueOf(newParentId)));
        changes.add(new ChangeSet.FieldChange("path", path.value(), newPath.value()));
        changes.add(new ChangeSet.FieldChange(
                "depth", String.valueOf(depth), String.valueOf(newDepth)));
        return mutate(
                b -> b.parentId(newParentId)
                        .path(newPath)
                        .depth(newDepth)
                        .updatedAt(now)
                        .updatedBy(operator),
                changes);
    }

    // ── 派生判断 ──────────────────────────────────────────────────────

    /**
     * 是否为根任务。
     *
     * @return 无父返回 {@code true}
     */
    public boolean isRoot() {
        return parentId == null;
    }

    /**
     * 是否只读（{@code CANCELLED} / {@code VERIFIED}）。
     *
     * @return 只读返回 {@code true}
     */
    public boolean isReadOnly() {
        return status.readOnly();
    }

    /**
     * 是否尚未回填物化路径（创建事务的中间态）。
     *
     * @return 未回填返回 {@code true}
     */
    public boolean isPathPending() {
        return path.isPlaceholder();
    }

    /**
     * 子树前缀（供仓储的 {@code LIKE :prefix || '%'} 使用，<strong>带尾斜杠</strong>）。
     *
     * @return 子树前缀
     */
    public String subtreePrefix() {
        return path.subtreePrefix();
    }

    /**
     * 当前允许的动作清单（<strong>供 API 响应与前端按钮渲染</strong>）。
     *
     * <p>委托给 {@link TaskStatusPolicy#allowedActions}——动作清单<strong>只有一处</strong>
     * 实现，前端不判断状态、不维护第二份流转表。
     *
     * @return 允许的动作名集合
     */
    public Set<String> allowedActions() {
        return STATUS_POLICY.allowedActions(status, taskType);
    }

    // ── 内部 ─────────────────────────────────────────────────────────

    /**
     * 状态机校验（<strong>必须最先调用</strong>）。
     *
     * @param target 目标状态
     * @return {@code target}
     * @throws NexoraException 流转非法，或类型不支持该目标状态
     */
    private TaskStatus requireTransition(TaskStatus target) {
        return STATUS_POLICY.requireTransition(status, target, taskType);
    }

    /**
     * 只读状态拒绝写操作。
     *
     * @param action 动作描述，用于错误信息
     * @throws NexoraException 任务处于 {@code CANCELLED} / {@code VERIFIED}
     */
    private void requireNotReadOnly(String action) {
        if (status.readOnly()) {
            throw new NexoraException(
                    TaskErrorCode.TASK_STATUS_TRANSITION_INVALID,
                    "任务处于 " + status + " 状态（只读），不允许" + action);
        }
    }

    /**
     * 可空引用标识必须为正数。
     *
     * @param value 标识，可为 {@code null}
     * @param field 字段描述
     * @throws NexoraException 非 {@code null} 且非正数
     */
    private static void requirePositiveOrNull(Long value, String field) {
        if (value != null && value <= 0) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, field + "标识必须为正数：" + value);
        }
    }

    private static String normalizeOption(String raw, Set<String> allowed, String field) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String normalized = raw.trim().toUpperCase(java.util.Locale.ROOT);
        if (!allowed.contains(normalized)) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    field + "取值非法：" + raw + "（允许值：" + String.join(", ", allowed) + "）");
        }
        return normalized;
    }

    private static String normalizeBounded(String raw, int maxLength, String field) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.length() > maxLength) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    field + "长度不能超过 " + maxLength + "，实际：" + trimmed.length());
        }
        return trimmed;
    }

    /**
     * 用 {@link Builder} 应用变更并打包变更集。
     *
     * <p>所有流转方法都经由本方法返回——它保证「校验通过之后才构造新实例」，
     * 且新实例会重新执行全部不变式校验（构造器），因此不可能返回一个非法状态。
     *
     * @param mutator 变更应用函数
     * @param changes 变更集内容
     * @return 变更后的聚合 + 变更集
     */
    private TaskMutation mutate(Consumer<Builder> mutator, List<ChangeSet.FieldChange> changes) {
        Builder builder = new Builder(this);
        mutator.accept(builder);
        return mutate(builder, changes);
    }

    /**
     * 用已填好字段的 {@link Builder} 打包变更集。
     *
     * <p><strong>为什么需要这个重载</strong>：{@code updateBasicInfo} 的
     * 「先逐字段比较、再决定改不改」无法写成一个 lambda——它的有效值是在
     * 若干个 {@code if} 分支里逐步确定的，而 Java 的 lambda
     * <strong>只能捕获最终变量</strong>。直接构造 {@code Builder} 则让
     * 「哪些字段被改成了什么」只有一份表达。
     *
     * @param builder 已填好字段的构造器
     * @param changes 变更集内容
     * @return 变更后的聚合 + 变更集
     */
    private TaskMutation mutate(Builder builder, List<ChangeSet.FieldChange> changes) {
        return new TaskMutation(builder.build(), new ChangeSet(changes));
    }

    /**
     * 任务的可变构造器（仅供本聚合的变更方法使用）。
     *
     * <p><strong>为什么需要它</strong>：聚合有 29 个组件，而一次变更通常只改 2–4 个。
     * 直接调用 29 个位置参数的构造器<strong>无法自证正确</strong>（把
     * {@code completedAt} 与 {@code cancelledAt} 写反了编译器不会报错），
     * 而按字段名逐个赋值把「改了哪几个字段」写在了调用点上。
     *
     * <p>它是 {@code private} 的嵌套类：可变状态<strong>不离开</strong>聚合边界，
     * 对外暴露的仍是不可变 record。
     */
    private static final class Builder {

        private Long id;
        private long tenantId;
        private long projectId;
        private TaskCode code;
        private TaskTitle title;
        private String description;
        private TaskType taskType;
        private TaskStatus status;
        private TaskPriority priority;
        private Long parentId;
        private TaskPath path;
        private int depth;
        private Long assigneeEmployeeId;
        private Long reporterEmployeeId;
        private Long cycleId;
        private LocalDate dueDate;
        private BigDecimal estimatedHours;
        private Instant completedAt;
        private Instant cancelledAt;
        private String cancelledReason;
        private Instant reopenedAt;
        private String reopenReason;
        private Instant verifiedAt;
        private Long verifiedByEmployeeId;
        private long version;
        private Instant createdAt;
        private String createdBy;
        private Instant updatedAt;
        private String updatedBy;
        private String severity;
        private String resolution;
        private String environment;
        private String reproductionSteps;
        private Integer storyPoints;

        Builder(Task source) {
            this.id = source.id();
            this.tenantId = source.tenantId();
            this.projectId = source.projectId();
            this.code = source.code();
            this.title = source.title();
            this.description = source.description();
            this.taskType = source.taskType();
            this.status = source.status();
            this.priority = source.priority();
            this.parentId = source.parentId();
            this.path = source.path();
            this.depth = source.depth();
            this.assigneeEmployeeId = source.assigneeEmployeeId();
            this.reporterEmployeeId = source.reporterEmployeeId();
            this.cycleId = source.cycleId();
            this.dueDate = source.dueDate();
            this.estimatedHours = source.estimatedHours();
            this.completedAt = source.completedAt();
            this.cancelledAt = source.cancelledAt();
            this.cancelledReason = source.cancelledReason();
            this.reopenedAt = source.reopenedAt();
            this.reopenReason = source.reopenReason();
            this.verifiedAt = source.verifiedAt();
            this.verifiedByEmployeeId = source.verifiedByEmployeeId();
            this.version = source.version();
            this.createdAt = source.createdAt();
            this.createdBy = source.createdBy();
            this.updatedAt = source.updatedAt();
            this.updatedBy = source.updatedBy();
            this.severity = source.severity();
            this.resolution = source.resolution();
            this.environment = source.environment();
            this.reproductionSteps = source.reproductionSteps();
            this.storyPoints = source.storyPoints();
        }

        Builder status(TaskStatus value) {
            this.status = value;
            return this;
        }

        Builder title(TaskTitle value) {
            this.title = value;
            return this;
        }

        Builder description(String value) {
            this.description = value;
            return this;
        }

        Builder taskType(TaskType value) {
            this.taskType = value;
            return this;
        }

        Builder priority(TaskPriority value) {
            this.priority = value;
            return this;
        }

        Builder parentId(Long value) {
            this.parentId = value;
            return this;
        }

        Builder path(TaskPath value) {
            this.path = value;
            return this;
        }

        Builder depth(int value) {
            this.depth = value;
            return this;
        }

        Builder assigneeEmployeeId(Long value) {
            this.assigneeEmployeeId = value;
            return this;
        }

        Builder cycleId(Long value) {
            this.cycleId = value;
            return this;
        }

        Builder dueDate(LocalDate value) {
            this.dueDate = value;
            return this;
        }

        Builder estimatedHours(BigDecimal value) {
            this.estimatedHours = value;
            return this;
        }

        Builder completedAt(Instant value) {
            this.completedAt = value;
            return this;
        }

        Builder cancelledAt(Instant value) {
            this.cancelledAt = value;
            return this;
        }

        Builder cancelledReason(String value) {
            this.cancelledReason = value;
            return this;
        }

        Builder reopenedAt(Instant value) {
            this.reopenedAt = value;
            return this;
        }

        Builder reopenReason(String value) {
            this.reopenReason = value;
            return this;
        }

        Builder verifiedAt(Instant value) {
            this.verifiedAt = value;
            return this;
        }

        Builder verifiedByEmployeeId(Long value) {
            this.verifiedByEmployeeId = value;
            return this;
        }

        Builder updatedAt(Instant value) {
            this.updatedAt = value;
            return this;
        }

        Builder updatedBy(String value) {
            this.updatedBy = value;
            return this;
        }

        Builder severity(String value) {
            this.severity = value;
            return this;
        }

        Builder resolution(String value) {
            this.resolution = value;
            return this;
        }

        Builder environment(String value) {
            this.environment = value;
            return this;
        }

        Builder reproductionSteps(String value) {
            this.reproductionSteps = value;
            return this;
        }

        Builder storyPoints(Integer value) {
            this.storyPoints = value;
            return this;
        }

        Task build() {
            return new Task(
                    id, tenantId, projectId, code, title, description, taskType, status,
                    priority, parentId, path, depth, assigneeEmployeeId, reporterEmployeeId,
                    cycleId, dueDate, estimatedHours, completedAt, cancelledAt, cancelledReason,
                    reopenedAt, reopenReason, verifiedAt, verifiedByEmployeeId, version,
                    createdAt, createdBy, updatedAt, updatedBy,
                    severity, resolution, environment, reproductionSteps, storyPoints);
        }
    }
}

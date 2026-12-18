package com.nexora.task.adapter.output.persistence;

import static com.nexora.task.adapter.output.persistence.entity.table.TaskEntityTableDef.TASK_ENTITY;
import static com.nexora.task.adapter.output.persistence.entity.table.TaskRequirementLinkEntityTableDef.TASK_REQUIREMENT_LINK_ENTITY;

import com.mybatisflex.core.query.QueryCondition;
import com.mybatisflex.core.query.QueryMethods;
import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.task.adapter.output.persistence.entity.TaskEntity;
import com.nexora.task.adapter.output.persistence.mapper.TaskMapper;
import com.nexora.task.domain.TaskErrorCode;
import com.nexora.task.domain.model.Task;
import com.nexora.task.domain.model.TaskCode;
import com.nexora.task.domain.model.TaskPath;
import com.nexora.task.domain.model.TaskPriority;
import com.nexora.task.domain.model.TaskQuery;
import com.nexora.task.domain.model.TaskStatus;
import com.nexora.task.domain.model.TaskTitle;
import com.nexora.task.domain.model.TaskType;
import com.nexora.task.domain.model.TaskVisibility;
import com.nexora.task.domain.repository.TaskRepository;
import com.nexora.task.domain.repository.TaskRepository.AssigneeOverviewRow;
import com.nexora.task.domain.repository.TaskRepository.TaskOverviewRows;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * 任务仓储实现（MyBatis-Flex）。
 *
 * <p><strong>所有查询都带 {@code tenant_id}</strong>：{@link #scoped} 是
 * 「租户 + 可见性」的唯一入口，新增查询只要复用它就不可能漏带租户——
 * 这类遗漏不会报错，只会静默读到别人的数据。
 *
 * <p><strong>可见性过滤在 SQL 里完成</strong>：{@link TaskVisibility} 的三个分支
 * 被翻译成 SQL 条件，而不是「先查全量再在 Java 里 {@code if (!visible)}」。
 * 后者会让分页的 {@code total} 与条目数不一致、在两次调用之间产生
 * 「项目被转走」的窗口，而且极易漏写。
 *
 * <p><strong>前缀匹配一律用 {@code likeLeft}</strong>：MyBatis-Flex 的
 * {@code likeLeft(x)} 生成 {@code LIKE 'x%'}（前缀匹配），{@code likeRight(x)}
 * 生成 {@code LIKE '%x'}（后缀匹配）。用错方向<strong>不报错</strong>，
 * 只会让子树查询静默返回空集。物化路径还额外要求<strong>尾斜杠</strong>：
 * {@code '/1/5%'} 会命中 {@code '/1/50/'}，把无关任务的路径改坏
 * （M06 的 {@code department_path}、M07 的 {@code requirement.path} 踩过同一个坑）。
 *
 * <p><strong>★ 计数与列表各自新建 wrapper</strong>（M05 的 O-26 教训）：
 * {@code selectCountByQuery} 会临时改写查询列，但<strong>保留 ORDER BY</strong>——
 * PostgreSQL 拒绝 {@code SELECT COUNT(*) ... ORDER BY}。复用带排序的 wrapper
 * 会让列表接口直接 500。{@link #countChildren} 与 {@link #countByProject}
 * 也只建不带排序的 wrapper。
 *
 * <p><strong>一处刻意的例外</strong>：{@link #moveSubtree} 用 {@link JdbcTemplate}
 * 写原生 SQL。原因见该方法的注释——批量前缀替换需要
 * {@code substring(path from n)}，这不是「实体字段赋值」能表达的形状，
 * 而用 {@code replace(path, old, new)} 会替换<strong>所有</strong>出现，
 * 与「前缀拼接」语义不符。
 */
@Repository
public class TaskRepositoryImpl implements TaskRepository {

    private final TaskMapper taskMapper;

    private final JdbcTemplate jdbcTemplate;

    /**
     * 构造仓储实现。
     *
     * @param taskMapper   任务 Mapper
     * @param jdbcTemplate JDBC 模板（仅用于批量前缀替换）
     */
    public TaskRepositoryImpl(TaskMapper taskMapper, JdbcTemplate jdbcTemplate) {
        this.taskMapper = taskMapper;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public Task insert(Task task) {
        TaskEntity entity = toEntity(task);
        // 第一步：以占位路径 '/0/' 插入并拿到 id。
        // '/0/' 是**格式合法但语义非法**的中间态，库层刻意不拒绝它——
        // 若用 NULL 占位，漏执行第二步时会被索引跳过、无迹可寻；
        // 用 '/0/' 则可以用 SELECT ... WHERE path = '/0/' 巡检出来
        entity.setPath(TaskPath.placeholder().value());
        taskMapper.insert(entity);
        Long persistedId = entity.getId();
        if (persistedId == null) {
            throw new NexoraException(
                    TaskErrorCode.TASK_PATH_INVALID,
                    "插入任务后未取到数据库生成的 id，无法回填物化路径");
        }
        // 第二步：在同一事务内回填真实路径（根为 /id/，子为父路径 + id + /）
        TaskPath persistedPath = task.parentId() == null
                ? TaskPath.root(persistedId)
                : TaskPath.childOf(
                        requireParentPath(task.tenantId(), task.parentId()), persistedId);
        TaskEntity patch = new TaskEntity();
        patch.setPath(persistedPath.value());
        taskMapper.updateByQuery(patch, true, QueryWrapper.create()
                .where(TASK_ENTITY.ID.eq(persistedId))
                .and(TASK_ENTITY.TENANT_ID.eq(task.tenantId())));
        // withPersistedIdentity 会重新执行全部不变式校验（「末段 = 自身 id」
        // 「path.depth() == depth」这两条到此时才第一次真正生效）
        return task.withPersistedIdentity(persistedId, persistedPath);
    }

    @Override
    public boolean update(Task task, long expectedVersion) {
        if (task.id() == null) {
            // 没有 id 时 eq(null) 会被 MyBatis-Flex 当成「条件不生效」直接忽略，
            // 于是 WHERE 只剩 tenant_id + version——一次更新会改掉本租户内所有
            // 版本号相同的任务，且不报错。必须在这里拦下
            throw new IllegalArgumentException("乐观锁更新必须携带任务标识（id 不能为空）");
        }
        TaskEntity entity = toEntity(task);
        // 版本递增写在 SET 里：在 WHERE ... AND version = ? 的保护下，
        // 「Java 里算新值」与「SQL 的 version = version + 1」等价（不匹配就影响 0 行），
        // 而把新值算在 Java 里可以让「期望版本」与「写入版本」在同一处可见。
        // 聚合携带的 version 始终是加载时的值，不会被就地修改
        entity.setVersion(expectedVersion + 1);
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TASK_ENTITY.ID.eq(task.id()))
                .and(TASK_ENTITY.TENANT_ID.eq(task.tenantId()))
                .and(TASK_ENTITY.VERSION.eq(expectedVersion));
        // ignoreNulls = false：reopen 要清空 completed_at、move 要把 parent_id 置空。
        // 跳过 null 字段会让这些「清空」变成静默无效操作
        return taskMapper.updateByQuery(entity, false, wrapper) > 0;
    }

    @Override
    public int moveSubtree(
            long tenantId, TaskPath oldPrefix, TaskPath newPrefix, int depthDelta, long excludeId) {
        assertTrailingSlash(oldPrefix.value(), "旧路径前缀");
        assertTrailingSlash(newPrefix.value(), "新路径前缀");
        // 用 substring(path from n) 而不是 replace(path, old, new)：
        // replace 会替换**所有**出现，而前缀拼接是精确的（仓储接口的约定）。
        // 这里必须走原生 SQL：path = 前缀 || 剩余部分 不是「实体字段赋值」的形状，
        // QueryWrapper 的 update 只能写固定值。
        // ★ 同时递增 version：这是批量写，不递增会让并发的「改这个子任务」请求
        //   带着旧的 version 更新成功（乐观锁失效）
        return jdbcTemplate.update(
                "UPDATE project.task"
                        + " SET path = ? || substring(path from ?),"
                        + " depth = depth + ?,"
                        + " version = version + 1"
                        + " WHERE tenant_id = ?"
                        + " AND path LIKE ?"
                        + " AND id <> ?",
                newPrefix.value(),
                oldPrefix.value().length() + 1,
                depthDelta,
                tenantId,
                oldPrefix.value() + "%",
                excludeId);
    }

    @Override
    public Optional<Task> findByIdVisible(
            long tenantId, long taskId, TaskVisibility visibility) {
        QueryWrapper wrapper = scoped(tenantId, visibility).and(TASK_ENTITY.ID.eq(taskId));
        return Optional.ofNullable(taskMapper.selectOneByQuery(wrapper))
                .map(TaskRepositoryImpl::toDomain);
    }

    @Override
    public PageSlice<Task> listVisible(
            long tenantId, TaskQuery query, TaskVisibility visibility) {
        // 计数与列表用**同一组条件**，否则「列表有 3 条、总数说 10 条」。
        // 两次都新建 wrapper：selectCountByQuery 会临时改写查询列
        long total = taskMapper.selectCountByQuery(listWrapper(tenantId, query, visibility));
        QueryWrapper listWrapper = listWrapper(tenantId, query, visibility)
                // 排序由后端固定为「最近活跃优先」；id 参与排序是为了给同一 updated_at
                // 的多条任务一个稳定顺序，否则分页时它们可能重复或遗漏
                .orderBy(TASK_ENTITY.UPDATED_AT.desc(), TASK_ENTITY.ID.desc())
                .limit(query.offset(), query.pageSize());
        List<Task> items = taskMapper.selectListByQuery(listWrapper).stream()
                .map(TaskRepositoryImpl::toDomain)
                .toList();
        return new PageSlice<>(items, total, query.pageNumber(), query.pageSize());
    }

    @Override
    public List<Task> findSubtree(long tenantId, String pathPrefix, boolean includeSelf) {
        assertTrailingSlash(pathPrefix, "子树前缀");
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TASK_ENTITY.TENANT_ID.eq(tenantId))
                // likeLeft 生成 LIKE '前缀%'。用 likeRight 会生成 LIKE '%前缀'，
                // 整棵子树会静默变成空集，且不报任何错
                .and(TASK_ENTITY.PATH.likeLeft(pathPrefix));
        if (!includeSelf) {
            // 自身的 path 恰好等于前缀（物化路径的末段是自身 id），按值排除即可
            wrapper.and(TASK_ENTITY.PATH.ne(pathPrefix));
        }
        // 按 path 升序：父路径是子路径的前缀，因此父子天然相邻
        wrapper.orderBy(TASK_ENTITY.PATH.asc());
        return taskMapper.selectListByQuery(wrapper).stream()
                .map(TaskRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public List<Task> findChildren(long tenantId, long parentId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TASK_ENTITY.TENANT_ID.eq(tenantId))
                .and(TASK_ENTITY.PARENT_ID.eq(parentId))
                .orderBy(TASK_ENTITY.ID.asc());
        return taskMapper.selectListByQuery(wrapper).stream()
                .map(TaskRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public int countChildren(long tenantId, long parentId) {
        // 刻意不在任务表上放 child_count 冗余列：派生计数会与真实数据漂移，
        // 且需要跨聚合事务更新。
        // ★ 只建一个**不带 ORDER BY** 的 wrapper（M05 的 O-26）：
        //   计数查询加上 ORDER BY 会被 PostgreSQL 拒绝
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TASK_ENTITY.TENANT_ID.eq(tenantId))
                .and(TASK_ENTITY.PARENT_ID.eq(parentId));
        return (int) taskMapper.selectCountByQuery(wrapper);
    }

    @Override
    public int subtreeHeight(long tenantId, TaskPath rootPath) {
        // 子树包含自身（'/1/2/' LIKE '/1/2/%' 成立，% 可以匹配空串），
        // 因此「最深后代的深度 − 根路径深度」就是高度（没有后代时为 0）
        QueryWrapper wrapper = QueryWrapper.create()
                .select(QueryMethods.max(TASK_ENTITY.DEPTH))
                .where(TASK_ENTITY.TENANT_ID.eq(tenantId))
                .and(TASK_ENTITY.PATH.likeLeft(rootPath.subtreePrefix()));
        Integer maxDepth = taskMapper.selectObjectByQueryAs(wrapper, Integer.class);
        return maxDepth == null ? 0 : maxDepth - rootPath.depth();
    }

    @Override
    public boolean existsByProjectAndCode(long tenantId, long projectId, String code) {
        // 应用层的检查只为给出可读的冲突信息；真正的唯一性由库层 uk_task_code
        // 保证——并发创建时「先查后插」会漏
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TASK_ENTITY.TENANT_ID.eq(tenantId))
                .and(TASK_ENTITY.PROJECT_ID.eq(projectId))
                .and(TASK_ENTITY.CODE.eq(code));
        return taskMapper.selectCountByQuery(wrapper) > 0L;
    }

    @Override
    public TaskOverviewRows overviewByProject(long tenantId, long projectId) {
        String sql = "SELECT COUNT(*) total,"
                + " COUNT(*) FILTER (WHERE status IN ('DONE','VERIFIED')) completed,"
                + " COUNT(*) FILTER (WHERE due_date < CURRENT_DATE"
                + " AND status NOT IN ('DONE','CANCELLED','VERIFIED')) overdue,"
                + " assignee_employee_id,"
                + " COUNT(*) assignee_total,"
                + " COUNT(*) FILTER (WHERE status IN ('DONE','VERIFIED')) assignee_completed,"
                + " COUNT(*) FILTER (WHERE due_date < CURRENT_DATE"
                + " AND status NOT IN ('DONE','CANCELLED','VERIFIED')) assignee_overdue"
                + " FROM project.task WHERE tenant_id = ? AND project_id = ?"
                + " GROUP BY assignee_employee_id ORDER BY assignee_employee_id";
        List<AssigneeOverviewRow> rows = jdbcTemplate.query(sql, (result, rowNum) ->
                new AssigneeOverviewRow(
                        result.getObject("assignee_employee_id", Long.class),
                        result.getLong("assignee_total"),
                        result.getLong("assignee_completed"),
                        result.getLong("assignee_overdue")), tenantId, projectId);
        String totalsSql = "SELECT COUNT(*) total,"
                + " COUNT(*) FILTER (WHERE status IN ('DONE','VERIFIED')) completed,"
                + " COUNT(*) FILTER (WHERE due_date < CURRENT_DATE"
                + " AND status NOT IN ('DONE','CANCELLED','VERIFIED')) overdue"
                + " FROM project.task WHERE tenant_id = ? AND project_id = ?";
        return jdbcTemplate.queryForObject(totalsSql, (result, rowNum) ->
                new TaskOverviewRows(
                        result.getLong("total"), result.getLong("completed"),
                        result.getLong("overdue"), rows), tenantId, projectId);
    }

    @Override
    public long countByProject(long tenantId, long projectId, TaskStatus status) {
        // ★ 本方法只建一个**不带 ORDER BY** 的 wrapper（M05 的 O-26 教训）
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TASK_ENTITY.TENANT_ID.eq(tenantId))
                .and(TASK_ENTITY.PROJECT_ID.eq(projectId));
        if (status != null) {
            wrapper.and(TASK_ENTITY.STATUS.eq(status.name()));
        }
        return taskMapper.selectCountByQuery(wrapper);
    }

    @Override
    public Optional<Task> findById(long tenantId, long taskId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TASK_ENTITY.TENANT_ID.eq(tenantId))
                .and(TASK_ENTITY.ID.eq(taskId));
        return Optional.ofNullable(taskMapper.selectOneByQuery(wrapper))
                .map(TaskRepositoryImpl::toDomain);
    }

    @Override
    public List<Task> findAllByIds(long tenantId, Collection<Long> taskIds) {
        if (taskIds == null || taskIds.isEmpty()) {
            // 不能把空集合交给 in()：那会生成 IN ()，多数数据库直接语法错误
            return List.of();
        }
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TASK_ENTITY.TENANT_ID.eq(tenantId))
                .and(TASK_ENTITY.ID.in(taskIds));
        return taskMapper.selectListByQuery(wrapper).stream()
                .map(TaskRepositoryImpl::toDomain)
                .toList();
    }

    /**
     * 「租户 + 可见性」这个所有读方法都必须有的下界。
     *
     * @param tenantId   租户标识
     * @param visibility 可见性条件
     * @return 查询包装器
     */
    private static QueryWrapper scoped(long tenantId, TaskVisibility visibility) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TASK_ENTITY.TENANT_ID.eq(tenantId));
        applyVisibility(wrapper, visibility);
        return wrapper;
    }

    /**
     * 把可见性条件追加到查询上（三分支，见 {@link TaskVisibility} 的类注释）。
     *
     * <p>分支 B 的 {@code OR} 组由 MyBatis-Flex 自动加括号（{@code and()} 连接一个
     * 含 {@code OR} 的条件时会生成 {@code AND (...)}），不会退化成
     * {@code (tenant AND project IN ...) OR assignee = ?} 而<strong>跨租户泄露</strong>。
     *
     * @param wrapper    查询包装器
     * @param visibility 可见性条件
     */
    private static void applyVisibility(QueryWrapper wrapper, TaskVisibility visibility) {
        if (visibility.unrestricted()) {
            // 分支 A：本租户全部任务，不加附加条件
            return;
        }
        QueryCondition condition = null;
        // 分支 B 的项目集合。分支 C（truncated）时**去掉**项目分支，
        // 只保留「我相关的」——这是可见性收窄，方向指向「看得少」
        if (!visibility.truncated() && !visibility.projectIds().isEmpty()) {
            condition = TASK_ENTITY.PROJECT_ID.in(visibility.projectIds());
        }
        QueryCondition self = selfCondition(visibility);
        if (self != null) {
            condition = condition == null ? self : condition.or(self);
        }
        // 受限且没有任何可用分支（如 TaskVisibility.none()）→ 1 = 0
        wrapper.and(condition == null ? QueryMethods.raw("1 = 0") : condition);
    }

    /**
     * 「我相关的」两个分支：我提的、我负责的。
     *
     * <p><strong>两个 {@code OR} 分支为什么必须存在</strong>：
     * 缺 {@code reporter_employee_id} 会让「我提的 Bug 但我不在项目里」在列表里消失；
     * 缺 {@code assignee_employee_id} 会让「我是负责人但不在项目里」（跨部门协作）
     * 的任务消失。
     *
     * <p>{@code selfEmployeeId} 为 {@code null} 时<strong>必须跳过</strong>该分支：
     * 把 {@code assignee_employee_id = NULL} 写进条件在 SQL 三值逻辑下恒为
     * {@code UNKNOWN}，会让整个 {@code OR} 部分失效。
     *
     * @param visibility 可见性条件
     * @return 条件；员工标识不可用时返回 {@code null}
     */
    private static QueryCondition selfCondition(TaskVisibility visibility) {
        if (!visibility.matchesSelfEmployee()) {
            return null;
        }
        QueryCondition assignee =
                TASK_ENTITY.ASSIGNEE_EMPLOYEE_ID.eq(visibility.selfEmployeeId());
        QueryCondition reporter =
                TASK_ENTITY.REPORTER_EMPLOYEE_ID.eq(visibility.selfEmployeeId());
        return assignee.or(reporter);
    }

    /**
     * 「租户 + 可见性 + 过滤条件」的完整条件（不含排序与分页）。
     *
     * <p>计数与列表共用它，保证 {@code PageSlice.total} 与条目数来自同一组条件。
     *
     * @param tenantId   租户标识
     * @param query      查询条件
     * @param visibility 可见性条件
     * @return 查询包装器
     */
    private static QueryWrapper listWrapper(
            long tenantId, TaskQuery query, TaskVisibility visibility) {
        QueryWrapper wrapper = scoped(tenantId, visibility);
        if (!query.statuses().isEmpty()) {
            wrapper.and(TASK_ENTITY.STATUS.in(
                    query.statuses().stream().map(Enum::name).toList()));
        }
        if (!query.types().isEmpty()) {
            wrapper.and(TASK_ENTITY.TASK_TYPE.in(
                    query.types().stream().map(Enum::name).toList()));
        }
        if (!query.priorities().isEmpty()) {
            wrapper.and(TASK_ENTITY.PRIORITY.in(query.priorities()));
        }
        if (query.assigneeEmployeeId() != null) {
            wrapper.and(TASK_ENTITY.ASSIGNEE_EMPLOYEE_ID.eq(query.assigneeEmployeeId()));
        }
        if (query.reporterEmployeeId() != null) {
            wrapper.and(TASK_ENTITY.REPORTER_EMPLOYEE_ID.eq(query.reporterEmployeeId()));
        }
        if (query.projectId() != null) {
            wrapper.and(TASK_ENTITY.PROJECT_ID.eq(query.projectId()));
        }
        if (query.cycleId() != null) {
            wrapper.and(TASK_ENTITY.CYCLE_ID.eq(query.cycleId()));
        }
        if (query.requirementId() != null) {
            wrapper.and(TASK_ENTITY.ID.in(QueryWrapper.create()
                    .select(TASK_REQUIREMENT_LINK_ENTITY.TASK_ID)
                    .from(TASK_REQUIREMENT_LINK_ENTITY)
                    .where(TASK_REQUIREMENT_LINK_ENTITY.TENANT_ID.eq(tenantId))
                    .and(TASK_REQUIREMENT_LINK_ENTITY.REQUIREMENT_ID.eq(query.requirementId()))));
        }
        if (query.keyword() != null) {
            // 契约要求 ILIKE（大小写不敏感）。MyBatis-Flex 的 like 生成的是 LIKE，
            // 在 PostgreSQL 下区分大小写——搜索 "nex" 会漏掉 "Nexora"，且不报错
            wrapper.and(QueryMethods.raw("title ILIKE ?", "%" + query.keyword() + "%"));
        }
        if (query.dueAfter() != null) {
            wrapper.and(TASK_ENTITY.DUE_DATE.ge(query.dueAfter()));
        }
        if (query.dueBefore() != null) {
            wrapper.and(TASK_ENTITY.DUE_DATE.le(query.dueBefore()));
        }
        if (query.mine()) {
            // mine 只表达「只看我相关的」，标识从可见性里取——它是本方法签名里
            // 唯一的「当前操作人」来源。员工标识不可用时退化为 1 = 0（看得少）
            QueryCondition mine = selfCondition(visibility);
            wrapper.and(mine == null ? QueryMethods.raw("1 = 0") : mine);
        }
        return wrapper;
    }

    /**
     * 读取父任务的物化路径（「两步插入」的第二步需要它）。
     *
     * <p>父任务必然存在（库层 {@code fk_task_parent} 会在插入时拒绝悬空引用），
     * 走到「不存在」说明父子关系在同一事务里被别的路径改过——此时直接失败，
     * 而不是拼出一个错误的路径。
     *
     * @param tenantId 租户标识
     * @param parentId 父任务标识
     * @return 父任务的物化路径
     */
    private TaskPath requireParentPath(long tenantId, long parentId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TASK_ENTITY.TENANT_ID.eq(tenantId))
                .and(TASK_ENTITY.ID.eq(parentId));
        TaskEntity parent = taskMapper.selectOneByQuery(wrapper);
        if (parent == null) {
            throw new NexoraException(
                    TaskErrorCode.TASK_PATH_INVALID,
                    "父任务不存在，无法拼接物化路径：parentId=" + parentId);
        }
        return new TaskPath(parent.getPath());
    }

    /**
     * 前缀必须以 {@code '/'} 结尾。
     *
     * <p>没有尾斜杠时 {@code '/1/5'} 会同时命中 {@code '/1/50/'}：在子树查询里表现为
     * 「多查到无关任务」，在批量前缀替换里表现为「把无关任务的 path 改坏」——
     * 后者<strong>不报错</strong>，只在后续查询时表现为「某些任务从树里消失了」。
     *
     * @param prefix 前缀
     * @param field  字段描述，用于错误信息
     * @throws IllegalArgumentException 前缀为空或不以 {@code '/'} 结尾
     */
    private static void assertTrailingSlash(String prefix, String field) {
        if (prefix == null || !prefix.endsWith("/")) {
            throw new IllegalArgumentException(
                    field + "必须以 '/' 结尾，否则会误匹配相邻编号（'/1/5' 命中 '/1/50/'）：" + prefix);
        }
    }

    private static TaskEntity toEntity(Task task) {
        TaskEntity entity = new TaskEntity();
        entity.setId(task.id());
        entity.setTenantId(task.tenantId());
        entity.setProjectId(task.projectId());
        entity.setCode(task.code().value());
        entity.setTitle(task.title().value());
        entity.setDescription(task.description());
        entity.setTaskType(task.taskType().name());
        entity.setStatus(task.status().name());
        entity.setPriority(task.priority() == null ? null : task.priority().code());
        entity.setParentId(task.parentId());
        entity.setPath(task.path().value());
        entity.setDepth(task.depth());
        entity.setAssigneeEmployeeId(task.assigneeEmployeeId());
        entity.setReporterEmployeeId(task.reporterEmployeeId());
        entity.setCycleId(task.cycleId());
        entity.setDueDate(task.dueDate());
        entity.setEstimatedHours(task.estimatedHours());
        entity.setCompletedAt(task.completedAt());
        entity.setCancelledAt(task.cancelledAt());
        entity.setCancelledReason(task.cancelledReason());
        entity.setReopenedAt(task.reopenedAt());
        entity.setReopenReason(task.reopenReason());
        entity.setVerifiedAt(task.verifiedAt());
        entity.setVerifiedByEmployeeId(task.verifiedByEmployeeId());
        entity.setVersion(task.version());
        entity.setCreatedAt(task.createdAt());
        entity.setCreatedBy(task.createdBy());
        entity.setUpdatedAt(task.updatedAt());
        entity.setUpdatedBy(task.updatedBy());
        entity.setSeverity(task.severity());
        entity.setResolution(task.resolution());
        entity.setEnvironment(task.environment());
        entity.setReproductionSteps(task.reproductionSteps());
        entity.setStoryPoints(task.storyPoints());
        return entity;
    }

    private static Task toDomain(TaskEntity entity) {
        return new Task(
                entity.getId(),
                entity.getTenantId() == null ? 0L : entity.getTenantId(),
                entity.getProjectId() == null ? 0L : entity.getProjectId(),
                new TaskCode(entity.getCode()),
                new TaskTitle(entity.getTitle()),
                entity.getDescription(),
                TaskType.valueOf(entity.getTaskType()),
                TaskStatus.valueOf(entity.getStatus()),
                // 优先级只校验格式，不校验「是否在字典里」——历史数据必须能读出来
                // （租户删掉某个字典项之后，旧任务仍要能加载）
                entity.getPriority() == null ? null : new TaskPriority(entity.getPriority()),
                entity.getParentId(),
                new TaskPath(entity.getPath()),
                entity.getDepth() == null ? 0 : entity.getDepth(),
                entity.getAssigneeEmployeeId(),
                entity.getReporterEmployeeId(),
                entity.getCycleId(),
                entity.getDueDate(),
                entity.getEstimatedHours(),
                entity.getCompletedAt(),
                entity.getCancelledAt(),
                entity.getCancelledReason(),
                entity.getReopenedAt(),
                entity.getReopenReason(),
                entity.getVerifiedAt(),
                entity.getVerifiedByEmployeeId(),
                entity.getVersion() == null ? 0L : entity.getVersion(),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy(),
                entity.getSeverity(),
                entity.getResolution(),
                entity.getEnvironment(),
                entity.getReproductionSteps(),
                entity.getStoryPoints());
    }
}

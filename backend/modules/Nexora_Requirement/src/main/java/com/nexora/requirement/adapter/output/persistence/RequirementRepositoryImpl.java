package com.nexora.requirement.adapter.output.persistence;

import static com.nexora.requirement.adapter.output.persistence.entity.table.RequirementEntityTableDef.REQUIREMENT_ENTITY;

import com.mybatisflex.core.query.QueryCondition;
import com.mybatisflex.core.query.QueryMethods;
import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.requirement.adapter.output.persistence.entity.RequirementEntity;
import com.nexora.requirement.adapter.output.persistence.mapper.RequirementMapper;
import com.nexora.requirement.domain.RequirementErrorCode;
import com.nexora.requirement.domain.model.Requirement;
import com.nexora.requirement.domain.model.RequirementCode;
import com.nexora.requirement.domain.model.RequirementPath;
import com.nexora.requirement.domain.model.RequirementPriority;
import com.nexora.requirement.domain.model.RequirementQuery;
import com.nexora.requirement.domain.model.RequirementStatus;
import com.nexora.requirement.domain.model.RequirementTitle;
import com.nexora.requirement.domain.model.RequirementType;
import com.nexora.requirement.domain.model.RequirementVisibility;
import com.nexora.requirement.domain.repository.RequirementRepository;
import java.time.Instant;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * 需求仓储实现（MyBatis-Flex）。
 *
 * <p><strong>所有查询都带 {@code tenant_id}</strong>：{@link #scoped} 是「租户 + 可见性」
 * 的唯一入口，新增查询只要复用它就不可能漏带租户——这类遗漏不会报错，
 * 只会静默读到别人的数据。
 *
 * <p><strong>可见性过滤在 SQL 里完成</strong>：{@link RequirementVisibility} 的三个分支
 * 被翻译成 SQL 条件，而不是「先查全量再在 Java 里 {@code if (!visible)}」。
 * 后者会让分页的 {@code total} 与条目数不一致、在两次调用之间产生「项目被转走」的窗口，
 * 而且极易漏写。
 *
 * <p><strong>前缀匹配一律用 {@code likeLeft}</strong>：MyBatis-Flex 的
 * {@code likeLeft(x)} 生成 {@code LIKE 'x%'}（前缀匹配），{@code likeRight(x)}
 * 生成 {@code LIKE '%x'}（后缀匹配）。用错方向<strong>不报错</strong>，
 * 只会让子树查询静默返回空集。物化路径还额外要求<strong>尾斜杠</strong>：
 * {@code '/1/5%'} 会命中 {@code '/1/50/'}，把无关需求的路径改坏（M06 的
 * {@code department_path} 踩过同一个坑，本模块复用同一道防线）。
 *
 * <p><strong>一处刻意的例外</strong>：{@link #updatePathPrefix} 用
 * {@link JdbcTemplate} 写原生 SQL。原因见该方法的注释——批量前缀替换需要
 * {@code substring(path from n)}，这不是「实体字段赋值」能表达的形状，
 * 而用 {@code replace(path, old, new)} 会替换**所有**出现，与「前缀拼接」语义不符。
 */
@Repository
public class RequirementRepositoryImpl implements RequirementRepository {

    private final RequirementMapper requirementMapper;

    private final JdbcTemplate jdbcTemplate;

    /**
     * 构造仓储实现。
     *
     * @param requirementMapper 需求 Mapper
     * @param jdbcTemplate      JDBC 模板（仅用于批量前缀替换）
     */
    public RequirementRepositoryImpl(RequirementMapper requirementMapper, JdbcTemplate jdbcTemplate) {
        this.requirementMapper = requirementMapper;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public Requirement insert(Requirement requirement) {
        RequirementEntity entity = toEntity(requirement);
        // 第一步：以占位路径 '/0/' 插入并拿到 id（决策 D53）。
        // '/0/' 是**格式合法但语义非法**的中间态，库层刻意不拒绝它——
        // 若用 NULL 占位，漏执行第二步时会被索引跳过、无迹可寻；
        // 用 '/0/' 则可以用 SELECT ... WHERE path = '/0/' 巡检出来
        entity.setPath(RequirementPath.placeholder().value());
        requirementMapper.insert(entity);
        Long persistedId = entity.getId();
        if (persistedId == null) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_PATH_INVALID,
                    "插入需求后未取到数据库生成的 id，无法回填物化路径");
        }
        // 第二步：在同一事务内回填真实路径（根为 /id/，子为父路径 + id + /）
        RequirementPath persistedPath = requirement.parentId() == null
                ? RequirementPath.root(persistedId)
                : RequirementPath.childOf(
                        requireParentPath(requirement.tenantId(), requirement.parentId()), persistedId);
        RequirementEntity patch = new RequirementEntity();
        patch.setPath(persistedPath.value());
        requirementMapper.updateByQuery(patch, true, QueryWrapper.create()
                .where(REQUIREMENT_ENTITY.ID.eq(persistedId))
                .and(REQUIREMENT_ENTITY.TENANT_ID.eq(requirement.tenantId())));
        // withPersistedIdentity 会重新执行全部不变式校验（「末段 = 自身 id」
        // 「段数 − 1 = depth」这两条到此时才第一次真正生效）
        return requirement.withPersistedIdentity(persistedId, persistedPath);
    }

    @Override
    public boolean update(Requirement requirement, long expectedVersion) {
        if (requirement.id() == null) {
            // 没有 id 时 eq(null) 会被 MyBatis-Flex 当成「条件不生效」直接忽略，
            // 于是 WHERE 只剩 tenant_id + version——一次更新会改掉本租户内所有
            // 版本号相同的需求，且不报错。必须在这里拦下
            throw new IllegalArgumentException("乐观锁更新必须携带需求标识（id 不能为空）");
        }
        RequirementEntity entity = toEntity(requirement);
        // 版本递增写在 SET 里，而不是用 SQL 的 version = version + 1：
        // 两者在 WHERE ... AND version = ? 的保护下等价（不匹配就影响 0 行），
        // 而把新值算在 Java 里可以让「期望版本」与「写入版本」在同一处可见。
        // 聚合携带的 version 始终是加载时的值，不会被就地修改
        entity.setVersion(expectedVersion + 1);
        QueryWrapper wrapper = QueryWrapper.create()
                .where(REQUIREMENT_ENTITY.ID.eq(requirement.id()))
                .and(REQUIREMENT_ENTITY.TENANT_ID.eq(requirement.tenantId()))
                .and(REQUIREMENT_ENTITY.VERSION.eq(expectedVersion));
        // ignoreNulls = false：reopen 要清空 completed_at、resubmit 要清空 reject_reason、
        // move 要把 parent_id 置空。跳过 null 字段会让这些「清空」变成静默无效操作
        return requirementMapper.updateByQuery(entity, false, wrapper) > 0;
    }

    @Override
    public int updatePathPrefix(
            long tenantId, String oldPrefix, String newPrefix, int depthDelta, long excludeId) {
        assertTrailingSlash(oldPrefix, "旧路径前缀");
        assertTrailingSlash(newPrefix, "新路径前缀");
        // 用 substring(path from n) 而不是 replace(path, old, new)：
        // replace 会替换**所有**出现，而前缀拼接是精确的（仓储接口的约定）。
        // 这里必须走原生 SQL：path = 前缀 || 剩余部分 不是「实体字段赋值」的形状，
        // QueryWrapper 的 update 只能写固定值
        return jdbcTemplate.update(
                "UPDATE project.requirement"
                        + " SET path = ? || substring(path from ?),"
                        + " depth = depth + ?,"
                        + " version = version + 1"
                        + " WHERE tenant_id = ?"
                        + " AND path LIKE ?"
                        + " AND id <> ?",
                newPrefix,
                oldPrefix.length() + 1,
                depthDelta,
                tenantId,
                oldPrefix + "%",
                excludeId);
    }

    /**
     * <strong>无法实现</strong>：本方法在当前表结构下抛
     * {@link UnsupportedOperationException}，不返回任何结果。
     *
     * <p><strong>为什么无法实现</strong>：{@code V700} 的两条 CHECK 把「取消」这个状态
     * 与它的时间戳、理由绑成了双向蕴含——
     * <pre>
     * ck_requirement_cancelled_consistency : (status = 'CANCELLED') = (cancelled_at IS NOT NULL)
     * ck_requirement_cancelled_reason      : status &lt;&gt; 'CANCELLED' OR cancelled_reason 非空
     * </pre>
     * 而本方法的入参只有 {@code tenantId / ids / from / to / at}：{@code at} 的语义是
     * {@code cancelledAt}（见接口注释），因此它<strong>只能</strong>用于「批量改到
     * {@code CANCELLED}」；而 {@code cancelled_reason} 没有任何来源。少了理由这一列，
     * 两条 CHECK 必然被违反——写进去只会得到一条「约束违反」的数据库异常，
     * 而不是一次成功的级联取消。
     *
     * <p><strong>刻意不做的两种「绕过」</strong>：① 私自往接口里加 {@code reason} 参数
     * ——仓储接口是领域层的契约，改它属于越界；② 私自给 {@code cancelled_reason}
     * 编一个占位值——取消理由会展示给用户，编造它比失败更糟。
     *
     * <p><strong>解除条件（满足其一即可）</strong>：
     * <ol>
     *   <li>仓储接口增加 {@code String reason} 参数，本方法即可按
     *       {@code status = to, cancelled_at = at, cancelled_reason = reason} 实现；</li>
     *   <li>或迁移脚本放宽 {@code ck_requirement_cancelled_reason}
     *       （但这会让「取消必须有理由」这条产品规则在库层失去兜底）。</li>
     * </ol>
     *
     * <p><strong>当前调用方不受影响</strong>：级联取消的正确路径是命令服务对每个未终态
     * 后代逐条调用 {@code Requirement.cancel(reason, ...)}（每条都能带上父需求的理由、
     * 逐条写变更记录与审计），这条路径不经过本方法。
     *
     * @throws UnsupportedOperationException 无条件抛出
     */
    @Override
    public int updateStatusBatch(
            long tenantId, Collection<Long> ids, RequirementStatus from, RequirementStatus to,
            Instant at) {
        throw new UnsupportedOperationException(
                "批量改状态无法实现：ck_requirement_cancelled_reason 要求 status = 'CANCELLED' 时"
                        + " cancelled_reason 非空，而本方法没有携带理由的参数；"
                        + "且 at 的语义（cancelledAt）决定了它只能用于取消。"
                        + "解除条件：仓储接口增加 reason 参数，或迁移脚本放宽该 CHECK。"
                        + "参数：tenantId=" + tenantId + "、ids=" + ids
                        + "、from=" + from + "、to=" + to + "、at=" + at);
    }

    @Override
    public Optional<Requirement> findByIdVisible(
            long tenantId, long id, RequirementVisibility visibility) {
        QueryWrapper wrapper = scoped(tenantId, visibility).and(REQUIREMENT_ENTITY.ID.eq(id));
        return Optional.ofNullable(requirementMapper.selectOneByQuery(wrapper))
                .map(RequirementRepositoryImpl::toDomain);
    }

    @Override
    public PageSlice<Requirement> listVisible(
            long tenantId, RequirementQuery query, RequirementVisibility visibility) {
        // 计数与列表用**同一组条件**，否则「列表有 3 条、总数说 10 条」。
        // 两次都新建 wrapper：selectCountByQuery 会临时改写查询列
        long total = requirementMapper.selectCountByQuery(listWrapper(tenantId, query, visibility));
        QueryWrapper listWrapper = listWrapper(tenantId, query, visibility)
                // 排序由后端固定为「最近活跃优先」；id 参与排序是为了给同一 updated_at
                // 的多条需求一个稳定顺序，否则分页时它们可能重复或遗漏
                .orderBy(REQUIREMENT_ENTITY.UPDATED_AT.desc(), REQUIREMENT_ENTITY.ID.desc())
                .limit(query.offset(), query.pageSize());
        List<Requirement> items = requirementMapper.selectListByQuery(listWrapper).stream()
                .map(RequirementRepositoryImpl::toDomain)
                .toList();
        return new PageSlice<>(items, total, query.pageNumber(), query.pageSize());
    }

    @Override
    public List<Requirement> findSubtree(long tenantId, String pathPrefix, boolean includeSelf) {
        assertTrailingSlash(pathPrefix, "子树前缀");
        QueryWrapper wrapper = QueryWrapper.create()
                .where(REQUIREMENT_ENTITY.TENANT_ID.eq(tenantId))
                // likeLeft 生成 LIKE '前缀%'。用 likeRight 会生成 LIKE '%前缀'，
                // 整棵子树会静默变成空集，且不报任何错
                .and(REQUIREMENT_ENTITY.PATH.likeLeft(pathPrefix));
        if (!includeSelf) {
            // 自身的 path 恰好等于前缀（物化路径的末段是自身 id），按值排除即可
            wrapper.and(REQUIREMENT_ENTITY.PATH.ne(pathPrefix));
        }
        // 按 path 升序：父路径是子路径的前缀，因此父子天然相邻
        wrapper.orderBy(REQUIREMENT_ENTITY.PATH.asc());
        return requirementMapper.selectListByQuery(wrapper).stream()
                .map(RequirementRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public List<Requirement> findChildren(long tenantId, long parentId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(REQUIREMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(REQUIREMENT_ENTITY.PARENT_ID.eq(parentId))
                .orderBy(REQUIREMENT_ENTITY.ID.asc());
        return requirementMapper.selectListByQuery(wrapper).stream()
                .map(RequirementRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public int countChildren(long tenantId, long parentId) {
        // 刻意不在需求表上放 child_count 冗余列：派生计数会与真实数据漂移，
        // 且需要跨聚合事务更新（03-database-design.md §3.2）
        QueryWrapper wrapper = QueryWrapper.create()
                .where(REQUIREMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(REQUIREMENT_ENTITY.PARENT_ID.eq(parentId));
        return (int) requirementMapper.selectCountByQuery(wrapper);
    }

    @Override
    public Map<Long, Integer> countChildrenByParents(long tenantId, Collection<Long> parentIds) {
        if (parentIds == null || parentIds.isEmpty()) {
            return Map.of();
        }
        String placeholders = String.join(",", Collections.nCopies(parentIds.size(), "?"));
        Object[] args = new Object[parentIds.size() + 1];
        args[0] = tenantId;
        int idx = 1;
        for (Long id : parentIds) {
            args[idx++] = id;
        }
        Map<Long, Integer> counts = new LinkedHashMap<>();
        jdbcTemplate.query(
                "SELECT parent_id, COUNT(*) AS cnt FROM project.requirement"
                        + " WHERE tenant_id = ? AND parent_id IN (" + placeholders + ")"
                        + " GROUP BY parent_id",
                rs -> {
                    counts.put(rs.getLong("parent_id"), rs.getInt("cnt"));
                },
                args);
        return counts;
    }

    @Override
    public List<Requirement> findNotDoneChildren(long tenantId, long parentId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(REQUIREMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(REQUIREMENT_ENTITY.PARENT_ID.eq(parentId))
                .and(REQUIREMENT_ENTITY.STATUS.notIn(
                        RequirementStatus.DONE.name(), RequirementStatus.CANCELLED.name()))
                .orderBy(REQUIREMENT_ENTITY.ID.asc());
        return requirementMapper.selectListByQuery(wrapper).stream()
                .map(RequirementRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public int subtreeHeight(long tenantId, RequirementPath rootPath) {
        // 子树包含自身（'/1/2/' LIKE '/1/2/%' 成立，% 可以匹配空串），
        // 因此「最深后代的深度 − 根路径深度」就是高度（没有后代时为 0）
        QueryWrapper wrapper = QueryWrapper.create()
                .select(QueryMethods.max(REQUIREMENT_ENTITY.DEPTH))
                .where(REQUIREMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(REQUIREMENT_ENTITY.PATH.likeLeft(rootPath.subtreePrefix()));
        Integer maxDepth = requirementMapper.selectObjectByQueryAs(wrapper, Integer.class);
        return maxDepth == null ? 0 : maxDepth - rootPath.depth();
    }

    @Override
    public boolean existsByCode(long tenantId, String code) {
        // 应用层的检查只为给出可读的冲突信息；真正的唯一性由库层 uk_requirement_code
        // 保证——并发创建时「先查后插」会漏
        QueryWrapper wrapper = QueryWrapper.create()
                .where(REQUIREMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(REQUIREMENT_ENTITY.CODE.eq(code));
        return requirementMapper.selectCountByQuery(wrapper) > 0L;
    }

    @Override
    public Optional<Requirement> findById(long tenantId, long id) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(REQUIREMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(REQUIREMENT_ENTITY.ID.eq(id));
        return Optional.ofNullable(requirementMapper.selectOneByQuery(wrapper))
                .map(RequirementRepositoryImpl::toDomain);
    }

    @Override
    public List<Requirement> findAllByIds(long tenantId, Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            // 不能把空集合交给 in()：那会生成 IN ()，多数数据库直接语法错误
            return List.of();
        }
        QueryWrapper wrapper = QueryWrapper.create()
                .where(REQUIREMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(REQUIREMENT_ENTITY.ID.in(ids));
        return requirementMapper.selectListByQuery(wrapper).stream()
                .map(RequirementRepositoryImpl::toDomain)
                .toList();
    }

    /**
     * 「租户 + 可见性」这个所有读方法都必须有的下界。
     *
     * @param tenantId   租户标识
     * @param visibility 可见性条件
     * @return 查询包装器
     */
    private static QueryWrapper scoped(long tenantId, RequirementVisibility visibility) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(REQUIREMENT_ENTITY.TENANT_ID.eq(tenantId));
        applyVisibility(wrapper, visibility);
        return wrapper;
    }

    /**
     * 把可见性条件追加到查询上（三分支，见 {@link RequirementVisibility} 的类注释）。
     *
     * <p>分支 B 的 {@code OR} 组由 MyBatis-Flex 自动加括号（{@code and()} 连接一个
     * 含 {@code OR} 的条件时会生成 {@code AND (...)}），不会退化成
     * {@code (tenant AND project IN ...) OR created_by = ?} 而<strong>跨租户泄露</strong>。
     *
     * @param wrapper    查询包装器
     * @param visibility 可见性条件
     */
    private static void applyVisibility(QueryWrapper wrapper, RequirementVisibility visibility) {
        if (visibility.unrestricted()) {
            // 分支 A：本租户全部需求，不加附加条件
            return;
        }
        QueryCondition condition = null;
        // 分支 B 的项目集合。分支 C（truncated）时**去掉**项目分支，
        // 只保留「我相关的」——这是可见性收窄，方向指向「看得少」
        if (!visibility.truncated() && !visibility.projectIds().isEmpty()) {
            condition = REQUIREMENT_ENTITY.PROJECT_ID.in(visibility.projectIds());
        }
        QueryCondition self = selfCondition(visibility);
        if (self != null) {
            condition = condition == null ? self : condition.or(self);
        }
        // 受限且没有任何可用分支（如 RequirementVisibility.none()）→ 1 = 0
        wrapper.and(condition == null ? QueryMethods.raw("1 = 0") : condition);
    }

    /**
     * 「我相关的」两个分支：我提的、我负责的。
     *
     * <p>{@code selfEmployeeId} 为 {@code null} 时<strong>必须跳过</strong>该分支：
     * 把 {@code owner_employee_id = NULL} 写进条件在 SQL 三值逻辑下恒为 {@code UNKNOWN}，
     * 会让整个 {@code OR} 部分失效。
     *
     * @param visibility 可见性条件
     * @return 条件；两个标识都不可用时返回 {@code null}
     */
    private static QueryCondition selfCondition(RequirementVisibility visibility) {
        QueryCondition condition = null;
        if (visibility.matchesSelfUser()) {
            condition = REQUIREMENT_ENTITY.CREATED_BY.eq(visibility.selfUserId());
        }
        if (visibility.matchesSelfEmployee()) {
            QueryCondition owner =
                    REQUIREMENT_ENTITY.OWNER_EMPLOYEE_ID.eq(visibility.selfEmployeeId());
            condition = condition == null ? owner : condition.or(owner);
        }
        return condition;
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
            long tenantId, RequirementQuery query, RequirementVisibility visibility) {
        QueryWrapper wrapper = scoped(tenantId, visibility);
        if (!query.statuses().isEmpty()) {
            wrapper.and(REQUIREMENT_ENTITY.STATUS.in(
                    query.statuses().stream().map(Enum::name).toList()));
        }
        if (!query.types().isEmpty()) {
            wrapper.and(REQUIREMENT_ENTITY.REQUIREMENT_TYPE.in(
                    query.types().stream().map(Enum::name).toList()));
        }
        if (!query.priorities().isEmpty()) {
            wrapper.and(REQUIREMENT_ENTITY.PRIORITY.in(query.priorities()));
        }
        if (query.ownerEmployeeId() != null) {
            wrapper.and(REQUIREMENT_ENTITY.OWNER_EMPLOYEE_ID.eq(query.ownerEmployeeId()));
        }
        if (query.projectId() != null) {
            wrapper.and(REQUIREMENT_ENTITY.PROJECT_ID.eq(query.projectId()));
        }
        if (query.keyword() != null) {
            // 契约要求 ILIKE（大小写不敏感）。MyBatis-Flex 的 like 生成的是 LIKE，
            // 在 PostgreSQL 下区分大小写——搜索 "nex" 会漏掉 "Nexora"，且不报错
            wrapper.and(QueryMethods.raw("title ILIKE ?", "%" + query.keyword() + "%"));
        }
        if (query.dueAfter() != null) {
            wrapper.and(REQUIREMENT_ENTITY.DUE_DATE.ge(query.dueAfter()));
        }
        if (query.dueBefore() != null) {
            wrapper.and(REQUIREMENT_ENTITY.DUE_DATE.le(query.dueBefore()));
        }
        if (query.mine()) {
            // mine 只表达「只看我相关的」，标识从可见性里取——它是本方法签名里
            // 唯一的「当前操作人」来源。两个标识都不可用时退化为 1 = 0（看得少）
            QueryCondition mine = selfCondition(visibility);
            wrapper.and(mine == null ? QueryMethods.raw("1 = 0") : mine);
        }
        return wrapper;
    }

    /**
     * 读取父需求的物化路径（「两步插入」的第二步需要它）。
     *
     * <p>父需求必然存在（库层 {@code fk_requirement_parent} 会在插入时拒绝悬空引用），
     * 走到「不存在」说明父子关系在同一事务里被别的路径改过——此时直接失败，
     * 而不是拼出一个错误的路径。
     *
     * @param tenantId 租户标识
     * @param parentId 父需求标识
     * @return 父需求的物化路径
     */
    private RequirementPath requireParentPath(long tenantId, long parentId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(REQUIREMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(REQUIREMENT_ENTITY.ID.eq(parentId));
        RequirementEntity parent = requirementMapper.selectOneByQuery(wrapper);
        if (parent == null) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_PATH_INVALID,
                    "父需求不存在，无法拼接物化路径：parentId=" + parentId);
        }
        return new RequirementPath(parent.getPath());
    }

    /**
     * 前缀必须以 {@code '/'} 结尾。
     *
     * <p>没有尾斜杠时 {@code '/1/5'} 会同时命中 {@code '/1/50/'}：在子树查询里表现为
     * 「多查到无关需求」，在批量前缀替换里表现为「把无关需求的 path 改坏」——
     * 后者<strong>不报错</strong>，只在后续查询时表现为「某些需求从树里消失了」。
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

    private static RequirementEntity toEntity(Requirement requirement) {
        RequirementEntity entity = new RequirementEntity();
        entity.setId(requirement.id());
        entity.setTenantId(requirement.tenantId());
        entity.setProjectId(requirement.projectId());
        entity.setCode(requirement.code().value());
        entity.setTitle(requirement.title().value());
        entity.setDescription(requirement.description());
        entity.setRequirementType(requirement.requirementType().name());
        entity.setStatus(requirement.status().name());
        entity.setPriority(requirement.priority() == null ? null : requirement.priority().code());
        entity.setParentId(requirement.parentId());
        entity.setPath(requirement.path().value());
        entity.setDepth(requirement.depth());
        entity.setOwnerEmployeeId(requirement.ownerEmployeeId());
        entity.setDueDate(requirement.dueDate());
        entity.setCreatedByEmployeeId(requirement.createdByEmployeeId());
        entity.setSubmittedAt(requirement.submittedAt());
        entity.setApprovedAt(requirement.approvedAt());
        entity.setRejectReason(requirement.rejectReason());
        entity.setCompletedAt(requirement.completedAt());
        entity.setCancelledAt(requirement.cancelledAt());
        entity.setCancelledReason(requirement.cancelledReason());
        entity.setVersion(requirement.version());
        entity.setCreatedAt(requirement.createdAt());
        entity.setCreatedBy(requirement.createdBy());
        entity.setUpdatedAt(requirement.updatedAt());
        entity.setUpdatedBy(requirement.updatedBy());
        entity.setAcceptanceCriteria(requirement.acceptanceCriteria());
        entity.setStoryPoints(requirement.storyPoints());
        return entity;
    }

    private static Requirement toDomain(RequirementEntity entity) {
        return new Requirement(
                entity.getId(),
                entity.getTenantId() == null ? 0L : entity.getTenantId(),
                entity.getProjectId(),
                new RequirementCode(entity.getCode()),
                new RequirementTitle(entity.getTitle()),
                entity.getDescription(),
                RequirementType.valueOf(entity.getRequirementType()),
                RequirementStatus.valueOf(entity.getStatus()),
                // 优先级只校验格式，不校验「是否在字典里」——历史数据必须能读出来
                // （租户删掉某个字典项之后，旧需求仍要能加载）
                entity.getPriority() == null ? null : new RequirementPriority(entity.getPriority()),
                entity.getParentId(),
                new RequirementPath(entity.getPath()),
                entity.getDepth() == null ? 0 : entity.getDepth(),
                entity.getOwnerEmployeeId(),
                entity.getDueDate(),
                entity.getCreatedByEmployeeId(),
                entity.getSubmittedAt(),
                entity.getApprovedAt(),
                entity.getRejectReason(),
                entity.getCompletedAt(),
                entity.getCancelledAt(),
                entity.getCancelledReason(),
                entity.getVersion() == null ? 0L : entity.getVersion(),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy(),
                entity.getAcceptanceCriteria(),
                entity.getStoryPoints());
    }
}

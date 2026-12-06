package com.nexora.project.adapter.output.persistence;

import static com.nexora.project.adapter.output.persistence.entity.table.ProjectEntityTableDef.PROJECT_ENTITY;
import static com.nexora.project.adapter.output.persistence.entity.table.ProjectMemberEntityTableDef.PROJECT_MEMBER_ENTITY;

import com.mybatisflex.core.query.QueryCondition;
import com.mybatisflex.core.query.QueryMethods;
import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.project.adapter.output.persistence.entity.ProjectEntity;
import com.nexora.project.adapter.output.persistence.mapper.ProjectMapper;
import com.nexora.project.domain.model.MemberStatus;
import com.nexora.project.domain.model.Project;
import com.nexora.project.domain.model.ProjectCode;
import com.nexora.project.domain.model.ProjectName;
import com.nexora.project.domain.model.ProjectQuery;
import com.nexora.project.domain.model.ProjectStatus;
import com.nexora.project.domain.model.ProjectVisibility;
import com.nexora.project.domain.repository.ProjectRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 项目仓储实现（MyBatis-Flex）。
 *
 * <p><strong>可见性过滤在 SQL 里完成</strong>（{@code 05-permission-matrix.md} §7.5 规则 1）：
 * 每个读方法都把 {@link ProjectVisibility} 翻译成 SQL 条件，而不是「先查全量再在 Java 里
 * {@code if (!visible)}」。后者会让分页的 {@code total} 与实际条目数不一致、
 * 在两次调用之间产生「项目被转走」的窗口，而且极易漏写。
 *
 * <p><strong>所有方法都带 {@code tenant_id}</strong>：{@link #scoped} 是唯一的入口，
 * 新增查询只要复用它就不可能漏带租户——这类遗漏不会报错，只会静默读到别人的数据。
 *
 * <h2>可见性条件怎么拼</h2>
 * <table border="1">
 *   <caption>模式 → SQL</caption>
 *   <tr><th>模式</th><th>条件</th></tr>
 *   <tr><td>{@code ALL}</td><td>无附加条件</td></tr>
 *   <tr><td>{@code NONE}</td><td>{@code 1 = 0}</td></tr>
 *   <tr><td>{@code ORGANIZATION}</td><td>{@code organization_id IN (...)}</td></tr>
 *   <tr><td>{@code DEPARTMENT}</td>
 *       <td>{@code EXISTS (SELECT ... FROM project_member WHERE ... department_id IN (...))}</td></tr>
 *   <tr><td>{@code DEPARTMENT_PATH}</td>
 *       <td>{@code EXISTS (... department_path LIKE '前缀%')}——
 *           <strong>必须用 {@code likeLeft}</strong>，{@code likeRight} 生成的是
 *           {@code LIKE '%前缀'}，会静默返回空集</td></tr>
 *   <tr><td>{@code SELF}</td>
 *       <td>{@code created_by = ? OR EXISTS (成员表里 user_id = ? AND ACTIVE)}</td></tr>
 * </table>
 *
 * <p><strong>{@code SELF} 的「我负责」由成员表的 {@code OWNER} 行覆盖</strong>：
 * {@code project.lead_employee_id} 存的是<em>员工</em>标识，而 {@code SELF} 携带的是
 * <em>账号</em>标识，两者不是同一标识空间，直接比较会永远不成立（且不报错）。
 * 负责人只要在项目里有 {@code ACTIVE} 成员行就会被 EXISTS 命中——
 * 而「转移负责人」这个动作本来就会同步成员行（见 {@link Project#changeLead}）。
 *
 * <p><strong>{@code update} 的版本递增写在 SET 里而不是 {@code version = version + 1}</strong>：
 * 两者在 {@code WHERE ... AND version = ?} 的保护下等价（不匹配就影响 0 行），
 * 而把新值算在 Java 里可以让「期望版本」与「写入版本」在同一处可见。
 * 聚合携带的 {@code version} 始终是加载时的值，不会被就地修改。
 */
@Repository
public class ProjectRepositoryImpl implements ProjectRepository {

    private final ProjectMapper projectMapper;

    /**
     * 构造仓储实现。
     *
     * @param projectMapper 项目 Mapper
     */
    public ProjectRepositoryImpl(ProjectMapper projectMapper) {
        this.projectMapper = projectMapper;
    }

    @Override
    public Optional<Project> findByIdVisible(
            long tenantId, long projectId, ProjectVisibility visibility) {
        QueryWrapper wrapper = scoped(tenantId, visibility)
                .and(PROJECT_ENTITY.ID.eq(projectId));
        return Optional.ofNullable(projectMapper.selectOneByQuery(wrapper))
                .map(ProjectRepositoryImpl::toDomain);
    }

    @Override
    public Optional<Project> findByCode(long tenantId, ProjectCode code) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(PROJECT_ENTITY.TENANT_ID.eq(tenantId))
                .and(PROJECT_ENTITY.CODE.eq(code.value()));
        return Optional.ofNullable(projectMapper.selectOneByQuery(wrapper))
                .map(ProjectRepositoryImpl::toDomain);
    }

    @Override
    public List<Project> query(long tenantId, ProjectQuery query, ProjectVisibility visibility) {
        QueryWrapper wrapper = scoped(tenantId, visibility);
        applyFilters(wrapper, query);
        // 「按最近活跃排序」。id 参与排序是为了给同一 updated_at 的多个项目一个稳定顺序：
        // 只按 updated_at DESC 排，分页时同一时刻更新的项目在不同页里可能重复或遗漏
        wrapper.orderBy(PROJECT_ENTITY.UPDATED_AT.desc(), PROJECT_ENTITY.ID.desc());
        wrapper.limit(query.offset(), query.pageSize());
        return projectMapper.selectListByQuery(wrapper).stream()
                .map(ProjectRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public long count(long tenantId, ProjectQuery query, ProjectVisibility visibility) {
        // 与 query 共用 scoped + applyFilters：分页的 total 必须来自同一组条件，
        // 否则「列表有 3 条、总数说 10 条」
        QueryWrapper wrapper = scoped(tenantId, visibility);
        applyFilters(wrapper, query);
        return projectMapper.selectCountByQuery(wrapper);
    }

    @Override
    public boolean isVisible(long tenantId, long projectId, ProjectVisibility visibility) {
        QueryWrapper wrapper = scoped(tenantId, visibility)
                .and(PROJECT_ENTITY.ID.eq(projectId));
        return projectMapper.selectCountByQuery(wrapper) > 0L;
    }

    @Override
    public Project save(Project project) {
        ProjectEntity entity = toEntity(project);
        // id 由 KeyType.Auto 回填到 entity，调用方拿到的是带标识的聚合
        projectMapper.insert(entity);
        return toDomain(entity);
    }

    @Override
    public boolean update(Project project, long expectedVersion) {
        if (project.id() == null) {
            // 没有 id 时 eq(null) 会被 MyBatis-Flex 当成「条件不生效」直接忽略，
            // 于是 WHERE 只剩 tenant_id + version——一次更新会改掉本租户内
            // 所有版本号相同的项目，且不报错。必须在这里拦下
            throw new IllegalArgumentException("乐观锁更新必须携带项目标识（id 不能为空）");
        }
        ProjectEntity entity = toEntity(project);
        entity.setVersion(expectedVersion + 1);
        QueryWrapper wrapper = QueryWrapper.create()
                .where(PROJECT_ENTITY.ID.eq(project.id()))
                .and(PROJECT_ENTITY.TENANT_ID.eq(project.tenantId()))
                .and(PROJECT_ENTITY.VERSION.eq(expectedVersion));
        // ignoreNulls = false：归档 / 恢复归档会把 archived_at 与 archived_by 置空，
        // 跳过 null 字段会让它们留在库里，直接撞 ck_project_archived_consistency
        return projectMapper.updateByQuery(entity, false, wrapper) > 0;
    }

    @Override
    public boolean existsByCode(long tenantId, ProjectCode code, Long excludeProjectId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(PROJECT_ENTITY.TENANT_ID.eq(tenantId))
                .and(PROJECT_ENTITY.CODE.eq(code.value()));
        if (excludeProjectId != null) {
            wrapper.and(PROJECT_ENTITY.ID.ne(excludeProjectId));
        }
        return projectMapper.selectCountByQuery(wrapper) > 0L;
    }

    @Override
    public long countByOrganization(long tenantId, long organizationId, ProjectStatus status) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(PROJECT_ENTITY.TENANT_ID.eq(tenantId))
                .and(PROJECT_ENTITY.ORGANIZATION_ID.eq(organizationId));
        if (status != null) {
            wrapper.and(PROJECT_ENTITY.STATUS.eq(status.name()));
        }
        return projectMapper.selectCountByQuery(wrapper);
    }

    /**
     * 「租户 + 可见性」这个所有读方法都必须有的下界。
     *
     * @param tenantId   租户标识
     * @param visibility 可见性条件
     * @return 查询包装器
     */
    private static QueryWrapper scoped(long tenantId, ProjectVisibility visibility) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(PROJECT_ENTITY.TENANT_ID.eq(tenantId));
        applyVisibility(wrapper, tenantId, visibility);
        return wrapper;
    }

    /**
     * 把可见性条件追加到查询上。
     *
     * @param wrapper    查询包装器
     * @param tenantId   租户标识
     * @param visibility 可见性条件
     */
    private static void applyVisibility(
            QueryWrapper wrapper, long tenantId, ProjectVisibility visibility) {
        switch (visibility.mode()) {
            case ALL -> {
                // 本租户全部项目：不加附加条件
            }
            case NONE -> wrapper.and(QueryMethods.raw("1 = 0"));
            case ORGANIZATION ->
                    wrapper.and(PROJECT_ENTITY.ORGANIZATION_ID.in(visibility.organizationIds()));
            case DEPARTMENT -> wrapper.and(QueryMethods.exists(memberSubquery(
                    tenantId, PROJECT_MEMBER_ENTITY.DEPARTMENT_ID.in(visibility.departmentIds()))));
            case DEPARTMENT_PATH -> wrapper.and(QueryMethods.exists(
                    memberSubquery(tenantId, pathPrefixCondition(visibility.departmentPaths()))));
            case SELF -> wrapper.and(selfCondition(tenantId, visibility.selfUserId()));
            default -> throw new IllegalStateException(
                    "未知的可见性模式：" + visibility.mode());
        }
    }

    /**
     * 「我是成员」的 EXISTS 子查询。
     *
     * <p>关联条件写成 {@code 成员.project_id = 项目.id}（列对列），
     * 而不是把项目 id 作为字面量传进去——后者会退化成「与本行无关的子查询」，
     * 让每个项目都按「本租户是否存在任意一个符合条件的成员行」判定。
     *
     * @param tenantId 租户标识
     * @param extra    额外的成员过滤条件（部门 id 列表或路径前缀）
     * @return 子查询
     */
    private static QueryWrapper memberSubquery(long tenantId, QueryCondition extra) {
        return QueryWrapper.create()
                .select(PROJECT_MEMBER_ENTITY.ID)
                .from(PROJECT_MEMBER_ENTITY)
                .where(PROJECT_MEMBER_ENTITY.TENANT_ID.eq(tenantId))
                .and(PROJECT_MEMBER_ENTITY.PROJECT_ID.eq(PROJECT_ENTITY.ID))
                .and(PROJECT_MEMBER_ENTITY.MEMBER_STATUS.eq(MemberStatus.ACTIVE.name()))
                .and(extra);
    }

    /**
     * 部门子树的路径前缀条件（多个前缀之间是 OR）。
     *
     * <p>{@code ProjectVisibility} 的构造器已经保证每个前缀以 {@code /} 结尾，
     * 因此这里直接当 LIKE 前缀使用，不需要（也不应该）再补尾斜杠。
     *
     * @param prefixes 路径前缀列表
     * @return 条件
     */
    private static QueryCondition pathPrefixCondition(List<String> prefixes) {
        QueryCondition condition = null;
        for (String prefix : prefixes) {
            // likeLeft 生成 LIKE '前缀%'（前缀匹配）；likeRight 生成 LIKE '%前缀'，
            // 那会让部门子树范围静默变成空集——「看得少」尚可接受，
            // 但它是**因为写错方向**而空的，没有任何信号
            QueryCondition like = PROJECT_MEMBER_ENTITY.DEPARTMENT_PATH.likeLeft(prefix);
            condition = condition == null ? like : condition.or(like);
        }
        return condition;
    }

    /**
     * {@code SELF} 的条件：我创建的项目，或我是其 {@code ACTIVE} 成员。
     *
     * @param tenantId   租户标识
     * @param selfUserId 本人账号标识
     * @return 条件
     */
    private static QueryCondition selfCondition(long tenantId, String selfUserId) {
        QueryWrapper member = QueryWrapper.create()
                .select(PROJECT_MEMBER_ENTITY.ID)
                .from(PROJECT_MEMBER_ENTITY)
                .where(PROJECT_MEMBER_ENTITY.TENANT_ID.eq(tenantId))
                .and(PROJECT_MEMBER_ENTITY.PROJECT_ID.eq(PROJECT_ENTITY.ID))
                .and(PROJECT_MEMBER_ENTITY.USER_ID.eq(selfUserId))
                .and(PROJECT_MEMBER_ENTITY.MEMBER_STATUS.eq(MemberStatus.ACTIVE.name()));
        return PROJECT_ENTITY.CREATED_BY.eq(selfUserId).or(QueryMethods.exists(member));
    }

    /**
     * 把查询条件（关键字 / 企业 / 状态）追加到查询上。
     *
     * @param wrapper 查询包装器
     * @param query   查询条件
     */
    private static void applyFilters(QueryWrapper wrapper, ProjectQuery query) {
        if (query.keyword() != null) {
            // 关键字同时匹配编码与名称，用 like（两侧通配）表达「包含」。
            // 这里**不能**用 likeLeft：那会变成「以关键字开头」，
            // 搜 "NEX" 找不到 "MY-NEX"，且不报错
            wrapper.and(PROJECT_ENTITY.CODE.like(query.keyword())
                    .or(PROJECT_ENTITY.NAME.like(query.keyword())));
        }
        if (query.organizationId() != null) {
            wrapper.and(PROJECT_ENTITY.ORGANIZATION_ID.eq(query.organizationId()));
        }
        if (query.status() != null) {
            wrapper.and(PROJECT_ENTITY.STATUS.eq(query.status().name()));
        }
    }

    private static ProjectEntity toEntity(Project project) {
        ProjectEntity entity = new ProjectEntity();
        entity.setId(project.id());
        entity.setTenantId(project.tenantId());
        entity.setOrganizationId(project.organizationId());
        entity.setCode(project.code().value());
        entity.setName(project.name().value());
        entity.setDescription(project.description());
        entity.setStatus(project.status().name());
        entity.setLeadEmployeeId(project.leadEmployeeId());
        entity.setStartDate(project.startDate());
        entity.setTargetDate(project.targetDate());
        entity.setArchivedAt(project.archivedAt());
        entity.setArchivedBy(project.archivedBy());
        entity.setVersion(project.version());
        entity.setCreatedAt(project.createdAt());
        entity.setCreatedBy(project.createdBy());
        entity.setUpdatedAt(project.updatedAt());
        entity.setUpdatedBy(project.updatedBy());
        entity.setProjectType(project.projectType());
        entity.setHealthStatus(project.healthStatus());
        entity.setRepoUrl(project.repoUrl());
        return entity;
    }

    private static Project toDomain(ProjectEntity entity) {
        return new Project(
                entity.getId(),
                entity.getTenantId() == null ? 0L : entity.getTenantId(),
                entity.getOrganizationId() == null ? 0L : entity.getOrganizationId(),
                new ProjectCode(entity.getCode()),
                new ProjectName(entity.getName()),
                entity.getDescription(),
                ProjectStatus.valueOf(entity.getStatus()),
                entity.getLeadEmployeeId(),
                entity.getStartDate(),
                entity.getTargetDate(),
                entity.getArchivedAt(),
                entity.getArchivedBy(),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy(),
                entity.getVersion() == null ? 0L : entity.getVersion(),
                entity.getProjectType(),
                entity.getHealthStatus(),
                entity.getRepoUrl());
    }
}

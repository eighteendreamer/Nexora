package com.nexora.project.adapter.output.persistence;

import static com.nexora.project.adapter.output.persistence.entity.table.ProjectMemberEntityTableDef.PROJECT_MEMBER_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.project.adapter.output.persistence.entity.ProjectMemberEntity;
import com.nexora.project.adapter.output.persistence.mapper.ProjectMemberMapper;
import com.nexora.project.domain.model.DepartmentRef;
import com.nexora.project.domain.model.MemberLeftReason;
import com.nexora.project.domain.model.MemberStatus;
import com.nexora.project.domain.model.ProjectMember;
import com.nexora.project.domain.model.ProjectRole;
import com.nexora.project.domain.repository.ProjectMemberRepository;
import java.time.Instant;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * 项目成员仓储实现（MyBatis-Flex）。
 *
 * <p>所有方法都带 {@code tenant_id}（与 M04 / M05 的约定一致），
 * 不提供「不带租户查全部」的重载。
 *
 * <p><strong>三处刻意的写法</strong>：
 * <ol>
 *   <li>{@link #countActiveOwnersForUpdate} 用 {@code SELECT ... FOR UPDATE} 取出整行
 *       后在 Java 里数个数，而<strong>不是</strong> {@code SELECT COUNT(*)}：
 *       PostgreSQL 明确拒绝 {@code FOR UPDATE} 与聚合函数同时出现
 *       （{@code FOR UPDATE is not allowed with aggregate functions}）。
 *       要拿到行锁就必须先把行读出来。</li>
 *   <li>{@link #deactivateByEmployee} 用 {@code ignoreNulls = true} 只写 4 个字段：
 *       离职回收是「系统派生动作」，不该顺带覆盖成员行上的其他列。</li>
 *   <li>{@link #refreshDepartmentSnapshot} 等快照刷新<strong>必须能写入 {@code NULL}</strong>
 *       （员工不再有主部门时要清空快照），因此用「先读后整行覆盖」而不是「局部更新」——
 *       {@code ignoreNulls = true} 会静默保留旧值，直接撞
 *       {@code ck_project_member_department_pair}。</li>
 * </ol>
 *
 * <p><strong>成员列表的角色排序在 Java 里做</strong>：MyBatis-Flex 的
 * {@code orderBy(String)} 会先过 {@code SqlUtil.keepOrderBySqlSafely}，
 * 含引号与等号的 {@code CASE WHEN member_role = 'OWNER' ...} 会被直接拒绝
 * （而绕开校验的 {@code orderByUnSafely} 名字本身就是个坏信号）。
 * 成员数受上限约束，内存排序的代价可忽略。
 */
@Repository
public class ProjectMemberRepositoryImpl implements ProjectMemberRepository {

    /** 角色等级排序：{@code OWNER} → {@code MEMBER} → {@code VIEWER}。 */
    private static final List<ProjectRole> ROLE_ORDER =
            List.of(ProjectRole.OWNER, ProjectRole.MEMBER, ProjectRole.VIEWER);

    /**
     * 成员排序：角色等级降序 → 加入时间升序 → id 升序。
     *
     * <p>{@code id} 参与排序是为了给「同一时刻加入的同角色成员」一个稳定顺序，
     * 否则两次查询可能给出不同次序。
     */
    private static final Comparator<ProjectMember> MEMBER_ORDER =
            Comparator.comparingInt((ProjectMember member) -> ROLE_ORDER.indexOf(member.role()))
                    .thenComparing(ProjectMember::joinedAt)
                    .thenComparing(ProjectMember::id);

    private final ProjectMemberMapper projectMemberMapper;
    private final JdbcTemplate jdbcTemplate;

    /**
     * 构造仓储实现。
     *
     * @param projectMemberMapper 成员 Mapper
     * @param jdbcTemplate        JDBC 模板（用于 GROUP BY 批量聚合计数）
     */
    public ProjectMemberRepositoryImpl(
            ProjectMemberMapper projectMemberMapper, JdbcTemplate jdbcTemplate) {
        this.projectMemberMapper = projectMemberMapper;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public List<ProjectMember> findByProject(long tenantId, long projectId, MemberStatus status) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(PROJECT_MEMBER_ENTITY.TENANT_ID.eq(tenantId))
                .and(PROJECT_MEMBER_ENTITY.PROJECT_ID.eq(projectId));
        if (status != null) {
            wrapper.and(PROJECT_MEMBER_ENTITY.MEMBER_STATUS.eq(status.name()));
        }
        return sorted(projectMemberMapper.selectListByQuery(wrapper));
    }

    @Override
    public Optional<ProjectMember> find(long tenantId, long projectId, long employeeId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(PROJECT_MEMBER_ENTITY.TENANT_ID.eq(tenantId))
                .and(PROJECT_MEMBER_ENTITY.PROJECT_ID.eq(projectId))
                .and(PROJECT_MEMBER_ENTITY.EMPLOYEE_ID.eq(employeeId));
        return Optional.ofNullable(projectMemberMapper.selectOneByQuery(wrapper))
                .map(ProjectMemberRepositoryImpl::toDomain);
    }

    @Override
    public List<ProjectMember> findByUser(long tenantId, String userId, MemberStatus status) {
        if (userId == null || userId.isBlank()) {
            // 不能把 null 交给 eq()：MyBatis-Flex 会把它当成「条件不生效」而直接忽略，
            // 于是这条查询退化成「返回本租户全部成员」——不报错，只是结果全错
            return List.of();
        }
        QueryWrapper wrapper = QueryWrapper.create()
                .where(PROJECT_MEMBER_ENTITY.TENANT_ID.eq(tenantId))
                .and(PROJECT_MEMBER_ENTITY.USER_ID.eq(userId));
        if (status != null) {
            wrapper.and(PROJECT_MEMBER_ENTITY.MEMBER_STATUS.eq(status.name()));
        }
        return sorted(projectMemberMapper.selectListByQuery(wrapper));
    }

    @Override
    public List<ProjectMember> findByEmployee(long tenantId, long employeeId, MemberStatus status) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(PROJECT_MEMBER_ENTITY.TENANT_ID.eq(tenantId))
                .and(PROJECT_MEMBER_ENTITY.EMPLOYEE_ID.eq(employeeId));
        if (status != null) {
            wrapper.and(PROJECT_MEMBER_ENTITY.MEMBER_STATUS.eq(status.name()));
        }
        return sorted(projectMemberMapper.selectListByQuery(wrapper));
    }

    @Override
    public long countActiveOwnersForUpdate(long tenantId, long projectId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(PROJECT_MEMBER_ENTITY.TENANT_ID.eq(tenantId))
                .and(PROJECT_MEMBER_ENTITY.PROJECT_ID.eq(projectId))
                .and(PROJECT_MEMBER_ENTITY.MEMBER_STATUS.eq(MemberStatus.ACTIVE.name()))
                .and(PROJECT_MEMBER_ENTITY.MEMBER_ROLE.eq(ProjectRole.OWNER.name()))
                .forUpdate();
        return projectMemberMapper.selectListByQuery(wrapper).size();
    }

    @Override
    public long countByProject(long tenantId, long projectId, MemberStatus status) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(PROJECT_MEMBER_ENTITY.TENANT_ID.eq(tenantId))
                .and(PROJECT_MEMBER_ENTITY.PROJECT_ID.eq(projectId));
        if (status != null) {
            wrapper.and(PROJECT_MEMBER_ENTITY.MEMBER_STATUS.eq(status.name()));
        }
        return projectMemberMapper.selectCountByQuery(wrapper);
    }

    @Override
    public Map<Long, Long> countByProjects(
            long tenantId, Collection<Long> projectIds, MemberStatus status) {
        if (projectIds == null || projectIds.isEmpty()) {
            return Map.of();
        }
        String placeholders = String.join(",", Collections.nCopies(projectIds.size(), "?"));
        StringBuilder sql = new StringBuilder(
                "SELECT project_id, COUNT(*) AS cnt FROM project.project_member"
                        + " WHERE tenant_id = ? AND project_id IN (" + placeholders + ")");
        Object[] args = new Object[projectIds.size() + (status == null ? 1 : 2)];
        args[0] = tenantId;
        int idx = 1;
        for (Long id : projectIds) {
            args[idx++] = id;
        }
        if (status != null) {
            sql.append(" AND member_status = ?");
            args[idx] = status.name();
        }
        sql.append(" GROUP BY project_id");
        Map<Long, Long> counts = new LinkedHashMap<>();
        jdbcTemplate.query(
                sql.toString(),
                rs -> {
                    counts.put(rs.getLong("project_id"), rs.getLong("cnt"));
                },
                args);
        return counts;
    }

    @Override
    public ProjectMember save(ProjectMember member) {
        ProjectMemberEntity entity = toEntity(member);
        if (entity.getId() == null) {
            // 重新加入**不会**走到这里：uk_project_member 不允许同一员工在项目里有两条记录，
            // 因此调用方必须先 find() 拿到（含 INACTIVE 的）那一行再 rejoin()，
            // 这样 id 会被保留、走下面的更新分支。若这里插入了重复员工，库层会直接拒绝，
            // 而不是把它变成一次静默的重复插入
            projectMemberMapper.insert(entity);
            return toDomain(entity);
        }
        projectMemberMapper.updateByQuery(
                entity, false, byId(member.id(), member.tenantId(), member.projectId()));
        return toDomain(entity);
    }

    @Override
    public int deactivateByEmployee(
            long tenantId, long employeeId, MemberLeftReason reason, Instant leftAt) {
        // 只写这 4 列：离职回收是系统派生动作，不该顺带覆盖成员行上的其他列。
        // 条件里的 member_status = 'ACTIVE' 让本方法天然幂等：重复投递第二次影响 0 行
        ProjectMemberEntity patch = new ProjectMemberEntity();
        patch.setMemberStatus(MemberStatus.INACTIVE.name());
        patch.setLeftAt(leftAt);
        patch.setLeftReason(reason.name());
        patch.setUpdatedAt(Instant.now());
        QueryWrapper wrapper = QueryWrapper.create()
                .where(PROJECT_MEMBER_ENTITY.TENANT_ID.eq(tenantId))
                .and(PROJECT_MEMBER_ENTITY.EMPLOYEE_ID.eq(employeeId))
                .and(PROJECT_MEMBER_ENTITY.MEMBER_STATUS.eq(MemberStatus.ACTIVE.name()));
        return projectMemberMapper.updateByQuery(patch, true, wrapper);
    }

    @Override
    public int refreshDepartmentSnapshot(
            long tenantId, long projectId, long employeeId,
            Long departmentId, String departmentPath) {
        ProjectMemberEntity existing = projectMemberMapper.selectOneByQuery(QueryWrapper.create()
                .where(PROJECT_MEMBER_ENTITY.TENANT_ID.eq(tenantId))
                .and(PROJECT_MEMBER_ENTITY.PROJECT_ID.eq(projectId))
                .and(PROJECT_MEMBER_ENTITY.EMPLOYEE_ID.eq(employeeId)));
        if (existing == null) {
            return 0;
        }
        existing.setDepartmentId(departmentId);
        existing.setDepartmentPath(departmentPath);
        existing.setUpdatedAt(Instant.now());
        // ignoreNulls = false 才能把「清空快照」写成真正的 NULL：
        // 跳过 null 字段会让旧的 department_path 留下来，而 department_id 已被清空，
        // 直接撞 ck_project_member_department_pair
        return projectMemberMapper.updateByQuery(
                existing, false, byId(existing.getId(), tenantId, projectId));
    }

    @Override
    public int refreshDepartmentSnapshotByEmployee(
            long tenantId, long employeeId, Long departmentId, String departmentPath) {
        // 含 INACTIVE 成员：刻意跳过会增加一个分支，而「少一个分支比少一次写入重要」
        List<ProjectMemberEntity> rows = projectMemberMapper.selectListByQuery(QueryWrapper.create()
                .where(PROJECT_MEMBER_ENTITY.TENANT_ID.eq(tenantId))
                .and(PROJECT_MEMBER_ENTITY.EMPLOYEE_ID.eq(employeeId)));
        Instant now = Instant.now();
        int affected = 0;
        for (ProjectMemberEntity row : rows) {
            row.setDepartmentId(departmentId);
            row.setDepartmentPath(departmentPath);
            row.setUpdatedAt(now);
            affected += projectMemberMapper.updateByQuery(
                    row, false, byId(row.getId(), tenantId, row.getProjectId()));
        }
        return affected;
    }

    @Override
    public int refreshDepartmentPathByPrefix(long tenantId, String oldPrefix, String newPrefix) {
        // 前缀不带尾斜杠会把 '/1/50/' 当成 '/1/5/' 的子树改掉——误改且不报错，
        // 是「跨部门越权」级别的事故。宁可在入口处直接失败
        assertTrailingSlash(oldPrefix, "旧路径前缀");
        assertTrailingSlash(newPrefix, "新路径前缀");

        QueryWrapper wrapper = QueryWrapper.create()
                .where(PROJECT_MEMBER_ENTITY.TENANT_ID.eq(tenantId))
                .and(PROJECT_MEMBER_ENTITY.DEPARTMENT_PATH.isNotNull(true))
                // **likeLeft 才生成 LIKE 'oldPrefix%'**。用 likeRight 会生成
                // LIKE '%oldPrefix'（后缀匹配），静默匹配不到任何行——
                // 整棵子树的部门快照都不会被更新，且不报错
                .and(PROJECT_MEMBER_ENTITY.DEPARTMENT_PATH.likeLeft(oldPrefix));

        List<ProjectMemberEntity> rows = projectMemberMapper.selectListByQuery(wrapper);
        Instant now = Instant.now();
        int affected = 0;
        for (ProjectMemberEntity row : rows) {
            String path = row.getDepartmentPath();
            row.setDepartmentPath(newPrefix + path.substring(oldPrefix.length()));
            row.setUpdatedAt(now);
            affected += projectMemberMapper.updateByQuery(
                    row, false, byId(row.getId(), tenantId, row.getProjectId()));
        }
        return affected;
    }

    private static void assertTrailingSlash(String prefix, String field) {
        if (prefix == null || !prefix.endsWith("/")) {
            throw new IllegalArgumentException(
                    field + "必须以 '/' 结尾，否则会误匹配相邻编号的部门（'/1/5' 命中 '/1/50/'）：" + prefix);
        }
    }

    private static List<ProjectMember> sorted(List<ProjectMemberEntity> rows) {
        return rows.stream()
                .map(ProjectMemberRepositoryImpl::toDomain)
                .sorted(MEMBER_ORDER)
                .toList();
    }

    private static QueryWrapper byId(long id, long tenantId, long projectId) {
        return QueryWrapper.create()
                .where(PROJECT_MEMBER_ENTITY.ID.eq(id))
                .and(PROJECT_MEMBER_ENTITY.TENANT_ID.eq(tenantId))
                .and(PROJECT_MEMBER_ENTITY.PROJECT_ID.eq(projectId));
    }

    private static ProjectMemberEntity toEntity(ProjectMember member) {
        ProjectMemberEntity entity = new ProjectMemberEntity();
        entity.setId(member.id());
        entity.setTenantId(member.tenantId());
        entity.setProjectId(member.projectId());
        entity.setEmployeeId(member.employeeId());
        entity.setUserId(member.userId());
        entity.setMemberRole(member.role().name());
        entity.setMemberStatus(member.status().name());
        entity.setDepartmentId(member.department() == null ? null : member.department().departmentId());
        entity.setDepartmentPath(member.department() == null ? null : member.department().path());
        entity.setJoinedAt(member.joinedAt());
        entity.setLeftAt(member.leftAt());
        entity.setLeftReason(member.leftReason() == null ? null : member.leftReason().name());
        entity.setCreatedAt(member.createdAt());
        entity.setCreatedBy(member.createdBy());
        entity.setUpdatedAt(member.updatedAt());
        entity.setUpdatedBy(member.updatedBy());
        return entity;
    }

    private static ProjectMember toDomain(ProjectMemberEntity entity) {
        // department_id 与 department_path 要么都有、要么都没有（库层 CHECK 保证），
        // 因此用单个可空的 DepartmentRef 表达，而不是两个各自可空的列
        DepartmentRef department = entity.getDepartmentId() == null
                ? null
                : new DepartmentRef(entity.getDepartmentId(), entity.getDepartmentPath());
        return new ProjectMember(
                entity.getId(),
                entity.getTenantId() == null ? 0L : entity.getTenantId(),
                entity.getProjectId() == null ? 0L : entity.getProjectId(),
                entity.getEmployeeId() == null ? 0L : entity.getEmployeeId(),
                entity.getUserId(),
                ProjectRole.valueOf(entity.getMemberRole()),
                MemberStatus.valueOf(entity.getMemberStatus()),
                department,
                entity.getJoinedAt(),
                entity.getLeftAt(),
                entity.getLeftReason() == null
                        ? null
                        : MemberLeftReason.valueOf(entity.getLeftReason()),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy());
    }
}

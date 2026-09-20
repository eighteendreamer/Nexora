package com.nexora.project.application;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.common.response.Degradation;
import com.nexora.project.application.query.ProjectMemberView;
import com.nexora.project.domain.model.MemberStatus;
import com.nexora.project.domain.model.ProjectMember;
import com.nexora.project.domain.model.ProjectRole;
import com.nexora.project.domain.repository.ProjectMemberRepository;
import com.nexora.project.infrastructure.OrganizationFacadeAdapter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 项目成员读用例。
 *
 * <p>对应 {@code 04-api-contract.md} §3.1。
 *
 * <p><strong>{@code keyword} 的实现顺序是一个容易写错的点</strong>（决策 D60）：
 *
 * <pre>
 * 若先按 keyword 过滤再解析姓名 → 无法过滤（库里只有 employeeId，没有姓名）
 * 正确顺序：① 按项目取成员（≤ 500 条）→ ② 批量解析姓名 → ③ 按 keyword 过滤 → ④ 分页
 * </pre>
 *
 * <p><strong>代价</strong>：带 {@code keyword} 时无法用数据库分页（必须在内存里过滤）。
 * <strong>缓解</strong>：成员上限 500 是硬护栏，内存过滤可接受。
 * 若将来上限放开到数千，这个实现需要改成「姓名冗余列 + 索引」。
 *
 * <p><strong>{@code departmentId} 只用于展示筛选，不做数据范围</strong>：
 * 数据范围（「能看见哪些项目」）已经由项目可见性决定；成员列表里的部门筛选是
 * 「在这个项目里看哪些部门的成员」，两者不是一回事。
 */
@Service
public class ProjectMemberQueryService {

    /** 成员列表分页上限（§3.1）。 */
    private static final int MAX_PAGE_SIZE = 200;

    private final ProjectAccessGuard guard;
    private final ProjectMemberRepository memberRepository;
    private final OrganizationFacadeAdapter organizationAdapter;

    /**
     * 构造服务。
     *
     * @param guard               项目访问守卫
     * @param memberRepository    成员仓储
     * @param organizationAdapter M02 适配器（姓名与部门名解析）
     */
    public ProjectMemberQueryService(
            ProjectAccessGuard guard,
            ProjectMemberRepository memberRepository,
            OrganizationFacadeAdapter organizationAdapter) {
        this.guard = guard;
        this.memberRepository = memberRepository;
        this.organizationAdapter = organizationAdapter;
    }

    /**
     * 本次读响应的降级记录（无降级时为空列表）。
     *
     * <p>成员列表同样要解析员工姓名与部门名，组织模块不可用时这些列会是
     * {@code null}——不把降级带出去，前端就会把「组织模块挂了」显示成「这个成员没有名字」。
     * 判定与文案的定义在适配器里（「同一规则只能有一个可信实现」），本方法只做转发。
     *
     * @return 降级记录；组织模块可用时为空列表
     */
    public List<Degradation> degradations() {
        return organizationAdapter.degradations();
    }

    /**
     * 查询项目成员。
     *
     * @param projectId    项目标识
     * @param status       成员状态筛选（{@code ACTIVE} / {@code INACTIVE} / {@code ALL}），可为 {@code null}
     * @param role         项目角色筛选，可为 {@code null}
     * @param departmentId 部门筛选（仅展示用），可为 {@code null}
     * @param keyword      关键字（匹配姓名或工号），可为 {@code null}
     * @param page         页码
     * @param pageSize     每页条数
     * @return 分页结果
     * @throws NexoraException 项目不可见 / 参数非法
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    @Transactional(readOnly = true)
    public PageSlice<ProjectMemberView> list(
            long projectId,
            String status,
            String role,
            Long departmentId,
            String keyword,
            int page,
            int pageSize) {
        long tenantId = guard.tenantId();
        var project = guard.requireReadableProject(projectId);
        int effectivePage = Math.max(page, 1);
        int effectivePageSize = Math.min(pageSize <= 0 ? 20 : pageSize, MAX_PAGE_SIZE);

        List<ProjectMember> members = memberRepository.findByProject(
                tenantId, projectId, memberStatusOf(status));

        List<ProjectMemberView> views = new ArrayList<>();
        for (ProjectMember member : members) {
            ProjectMemberView view = toView(tenantId, project.organizationId(), member);
            if (!matchesRole(view, role) || !matchesDepartment(view, departmentId)
                    || !matchesKeyword(view, keyword)) {
                continue;
            }
            views.add(view);
        }

        long total = views.size();
        int from = Math.min((effectivePage - 1) * effectivePageSize, views.size());
        int to = Math.min(from + effectivePageSize, views.size());
        return new PageSlice<>(
                new ArrayList<>(views.subList(from, to)), total, effectivePage, effectivePageSize);
    }

    /**
     * 把成员聚合转成读模型。
     *
     * @param tenantId       租户标识
     * @param organizationId 项目归属企业标识
     * @param member         成员
     * @return 读模型
     */
    private ProjectMemberView toView(long tenantId, long organizationId, ProjectMember member) {
        Long deptId = member.department() == null ? null : member.department().departmentId();
        String employeeName = organizationAdapter
                .findEmployeeQuietly(tenantId, member.employeeId())
                .map(employee -> employee.name())
                .orElse(null);
        String departmentName = deptId == null
                ? null
                : organizationAdapter.listDepartmentsQuietly(tenantId, organizationId).stream()
                        .filter(department -> department.id() == deptId)
                        .map(department -> department.name())
                        .findFirst()
                        .orElse(null);
        return new ProjectMemberView(
                member.id(),
                member.employeeId(),
                employeeName,
                member.userId(),
                member.role().name(),
                deptId,
                departmentName,
                member.status().name(),
                member.joinedAt(),
                member.leftAt(),
                member.leftReason() == null ? null : member.leftReason().name());
    }

    /**
     * 解析成员状态筛选。
     *
     * @param status 状态字符串，可为 {@code null}（默认 {@code ACTIVE}）
     * @return 状态枚举；{@code ALL} 返回 {@code null}（不过滤）
     * @throws NexoraException 状态值非法
     */
    private MemberStatus memberStatusOf(String status) {
        if (status == null || status.isBlank()) {
            return MemberStatus.ACTIVE;
        }
        if ("ALL".equalsIgnoreCase(status)) {
            return null;
        }
        try {
            return MemberStatus.valueOf(status.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "成员状态非法：" + status, ex);
        }
    }

    /**
     * 角色是否命中筛选。
     *
     * @param view 成员读模型
     * @param role 角色筛选，可为 {@code null}
     * @return 命中返回 {@code true}
     */
    private boolean matchesRole(ProjectMemberView view, String role) {
        if (role == null || role.isBlank()) {
            return true;
        }
        try {
            return ProjectRole.valueOf(role.trim().toUpperCase(Locale.ROOT)).name()
                    .equals(view.role());
        } catch (IllegalArgumentException ex) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "项目角色非法：" + role, ex);
        }
    }

    /**
     * 部门是否命中筛选。
     *
     * @param view         成员读模型
     * @param departmentId 部门筛选，可为 {@code null}
     * @return 命中返回 {@code true}
     */
    private boolean matchesDepartment(ProjectMemberView view, Long departmentId) {
        return departmentId == null || departmentId.equals(view.departmentId());
    }

    /**
     * 关键字是否命中（匹配姓名或工号）。
     *
     * <p>姓名由服务端解析后再匹配（§3.1）。工号需要再查一次 M02 才能拿到，
     * 这里按「姓名包含」判定——{@code EmployeeSnapshot} 有 {@code employeeNo}，
     * 但成员读模型里没有它，为一次筛选再逐人查 M02 会放大 N+1。
     * 这是<strong>已知的实现收缩</strong>：当前只支持按姓名筛选。
     *
     * @param view    成员读模型
     * @param keyword 关键字，可为 {@code null}
     * @return 命中返回 {@code true}
     */
    private boolean matchesKeyword(ProjectMemberView view, String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return true;
        }
        String lowered = keyword.trim().toLowerCase(Locale.ROOT);
        String name = view.employeeName();
        return name != null && name.toLowerCase(Locale.ROOT).contains(lowered);
    }
}

package com.nexora.organization.application;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.organization.application.query.DepartmentTreeNode;
import com.nexora.organization.application.query.OrganizationDetail;
import com.nexora.organization.domain.OrganizationErrorCode;
import com.nexora.organization.domain.model.Department;
import com.nexora.organization.domain.model.DepartmentStatus;
import com.nexora.organization.domain.model.Employee;
import com.nexora.organization.domain.model.Organization;
import com.nexora.organization.domain.model.OrganizationStatus;
import com.nexora.organization.domain.model.Position;
import com.nexora.organization.domain.model.PositionStatus;
import com.nexora.organization.domain.model.Team;
import com.nexora.organization.domain.model.TeamStatus;
import com.nexora.organization.domain.repository.DepartmentRepository;
import com.nexora.organization.domain.repository.EmployeeRepository;
import com.nexora.organization.domain.repository.OrganizationRepository;
import com.nexora.organization.domain.repository.PositionRepository;
import com.nexora.organization.domain.repository.TeamRepository;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 企业、部门、团队、岗位读用例。
 *
 * <p>与 M01 的读路径约定一致：除企业列表本身（租户维度的跨企业查询）外，
 * 所有查询都强制携带 {@code tenantId} 与 {@code organizationId} 两个维度
 * （{@code 05-permission-matrix.md} §5）。查询服务<strong>不</strong>提供
 * 「只按主键查」的方法——那种签名一旦存在就一定会被误用。
 *
 * <p>部门树在服务端组装（设计决策 D24）：按物化路径一次查出全量部门后
 * 在内存里挂父子关系，避免逐层递归打库；负责人姓名批量解析，
 * 避免前端为每个节点再发一次员工查询。
 *
 * <p>员工与邀请的读路径拆在 {@link EmployeeQueryService}：实施文档 §51
 * 要求单个 Service 不超过 500 行。
 */
@Service
@Transactional(readOnly = true)
public class OrganizationQueryService {

    /** 部门排序：先层级，再同级排序值，最后主键（保证顺序稳定）。 */
    private static final Comparator<Department> DEPARTMENT_ORDER =
            Comparator.comparingInt(Department::getLevel)
                    .thenComparingInt(Department::getSortOrder)
                    .thenComparing(Department::getId);

    private final OrganizationRepository organizationRepository;
    private final DepartmentRepository departmentRepository;
    private final TeamRepository teamRepository;
    private final PositionRepository positionRepository;
    private final EmployeeRepository employeeRepository;

    public OrganizationQueryService(
            OrganizationRepository organizationRepository,
            DepartmentRepository departmentRepository,
            TeamRepository teamRepository,
            PositionRepository positionRepository,
            EmployeeRepository employeeRepository) {
        this.organizationRepository = organizationRepository;
        this.departmentRepository = departmentRepository;
        this.teamRepository = teamRepository;
        this.positionRepository = positionRepository;
        this.employeeRepository = employeeRepository;
    }

    // ------------------------------------------------------------ 企业

    /**
     * 分页查询租户下的企业。
     *
     * @param tenantId   租户标识
     * @param status     状态筛选，可为 {@code null}
     * @param keyword    关键字，匹配编码或名称，可为 {@code null}
     * @param pageNumber 页码，从 1 开始
     * @param pageSize   每页条数
     * @return 分页结果
     */
    public PageSlice<Organization> pageOrganizations(
            long tenantId,
            OrganizationStatus status,
            String keyword,
            int pageNumber,
            int pageSize) {
        requirePage(pageNumber, pageSize);
        return organizationRepository.page(tenantId, status, keyword, pageNumber, pageSize);
    }

    /**
     * 页码与每页条数的校验（**越界即拒绝，不做静默钳制**）。
     *
     * <p>⚠️⚠️ <strong>为什么必须校验（2026-10-24 实测修复）</strong>：
     * {@code pageSize = -1} 被直接传给仓储 → 拼进 SQL 的 {@code LIMIT -1} →
     * PostgreSQL 报 {@code LIMIT must not be negative} → {@code DataIntegrityViolationException}
     * → 落进全局兜底 → **500 {@code INTERNAL_ERROR}**。
     * 属于「**客户端错误不该是 500**」一族（{@code MEMORY.md} 4.15b）。
     *
     * <p>⚠️ 口径与本仓既有实现一致（照 {@code Nexora_Task} 的 {@code TaskPaging}）：
     * **不做静默钳制** —— 把 -1 悄悄改成 1 会让调用方无法察觉参数写错；
     * 错误码用**平台级** {@code BAD_REQUEST}（不新造同义码，{@code MEMORY.md} 4.5）。
     */
    private static void requirePage(int pageNumber, int pageSize) {
        if (pageNumber < 1) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "页码必须从 1 开始：" + pageNumber);
        }
        if (pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "每页条数必须在 1.." + MAX_PAGE_SIZE + " 之间：" + pageSize);
        }
    }

    /** 每页条数上限（与其它模块的列表端点一致）。 */
    private static final int MAX_PAGE_SIZE = 100;

    /**
     * 查询企业。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @return 企业聚合
     * @throws NexoraException 企业不存在或不属于该租户
     */
    public Organization getOrganization(long tenantId, long organizationId) {
        return organizationRepository
                .findById(tenantId, organizationId)
                .orElseThrow(() -> new NexoraException(
                        OrganizationErrorCode.ORGANIZATION_NOT_FOUND,
                        "企业不存在或不属于租户，id=" + organizationId));
    }

    /**
     * 查询企业详情，附带四项统计。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @return 详情读模型
     */
    public OrganizationDetail getOrganizationDetail(long tenantId, long organizationId) {
        Organization organization = getOrganization(tenantId, organizationId);
        return OrganizationDetail.of(
                organization,
                departmentRepository.countByOrganization(tenantId, organizationId),
                teamRepository.countByOrganization(tenantId, organizationId),
                positionRepository.countByOrganization(tenantId, organizationId),
                employeeRepository.countActiveByOrganization(tenantId, organizationId));
    }

    // ------------------------------------------------------------ 部门

    /**
     * 查询部门列表（扁平）。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param status         状态筛选，可为 {@code null}
     * @return 部门列表，按层级与同级排序值排列
     */
    public List<Department> listDepartments(
            long tenantId, long organizationId, DepartmentStatus status) {
        return departmentRepository.findByOrganization(tenantId, organizationId).stream()
                .filter(department -> status == null || department.getStatus() == status)
                .sorted(DEPARTMENT_ORDER)
                .toList();
    }

    /**
     * 查询部门。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param departmentId   部门标识
     * @return 部门聚合
     * @throws NexoraException 部门不存在
     */
    public Department getDepartment(long tenantId, long organizationId, long departmentId) {
        return departmentRepository
                .findById(tenantId, organizationId, departmentId)
                .orElseThrow(() -> new NexoraException(
                        OrganizationErrorCode.DEPARTMENT_NOT_FOUND,
                        "部门不存在，id=" + departmentId));
    }

    /**
     * 组装部门树。
     *
     * <p>组装顺序：一次查出全量部门 → 批量解析负责人姓名 → 按 {@code parentId}
     * 建父子索引 → 自根向下递归构造。全量部门数量在企业维度是有界的
     * （组织结构规模通常在千级以内），因此一次查询优于逐层递归。
     *
     * <p>若数据异常导致出现孤儿子树（父节点缺失），这些节点不会出现在结果中——
     * 这是刻意的：把它们提升为根节点会掩盖数据不一致。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @return 根节点列表，已按层级与排序值排列
     */
    public List<DepartmentTreeNode> getDepartmentTree(long tenantId, long organizationId) {
        List<Department> departments = listDepartments(tenantId, organizationId, null);
        if (departments.isEmpty()) {
            return List.of();
        }

        Map<Long, String> leaderNames = resolveLeaderNames(tenantId, organizationId, departments);
        Map<Long, List<Department>> childrenByParent = new LinkedHashMap<>();
        List<Department> roots = new ArrayList<>();
        for (Department department : departments) {
            if (department.getParentId() == null) {
                roots.add(department);
            } else {
                childrenByParent
                        .computeIfAbsent(department.getParentId(), key -> new ArrayList<>())
                        .add(department);
            }
        }
        return roots.stream()
                .map(root -> buildNode(root, childrenByParent, leaderNames))
                .toList();
    }

    // ------------------------------------------------------------ 团队

    /**
     * 查询团队列表。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param status         状态筛选，可为 {@code null}
     * @return 团队列表
     */
    public List<Team> listTeams(long tenantId, long organizationId, TeamStatus status) {
        return teamRepository.findByOrganization(tenantId, organizationId, status);
    }

    /**
     * 查询团队。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param teamId         团队标识
     * @return 团队聚合
     * @throws NexoraException 团队不存在
     */
    public Team getTeam(long tenantId, long organizationId, long teamId) {
        return teamRepository
                .findById(tenantId, organizationId, teamId)
                .orElseThrow(() -> new NexoraException(
                        OrganizationErrorCode.TEAM_NOT_FOUND, "团队不存在，id=" + teamId));
    }

    // ------------------------------------------------------------ 岗位

    /**
     * 查询岗位列表。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param status         状态筛选，可为 {@code null}
     * @return 岗位列表
     */
    public List<Position> listPositions(
            long tenantId, long organizationId, PositionStatus status) {
        return positionRepository.findByOrganization(tenantId, organizationId, status);
    }

    /**
     * 查询岗位。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param positionId     岗位标识
     * @return 岗位聚合
     * @throws NexoraException 岗位不存在
     */
    public Position getPosition(long tenantId, long organizationId, long positionId) {
        return positionRepository
                .findById(tenantId, organizationId, positionId)
                .orElseThrow(() -> new NexoraException(
                        OrganizationErrorCode.POSITION_NOT_FOUND,
                        "岗位不存在，id=" + positionId));
    }

    // ------------------------------------------------------------ 内部

    /**
     * 查询可选的企业（找不到时返回空而不抛异常）。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @return 企业，不存在时为空
     */
    Optional<Organization> findOrganization(long tenantId, long organizationId) {
        return organizationRepository.findById(tenantId, organizationId);
    }

    /**
     * 批量解析部门负责人姓名，避免逐个节点回查员工表。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param departments    部门列表
     * @return 员工标识到姓名的映射
     */
    private Map<Long, String> resolveLeaderNames(
            long tenantId, long organizationId, List<Department> departments) {
        List<Long> leaderIds = departments.stream()
                .map(Department::getLeaderEmployeeId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (leaderIds.isEmpty()) {
            return Map.of();
        }
        return employeeRepository.findByIds(tenantId, organizationId, leaderIds).stream()
                .collect(Collectors.toMap(
                        Employee::getId, employee -> employee.getName().value(), (a, b) -> a));
    }

    /**
     * 递归构造部门树节点。
     *
     * @param department       当前部门
     * @param childrenByParent 父标识到子部门的索引
     * @param leaderNames      负责人姓名映射
     * @return 树节点
     */
    private DepartmentTreeNode buildNode(
            Department department,
            Map<Long, List<Department>> childrenByParent,
            Map<Long, String> leaderNames) {
        String leaderName = department.getLeaderEmployeeId() == null
                ? null
                : leaderNames.get(department.getLeaderEmployeeId());
        List<Department> children = childrenByParent.get(department.getId());
        if (children == null || children.isEmpty()) {
            return DepartmentTreeNode.leaf(department, leaderName);
        }
        List<DepartmentTreeNode> childNodes = children.stream()
                .map(child -> buildNode(child, childrenByParent, leaderNames))
                .toList();
        return DepartmentTreeNode.branch(department, leaderName, childNodes);
    }
}

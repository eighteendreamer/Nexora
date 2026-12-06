package com.nexora.organization.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.organization.application.query.EmployeeDepartmentView;
import com.nexora.organization.application.query.EmployeeDetail;
import com.nexora.organization.application.query.EmployeeTeamView;
import com.nexora.organization.domain.OrganizationErrorCode;
import com.nexora.organization.domain.model.Department;
import com.nexora.organization.domain.model.Employee;
import com.nexora.organization.domain.model.EmployeeDepartment;
import com.nexora.organization.domain.model.EmployeeTeam;
import com.nexora.organization.domain.model.InvitationStatus;
import com.nexora.organization.domain.model.OrganizationInvitation;
import com.nexora.organization.domain.model.Team;
import com.nexora.organization.domain.repository.DepartmentRepository;
import com.nexora.organization.domain.repository.EmployeeDepartmentRepository;
import com.nexora.organization.domain.repository.EmployeeQuery;
import com.nexora.organization.domain.repository.EmployeeRepository;
import com.nexora.organization.domain.repository.EmployeeTeamRepository;
import com.nexora.organization.domain.repository.OrganizationInvitationRepository;
import com.nexora.organization.domain.repository.PositionRepository;
import com.nexora.organization.domain.repository.TeamRepository;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 员工与邀请读用例。
 *
 * <p>所有查询强制携带 {@code tenantId} 与 {@code organizationId} 两个维度，
 * 与 {@link OrganizationQueryService} 的约定一致。
 *
 * <p>归属视图（{@code EmployeeDepartmentView} / {@code EmployeeTeamView}）
 * 会把部门 / 团队名称一并解析：调用方需要展示名称，让它拿标识再查一次
 * 会制造 N+1。索引在单次请求内建立一次，供同一批关系复用。
 */
@Service
@Transactional(readOnly = true)
public class EmployeeQueryService {

    private final EmployeeRepository employeeRepository;
    private final EmployeeDepartmentRepository employeeDepartmentRepository;
    private final EmployeeTeamRepository employeeTeamRepository;
    private final DepartmentRepository departmentRepository;
    private final TeamRepository teamRepository;
    private final PositionRepository positionRepository;
    private final OrganizationInvitationRepository invitationRepository;

    @SuppressWarnings("checkstyle:ParameterNumber")
    public EmployeeQueryService(
            EmployeeRepository employeeRepository,
            EmployeeDepartmentRepository employeeDepartmentRepository,
            EmployeeTeamRepository employeeTeamRepository,
            DepartmentRepository departmentRepository,
            TeamRepository teamRepository,
            PositionRepository positionRepository,
            OrganizationInvitationRepository invitationRepository) {
        this.employeeRepository = employeeRepository;
        this.employeeDepartmentRepository = employeeDepartmentRepository;
        this.employeeTeamRepository = employeeTeamRepository;
        this.departmentRepository = departmentRepository;
        this.teamRepository = teamRepository;
        this.positionRepository = positionRepository;
        this.invitationRepository = invitationRepository;
    }

    // ------------------------------------------------------------ 员工

    /**
     * 分页查询员工。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param query          查询条件
     * @param pageNumber     页码，从 1 开始
     * @param pageSize       每页条数
     * @return 分页结果
     */
    public PageSlice<Employee> pageEmployees(
            long tenantId,
            long organizationId,
            EmployeeQuery query,
            int pageNumber,
            int pageSize) {
        return employeeRepository.page(tenantId, organizationId, query, pageNumber, pageSize);
    }

    /**
     * 按当前租户与账号标识查询登录用户的员工档案。
     *
     * <p>用于研发协作模块（任务池「我负责的 / 我提的」、工时登记等）在无特定企业或项目上下文时
     * 解析当前操作人的员工标识；账号未绑定员工时返回空。
     *
     * @param tenantId 租户标识
     * @param userId   账号标识
     * @return 员工档案，未绑定时为空
     */
    public Optional<Employee> findEmployeeByUserId(long tenantId, String userId) {
        if (userId == null || userId.isBlank()) {
            return Optional.empty();
        }
        return employeeRepository.findByUserId(tenantId, userId.trim());
    }

    /**
     * 查询员工。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @return 员工聚合
     * @throws NexoraException 员工不存在
     */
    public Employee getEmployee(long tenantId, long organizationId, long employeeId) {
        return employeeRepository
                .findById(tenantId, organizationId, employeeId)
                .orElseThrow(() -> new NexoraException(
                        OrganizationErrorCode.EMPLOYEE_NOT_FOUND,
                        "员工不存在，id=" + employeeId));
    }

    /**
     * 查询员工详情：档案 + 所属部门 + 所属团队 + 岗位名称。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @return 详情读模型
     */
    public EmployeeDetail getEmployeeDetail(
            long tenantId, long organizationId, long employeeId) {
        Employee employee = getEmployee(tenantId, organizationId, employeeId);
        List<EmployeeDepartmentView> departments =
                listEmployeeDepartments(tenantId, organizationId, employeeId);

        Long primaryDepartmentId = departments.stream()
                .filter(EmployeeDepartmentView::primary)
                .map(EmployeeDepartmentView::departmentId)
                .findFirst()
                .orElse(null);

        String positionName = employee.getPositionId() == null
                ? null
                : positionRepository
                        .findById(tenantId, organizationId, employee.getPositionId())
                        .map(position -> position.getName().value())
                        .orElse(null);

        return new EmployeeDetail(
                employee,
                departments,
                listEmployeeTeams(tenantId, organizationId, employeeId),
                positionName,
                primaryDepartmentId);
    }

    /**
     * 查询员工的部门归属，主部门排在首位。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @return 部门视图列表
     */
    public List<EmployeeDepartmentView> listEmployeeDepartments(
            long tenantId, long organizationId, long employeeId) {
        List<EmployeeDepartment> relations = employeeDepartmentRepository.findByEmployee(
                tenantId, organizationId, employeeId);
        if (relations.isEmpty()) {
            return List.of();
        }
        Map<Long, Department> departments = departmentIndex(tenantId, organizationId);
        return relations.stream()
                .sorted(Comparator.comparing(EmployeeDepartment::isPrimary).reversed())
                .map(relation -> toDepartmentView(relation, departments))
                .toList();
    }

    /**
     * 查询员工与指定部门的归属视图。
     *
     * <p>供「新增归属 / 设为主部门」接口在写操作后返回完整响应使用：
     * 只回写请求参数会让响应里的部门名称永远为空。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @param departmentId   部门标识
     * @return 部门归属视图
     * @throws NexoraException 归属关系不存在
     */
    public EmployeeDepartmentView getEmployeeDepartment(
            long tenantId, long organizationId, long employeeId, long departmentId) {
        EmployeeDepartment relation = employeeDepartmentRepository
                .findByEmployeeAndDepartment(tenantId, organizationId, employeeId, departmentId)
                .orElseThrow(() -> new NexoraException(
                        OrganizationErrorCode.EMPLOYEE_DEPARTMENT_NOT_FOUND,
                        "员工 " + employeeId + " 未归属部门 " + departmentId));
        return toDepartmentView(relation, departmentIndex(tenantId, organizationId));
    }

    /**
     * 查询员工的团队归属。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @return 团队视图列表
     */
    public List<EmployeeTeamView> listEmployeeTeams(
            long tenantId, long organizationId, long employeeId) {
        List<EmployeeTeam> relations = employeeTeamRepository.findByEmployee(
                tenantId, organizationId, employeeId);
        if (relations.isEmpty()) {
            return List.of();
        }
        Map<Long, Team> teams = teamIndex(tenantId, organizationId);
        return relations.stream()
                .map(relation -> toTeamView(relation, teams))
                .toList();
    }

    /**
     * 查询员工与指定团队的归属视图。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @param teamId         团队标识
     * @return 团队归属视图
     * @throws NexoraException 归属关系不存在
     */
    public EmployeeTeamView getEmployeeTeam(
            long tenantId, long organizationId, long employeeId, long teamId) {
        EmployeeTeam relation = employeeTeamRepository
                .findByEmployeeAndTeam(tenantId, organizationId, employeeId, teamId)
                .orElseThrow(() -> new NexoraException(
                        OrganizationErrorCode.EMPLOYEE_TEAM_NOT_FOUND,
                        "员工 " + employeeId + " 不属于团队 " + teamId));
        return toTeamView(relation, teamIndex(tenantId, organizationId));
    }

    // ------------------------------------------------------------ 邀请

    /**
     * 查询企业下的邀请。响应不含令牌（设计决策 D27）。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param status         状态筛选，可为 {@code null}
     * @return 邀请列表，按创建时间倒序
     */
    public List<OrganizationInvitation> listInvitations(
            long tenantId, long organizationId, InvitationStatus status) {
        return invitationRepository.findByOrganization(tenantId, organizationId, status);
    }

    // ------------------------------------------------------------ 内部

    /**
     * 建立部门主键索引，避免逐条关系回查部门表。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @return 部门主键到部门的映射
     */
    private Map<Long, Department> departmentIndex(long tenantId, long organizationId) {
        return departmentRepository.findByOrganization(tenantId, organizationId).stream()
                .collect(Collectors.toMap(Department::getId, Function.identity(), (a, b) -> a));
    }

    /**
     * 建立团队主键索引，避免逐条关系回查团队表。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @return 团队主键到团队的映射
     */
    private Map<Long, Team> teamIndex(long tenantId, long organizationId) {
        return teamRepository.findByOrganization(tenantId, organizationId, null).stream()
                .collect(Collectors.toMap(Team::getId, Function.identity(), (a, b) -> a));
    }

    /**
     * 关系聚合转部门视图。
     *
     * @param relation    关系聚合
     * @param departments 部门索引
     * @return 部门视图
     */
    private static EmployeeDepartmentView toDepartmentView(
            EmployeeDepartment relation, Map<Long, Department> departments) {
        Department department = departments.get(relation.getDepartmentId());
        return new EmployeeDepartmentView(
                relation.getDepartmentId(),
                department == null ? null : department.getCode().value(),
                department == null ? null : department.getName().value(),
                relation.isPrimary(),
                relation.getJoinedAt());
    }

    /**
     * 关系聚合转团队视图。
     *
     * @param relation 关系聚合
     * @param teams    团队索引
     * @return 团队视图
     */
    private static EmployeeTeamView toTeamView(EmployeeTeam relation, Map<Long, Team> teams) {
        Team team = teams.get(relation.getTeamId());
        return new EmployeeTeamView(
                relation.getTeamId(),
                team == null ? null : team.getCode().value(),
                team == null ? null : team.getName().value(),
                relation.getTeamRole(),
                relation.getJoinedAt());
    }
}

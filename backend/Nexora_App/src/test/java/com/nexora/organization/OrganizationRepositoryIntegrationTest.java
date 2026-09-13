package com.nexora.organization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.AbstractIntegrationTest;
import com.nexora.organization.domain.model.Department;
import com.nexora.organization.domain.model.DepartmentCode;
import com.nexora.organization.domain.model.DepartmentName;
import com.nexora.organization.domain.model.DepartmentPath;
import com.nexora.organization.domain.model.Email;
import com.nexora.organization.domain.model.Employee;
import com.nexora.organization.domain.model.EmployeeDepartment;
import com.nexora.organization.domain.model.EmployeeName;
import com.nexora.organization.domain.model.EmployeeNo;
import com.nexora.organization.domain.model.EmployeeStatus;
import com.nexora.organization.domain.model.EmployeeTeam;
import com.nexora.organization.domain.model.InvitationStatus;
import com.nexora.organization.domain.model.Organization;
import com.nexora.organization.domain.model.OrganizationCode;
import com.nexora.organization.domain.model.OrganizationInvitation;
import com.nexora.organization.domain.model.OrganizationName;
import com.nexora.organization.domain.model.OrganizationStatus;
import com.nexora.organization.domain.model.Position;
import com.nexora.organization.domain.model.PositionCode;
import com.nexora.organization.domain.model.PositionName;
import com.nexora.organization.domain.model.Team;
import com.nexora.organization.domain.model.TeamCode;
import com.nexora.organization.domain.model.TeamName;
import com.nexora.organization.domain.repository.DepartmentRepository;
import com.nexora.organization.domain.repository.EmployeeDepartmentRepository;
import com.nexora.organization.domain.repository.EmployeeQuery;
import com.nexora.organization.domain.repository.EmployeeRepository;
import com.nexora.organization.domain.repository.EmployeeTeamRepository;
import com.nexora.organization.domain.repository.OrganizationInvitationRepository;
import com.nexora.organization.domain.repository.OrganizationRepository;
import com.nexora.organization.domain.repository.PositionRepository;
import com.nexora.organization.domain.repository.TeamRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.annotation.Transactional;

/**
 * 组织模块仓储集成测试。
 *
 * <p>对应设计文档 {@code 09-test-plan.md} §3.2。运行在独立的 {@code nexora_test}
 * 库上（见 {@code application-integration.yml}），每个用例在事务中执行并回滚。
 *
 * <p>放在 Nexora_App 而非 Nexora_Organization：集成测试需要完整的 Spring 上下文
 * （数据源、Flyway、MyBatis-Flex 装配），而模块自身不应依赖启动模块。
 *
 * <p>本类重点验证三件在单元测试里<strong>无法</strong>验证的事：
 * <ol>
 *   <li>物化路径前缀查询（依赖真实 SQL 的 {@code LIKE}）；</li>
 *   <li>主部门的部分唯一索引（依赖真实索引，业务层策略只是兜底之外的提示）；</li>
 *   <li>同租户跨企业的数据隔离（依赖每个查询都带上两个维度）。</li>
 * </ol>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Transactional
class OrganizationRepositoryIntegrationTest extends AbstractIntegrationTest {

    private static final String OPERATOR = "integration-test";

    /** 本类固定使用的租户，避免与其它测试数据互相干扰。 */
    private static final long TENANT_ID = 9_100_001L;

    /** 另一个租户，用于验证租户隔离。 */
    private static final long OTHER_TENANT_ID = 9_100_002L;

    @Autowired
    private OrganizationRepository organizationRepository;

    @Autowired
    private DepartmentRepository departmentRepository;

    @Autowired
    private TeamRepository teamRepository;

    @Autowired
    private PositionRepository positionRepository;

    @Autowired
    private EmployeeRepository employeeRepository;

    @Autowired
    private EmployeeDepartmentRepository employeeDepartmentRepository;

    @Autowired
    private EmployeeTeamRepository employeeTeamRepository;

    @Autowired
    private OrganizationInvitationRepository invitationRepository;

    private static String 唯一后缀() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    private static OrganizationCode 唯一企业编码() {
        return OrganizationCode.of("org-" + 唯一后缀());
    }

    private Organization 落库企业(long tenantId) {
        return organizationRepository.save(Organization.create(
                tenantId,
                唯一企业编码(),
                OrganizationName.of("集成测试企业"),
                null,
                null,
                null,
                OPERATOR));
    }

    /** 落库部门并按父节点补全物化路径（两阶段创建，与用例服务一致）。 */
    private Department 落库部门(long tenantId, long organizationId, Department parent, String code) {
        int level = parent == null ? 1 : parent.getLevel() + 1;
        Department department = departmentRepository.save(Department.create(
                tenantId,
                organizationId,
                parent == null ? null : parent.getId(),
                level,
                DepartmentCode.of(code),
                DepartmentName.of(code),
                null,
                0,
                OPERATOR));
        department.finalizePath(parent == null
                ? DepartmentPath.root(department.getId())
                : DepartmentPath.childOf(parent.getPath(), department.getId()));
        return departmentRepository.save(department);
    }

    private Employee 落库员工(long tenantId, long organizationId, String employeeNo) {
        return employeeRepository.save(Employee.create(
                tenantId,
                organizationId,
                EmployeeNo.of(employeeNo),
                EmployeeName.of("张三"),
                Email.of("zhangsan@acme.com"),
                null,
                null,
                OPERATOR));
    }

    @Nested
    @DisplayName("企业仓储")
    class 企业仓储 {

        @Test
        void 保存后可按键与编码查询且主键被回填() {
            Organization saved = 落库企业(TENANT_ID);

            assertThat(saved.getId()).isNotNull().isPositive();
            assertThat(organizationRepository.findById(TENANT_ID, saved.getId()))
                    .isPresent()
                    .get()
                    .extracting(organization -> organization.getCode().value())
                    .isEqualTo(saved.getCode().value());
            assertThat(organizationRepository.findByCode(TENANT_ID, saved.getCode())).isPresent();
            assertThat(organizationRepository.existsByCode(TENANT_ID, saved.getCode())).isTrue();
        }

        @Test
        void 按主键查询必须同时匹配租户() {
            Organization saved = 落库企业(TENANT_ID);

            // 同一企业主键，换成别的租户应当查不到
            assertThat(organizationRepository.findById(OTHER_TENANT_ID, saved.getId())).isEmpty();
        }

        @Test
        void 编码存在性判断按租户隔离() {
            Organization saved = 落库企业(TENANT_ID);

            assertThat(organizationRepository.existsByCode(OTHER_TENANT_ID, saved.getCode()))
                    .isFalse();
        }

        @Test
        void 未找到时应返回空而不抛异常() {
            assertThat(organizationRepository.findById(TENANT_ID, 999_999_999L)).isEmpty();
            assertThat(organizationRepository.findByCode(TENANT_ID, 唯一企业编码())).isEmpty();
        }

        @Test
        void 分页应支持状态筛选与关键字匹配() {
            Organization saved = 落库企业(TENANT_ID);
            String code = saved.getCode().value();

            var byKeyword = organizationRepository.page(TENANT_ID, null, code, 1, 10);
            assertThat(byKeyword.items()).extracting(o -> o.getCode().value()).contains(code);
            assertThat(byKeyword.total()).isPositive();

            var byActive = organizationRepository.page(
                    TENANT_ID, OrganizationStatus.ACTIVE, code, 1, 10);
            assertThat(byActive.items()).isNotEmpty();

            var byDisabled = organizationRepository.page(
                    TENANT_ID, OrganizationStatus.DISABLED, code, 1, 10);
            assertThat(byDisabled.items()).isEmpty();
        }

        @Test
        void 状态变更应持久化() {
            Organization saved = 落库企业(TENANT_ID);
            saved.disable("集成测试", OPERATOR);
            organizationRepository.save(saved);

            assertThat(organizationRepository.findById(TENANT_ID, saved.getId()))
                    .isPresent()
                    .get()
                    .extracting(organization -> organization.getStatus().name())
                    .isEqualTo("DISABLED");
        }
    }

    @Nested
    @DisplayName("部门仓储与物化路径")
    class 部门仓储 {

        @Test
        void 保存后路径应包含自身主键() {
            Organization organization = 落库企业(TENANT_ID);
            Department root = 落库部门(TENANT_ID, organization.getId(), null, "tech");

            assertThat(root.getPath().value()).isEqualTo("/" + root.getId() + "/");
            assertThat(root.getLevel()).isEqualTo(1);
        }

        @Test
        void 子树查询应按路径前缀命中自身与后代且排除兄弟() {
            Organization organization = 落库企业(TENANT_ID);
            long orgId = organization.getId();
            Department root = 落库部门(TENANT_ID, orgId, null, "tech");
            Department child = 落库部门(TENANT_ID, orgId, root, "backend");
            Department grandChild = 落库部门(TENANT_ID, orgId, child, "infra");
            Department sibling = 落库部门(TENANT_ID, orgId, null, "sales");

            List<Long> subtreeIds = departmentRepository
                    .findSubtree(TENANT_ID, orgId, root.getPath()).stream()
                    .map(Department::getId)
                    .toList();

            assertThat(subtreeIds).containsExactlyInAnyOrder(
                    root.getId(), child.getId(), grandChild.getId());
            assertThat(subtreeIds).doesNotContain(sibling.getId());
        }

        @Test
        void 子树查询以中间节点为根时不应返回其祖先() {
            Organization organization = 落库企业(TENANT_ID);
            long orgId = organization.getId();
            Department root = 落库部门(TENANT_ID, orgId, null, "tech");
            Department child = 落库部门(TENANT_ID, orgId, root, "backend");
            Department grandChild = 落库部门(TENANT_ID, orgId, child, "infra");

            List<Long> subtreeIds = departmentRepository
                    .findSubtree(TENANT_ID, orgId, child.getPath()).stream()
                    .map(Department::getId)
                    .toList();

            assertThat(subtreeIds).containsExactlyInAnyOrder(child.getId(), grandChild.getId());
            assertThat(subtreeIds).doesNotContain(root.getId());
        }

        @Test
        void 直接下级查询应区分根与子节点() {
            Organization organization = 落库企业(TENANT_ID);
            long orgId = organization.getId();
            Department root = 落库部门(TENANT_ID, orgId, null, "tech");
            Department child = 落库部门(TENANT_ID, orgId, root, "backend");

            assertThat(departmentRepository.findChildren(TENANT_ID, orgId, null))
                    .extracting(Department::getId)
                    .containsExactly(root.getId());
            assertThat(departmentRepository.findChildren(TENANT_ID, orgId, root.getId()))
                    .extracting(Department::getId)
                    .containsExactly(child.getId());
        }

        @Test
        void 编码存在性判断按企业隔离() {
            Organization orgA = 落库企业(TENANT_ID);
            Organization orgB = 落库企业(TENANT_ID);
            落库部门(TENANT_ID, orgA.getId(), null, "tech");

            assertThat(departmentRepository.existsByCode(
                            TENANT_ID, orgA.getId(), DepartmentCode.of("tech")))
                    .isTrue();
            // 同租户的另一个企业可以使用相同编码
            assertThat(departmentRepository.existsByCode(
                            TENANT_ID, orgB.getId(), DepartmentCode.of("tech")))
                    .isFalse();
        }

        @Test
        void 统计与全量查询应按企业维度() {
            Organization organization = 落库企业(TENANT_ID);
            long orgId = organization.getId();
            Department root = 落库部门(TENANT_ID, orgId, null, "tech");
            落库部门(TENANT_ID, orgId, root, "backend");

            assertThat(departmentRepository.countByOrganization(TENANT_ID, orgId)).isEqualTo(2L);
            assertThat(departmentRepository.findByOrganization(TENANT_ID, orgId)).hasSize(2);
        }

        @Test
        void 同租户跨企业隔离() {
            Organization orgA = 落库企业(TENANT_ID);
            Organization orgB = 落库企业(TENANT_ID);
            Department department = 落库部门(TENANT_ID, orgA.getId(), null, "tech");

            // 部门属于 A 企业，用 B 企业标识查询必须查不到
            assertThat(departmentRepository.findById(
                            TENANT_ID, orgB.getId(), department.getId()))
                    .isEmpty();
            assertThat(departmentRepository.findByOrganization(TENANT_ID, orgB.getId())).isEmpty();
            assertThat(departmentRepository.findSubtree(
                            TENANT_ID, orgB.getId(), department.getPath()))
                    .isEmpty();
        }

        @Test
        void 跨租户隔离() {
            Organization organization = 落库企业(TENANT_ID);
            Department department = 落库部门(TENANT_ID, organization.getId(), null, "tech");

            assertThat(departmentRepository.findById(
                            OTHER_TENANT_ID, organization.getId(), department.getId()))
                    .isEmpty();
            assertThat(departmentRepository.findByOrganization(
                            OTHER_TENANT_ID, organization.getId()))
                    .isEmpty();
        }

        @Test
        void 按租户与主键反查可用于解析所属企业() {
            Organization organization = 落库企业(TENANT_ID);
            Department department = 落库部门(TENANT_ID, organization.getId(), null, "tech");

            assertThat(departmentRepository.findByTenantAndId(TENANT_ID, department.getId()))
                    .isPresent()
                    .get()
                    .extracting(Department::getOrganizationId)
                    .isEqualTo(organization.getId());
            // 仍以租户为硬边界
            assertThat(departmentRepository.findByTenantAndId(OTHER_TENANT_ID, department.getId()))
                    .isEmpty();
        }
    }

    @Nested
    @DisplayName("团队与岗位仓储")
    class 团队与岗位仓储 {

        @Test
        void 团队编码存在性与状态筛选() {
            Organization organization = 落库企业(TENANT_ID);
            long orgId = organization.getId();
            Team team = teamRepository.save(Team.create(
                    TENANT_ID, orgId, TeamCode.of("infra"), TeamName.of("基础设施组"), null, OPERATOR));

            assertThat(teamRepository.existsByCode(TENANT_ID, orgId, TeamCode.of("infra"))).isTrue();
            assertThat(teamRepository.findByOrganization(TENANT_ID, orgId, null)).hasSize(1);
            assertThat(teamRepository.findById(TENANT_ID, orgId, team.getId())).isPresent();
            assertThat(teamRepository.countByOrganization(TENANT_ID, orgId)).isEqualTo(1L);
        }

        @Test
        void 岗位编码存在性与状态筛选() {
            Organization organization = 落库企业(TENANT_ID);
            long orgId = organization.getId();
            Position position = positionRepository.save(Position.create(
                    TENANT_ID,
                    orgId,
                    PositionCode.of("p-backend"),
                    PositionName.of("后端工程师"),
                    5,
                    null,
                    OPERATOR));

            assertThat(positionRepository.existsByCode(
                            TENANT_ID, orgId, PositionCode.of("p-backend")))
                    .isTrue();
            assertThat(positionRepository.findByOrganization(TENANT_ID, orgId, null)).hasSize(1);
            assertThat(positionRepository.findById(TENANT_ID, orgId, position.getId())).isPresent();
            assertThat(positionRepository.countByOrganization(TENANT_ID, orgId)).isEqualTo(1L);
        }
    }

    @Nested
    @DisplayName("员工仓储")
    class 员工仓储 {

        @Test
        void 工号唯一性按租户而非按企业() {
            Organization orgA = 落库企业(TENANT_ID);
            String shared = "E-" + 唯一后缀();
            落库员工(TENANT_ID, orgA.getId(), shared);

            // uk_employee_no 为 (tenant_id, employee_no)：同租户下不可重复
            assertThat(employeeRepository.existsByEmployeeNo(TENANT_ID, EmployeeNo.of(shared)))
                    .isTrue();
            // 换一个租户则可以使用相同工号
            assertThat(employeeRepository.existsByEmployeeNo(OTHER_TENANT_ID, EmployeeNo.of(shared)))
                    .isFalse();
        }

        @Test
        void 按账号反查员工是租户维度() {
            Organization organization = 落库企业(TENANT_ID);
            Employee employee = 落库员工(TENANT_ID, organization.getId(), "E-" + 唯一后缀());
            employee.bindUser("u-" + 唯一后缀(), OPERATOR);
            employeeRepository.save(employee);

            assertThat(employeeRepository.findByUserId(TENANT_ID, employee.getUserId()))
                    .isPresent();
            assertThat(employeeRepository.findByUserId(OTHER_TENANT_ID, employee.getUserId()))
                    .isEmpty();
        }

        @Test
        void 分页应按状态筛选且关键字匹配工号() {
            Organization organization = 落库企业(TENANT_ID);
            long orgId = organization.getId();
            String employeeNo = "E-" + 唯一后缀();
            落库员工(TENANT_ID, orgId, employeeNo);

            var byStatus = employeeRepository.page(
                    TENANT_ID,
                    orgId,
                    new EmployeeQuery(EmployeeStatus.PENDING, null, null, null),
                    1,
                    10);
            assertThat(byStatus.items()).extracting(e -> e.getEmployeeNo().value())
                    .contains(employeeNo);

            var byKeyword = employeeRepository.page(
                    TENANT_ID,
                    orgId,
                    new EmployeeQuery(null, null, null, employeeNo),
                    1,
                    10);
            assertThat(byKeyword.items()).extracting(e -> e.getEmployeeNo().value())
                    .contains(employeeNo);

            var byActive = employeeRepository.page(
                    TENANT_ID,
                    orgId,
                    new EmployeeQuery(EmployeeStatus.ACTIVE, null, null, null),
                    1,
                    10);
            assertThat(byActive.items()).extracting(e -> e.getEmployeeNo().value())
                    .doesNotContain(employeeNo);
        }

        @Test
        void 批量按标识查询应受企业维度约束() {
            Organization orgA = 落库企业(TENANT_ID);
            Organization orgB = 落库企业(TENANT_ID);
            Employee employee = 落库员工(TENANT_ID, orgA.getId(), "E-" + 唯一后缀());

            assertThat(employeeRepository.findByIds(
                            TENANT_ID, orgA.getId(), List.of(employee.getId())))
                    .hasSize(1);
            assertThat(employeeRepository.findByIds(
                            TENANT_ID, orgB.getId(), List.of(employee.getId())))
                    .isEmpty();
        }

        @Test
        void 在职员工统计应排除待入职() {
            Organization organization = 落库企业(TENANT_ID);
            long orgId = organization.getId();
            Employee employee = 落库员工(TENANT_ID, orgId, "E-" + 唯一后缀());

            assertThat(employeeRepository.countActiveByOrganization(TENANT_ID, orgId)).isZero();

            employee.onboard(LocalDate.of(2026, 1, 1), OPERATOR);
            employeeRepository.save(employee);

            assertThat(employeeRepository.countActiveByOrganization(TENANT_ID, orgId)).isEqualTo(1L);
        }
    }

    @Nested
    @DisplayName("归属关系仓储")
    class 归属关系仓储 {

        @Test
        void 部门归属可保存并按员工与部门查询() {
            Organization organization = 落库企业(TENANT_ID);
            long orgId = organization.getId();
            Department department = 落库部门(TENANT_ID, orgId, null, "tech");
            Employee employee = 落库员工(TENANT_ID, orgId, "E-" + 唯一后缀());

            EmployeeDepartment relation = employeeDepartmentRepository.save(
                    EmployeeDepartment.create(
                            TENANT_ID,
                            orgId,
                            employee.getId(),
                            department.getId(),
                            true,
                            LocalDate.of(2026, 1, 1),
                            OPERATOR));

            assertThat(relation.getId()).isNotNull();
            assertThat(employeeDepartmentRepository.findByEmployeeAndDepartment(
                            TENANT_ID, orgId, employee.getId(), department.getId()))
                    .isPresent();
            assertThat(employeeDepartmentRepository.findPrimaryByEmployee(
                            TENANT_ID, orgId, employee.getId()))
                    .isPresent();
            assertThat(employeeDepartmentRepository.findEmployeeIdsByDepartment(
                            TENANT_ID, orgId, department.getId()))
                    .containsExactly(employee.getId());
            assertThat(employeeDepartmentRepository.countByDepartment(
                            TENANT_ID, orgId, department.getId()))
                    .isEqualTo(1L);
        }

        @Test
        void 部门归属删除应返回是否确实删除() {
            Organization organization = 落库企业(TENANT_ID);
            long orgId = organization.getId();
            Department department = 落库部门(TENANT_ID, orgId, null, "tech");
            Employee employee = 落库员工(TENANT_ID, orgId, "E-" + 唯一后缀());
            employeeDepartmentRepository.save(EmployeeDepartment.create(
                    TENANT_ID, orgId, employee.getId(), department.getId(), false, null, OPERATOR));

            assertThat(employeeDepartmentRepository.delete(
                            TENANT_ID, orgId, employee.getId(), department.getId()))
                    .isTrue();
            // 再次删除应返回 false，而不是报错
            assertThat(employeeDepartmentRepository.delete(
                            TENANT_ID, orgId, employee.getId(), department.getId()))
                    .isFalse();
        }

        @Test
        void 一名员工不能同时拥有两个主部门() {
            Organization organization = 落库企业(TENANT_ID);
            long orgId = organization.getId();
            Department first = 落库部门(TENANT_ID, orgId, null, "tech");
            Department second = 落库部门(TENANT_ID, orgId, null, "sales");
            Employee employee = 落库员工(TENANT_ID, orgId, "E-" + 唯一后缀());

            employeeDepartmentRepository.save(EmployeeDepartment.create(
                    TENANT_ID, orgId, employee.getId(), first.getId(), true, null, OPERATOR));

            // 业务层策略会先清除旧标记；这里刻意绕过策略直接插入第二条主部门记录，
            // 验证 uk_emp_dept_primary 部分唯一索引确实在数据库层兜底（设计决策 D20）
            assertThatThrownBy(() -> employeeDepartmentRepository.save(EmployeeDepartment.create(
                            TENANT_ID, orgId, employee.getId(), second.getId(), true, null, OPERATOR)))
                    .isInstanceOf(DataAccessException.class)
                    .hasMessageContaining("uk_emp_dept_primary");
        }

        @Test
        void 同一员工可归属多个非主部门() {
            Organization organization = 落库企业(TENANT_ID);
            long orgId = organization.getId();
            Department first = 落库部门(TENANT_ID, orgId, null, "tech");
            Department second = 落库部门(TENANT_ID, orgId, null, "sales");
            Employee employee = 落库员工(TENANT_ID, orgId, "E-" + 唯一后缀());

            employeeDepartmentRepository.save(EmployeeDepartment.create(
                    TENANT_ID, orgId, employee.getId(), first.getId(), true, null, OPERATOR));
            employeeDepartmentRepository.save(EmployeeDepartment.create(
                    TENANT_ID, orgId, employee.getId(), second.getId(), false, null, OPERATOR));

            assertThat(employeeDepartmentRepository.findByEmployee(
                            TENANT_ID, orgId, employee.getId()))
                    .hasSize(2);
        }

        @Test
        void 团队归属可保存并查询() {
            Organization organization = 落库企业(TENANT_ID);
            long orgId = organization.getId();
            Team team = teamRepository.save(Team.create(
                    TENANT_ID, orgId, TeamCode.of("infra"), TeamName.of("基础设施组"), null, OPERATOR));
            Employee employee = 落库员工(TENANT_ID, orgId, "E-" + 唯一后缀());

            EmployeeTeam relation = employeeTeamRepository.save(EmployeeTeam.create(
                    TENANT_ID, orgId, employee.getId(), team.getId(), "负责人", null, OPERATOR));

            assertThat(relation.getId()).isNotNull();
            assertThat(employeeTeamRepository.findByEmployee(TENANT_ID, orgId, employee.getId()))
                    .hasSize(1);
            assertThat(employeeTeamRepository.findEmployeeIdsByTeam(TENANT_ID, orgId, team.getId()))
                    .containsExactly(employee.getId());
            assertThat(employeeTeamRepository.countByTeam(TENANT_ID, orgId, team.getId()))
                    .isEqualTo(1L);
            assertThat(employeeTeamRepository.delete(
                            TENANT_ID, orgId, employee.getId(), team.getId()))
                    .isTrue();
        }
    }

    @Nested
    @DisplayName("邀请仓储")
    class 邀请仓储 {

        @Test
        void 可按令牌跨企业查询且状态筛选生效() {
            Organization organization = 落库企业(TENANT_ID);
            long orgId = organization.getId();
            String token = "tok-" + 唯一后缀();
            OrganizationInvitation invitation = invitationRepository.save(
                    OrganizationInvitation.create(
                            TENANT_ID,
                            orgId,
                            null,
                            Email.of("lisi@acme.com"),
                            token,
                            7,
                            OPERATOR));

            assertThat(invitation.getId()).isNotNull();
            // findByToken 是刻意的跨企业查询：接受邀请时用户尚不知道企业标识
            assertThat(invitationRepository.findByToken(token)).isPresent();
            assertThat(invitationRepository.findById(TENANT_ID, orgId, invitation.getId()))
                    .isPresent();
            assertThat(invitationRepository.findByOrganization(
                            TENANT_ID, orgId, InvitationStatus.PENDING))
                    .hasSize(1);
            assertThat(invitationRepository.findByOrganization(
                            TENANT_ID, orgId, InvitationStatus.REVOKED))
                    .isEmpty();
            assertThat(invitationRepository.countByOrganization(TENANT_ID, orgId)).isEqualTo(1L);
        }

        @Test
        void 未知令牌应返回空() {
            assertThat(invitationRepository.findByToken("tok-not-exist-" + 唯一后缀())).isEmpty();
        }

        @Test
        void 撤销后状态应持久化() {
            Organization organization = 落库企业(TENANT_ID);
            long orgId = organization.getId();
            String token = "tok-" + 唯一后缀();
            OrganizationInvitation invitation = invitationRepository.save(
                    OrganizationInvitation.create(
                            TENANT_ID, orgId, null, Email.of("lisi@acme.com"), token, 7, OPERATOR));

            invitation.revoke(OPERATOR);
            invitationRepository.save(invitation);

            assertThat(invitationRepository.findByToken(token))
                    .isPresent()
                    .get()
                    .extracting(OrganizationInvitation::getStatus)
                    .isEqualTo(InvitationStatus.REVOKED);
        }

        @Test
        void 同租户跨企业隔离() {
            Organization orgA = 落库企业(TENANT_ID);
            Organization orgB = 落库企业(TENANT_ID);
            OrganizationInvitation invitation = invitationRepository.save(
                    OrganizationInvitation.create(
                            TENANT_ID,
                            orgA.getId(),
                            null,
                            Email.of("lisi@acme.com"),
                            "tok-" + 唯一后缀(),
                            7,
                            OPERATOR));

            assertThat(invitationRepository.findById(
                            TENANT_ID, orgB.getId(), invitation.getId()))
                    .isEmpty();
            assertThat(invitationRepository.findByOrganization(TENANT_ID, orgB.getId(), null))
                    .isEmpty();
        }
    }
}

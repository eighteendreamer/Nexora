package com.nexora.project;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.AbstractIntegrationTest;
import com.nexora.organization.application.DepartmentCommandService;
import com.nexora.organization.application.EmployeeAffiliationCommandService;
import com.nexora.organization.application.EmployeeCommandService;
import com.nexora.organization.application.command.AddEmployeeDepartmentCommand;
import com.nexora.organization.application.command.OnboardEmployeeCommand;
import com.nexora.organization.application.command.ResignEmployeeCommand;
import com.nexora.organization.application.command.MoveDepartmentCommand;
import com.nexora.organization.domain.model.Department;
import com.nexora.organization.domain.model.DepartmentCode;
import com.nexora.organization.domain.model.DepartmentName;
import com.nexora.organization.domain.model.DepartmentPath;
import com.nexora.organization.domain.model.Email;
import com.nexora.organization.domain.model.Employee;
import com.nexora.organization.domain.model.EmployeeName;
import com.nexora.organization.domain.model.EmployeeNo;
import com.nexora.organization.domain.model.Organization;
import com.nexora.organization.domain.model.OrganizationCode;
import com.nexora.organization.domain.model.OrganizationName;
import com.nexora.organization.domain.repository.DepartmentRepository;
import com.nexora.organization.domain.repository.EmployeeRepository;
import com.nexora.organization.domain.repository.OrganizationRepository;
import com.nexora.project.domain.model.DepartmentRef;
import com.nexora.project.domain.model.MemberLeftReason;
import com.nexora.project.domain.model.MemberStatus;
import com.nexora.project.domain.model.Project;
import com.nexora.project.domain.model.ProjectCode;
import com.nexora.project.domain.model.ProjectMember;
import com.nexora.project.domain.model.ProjectName;
import com.nexora.project.domain.model.ProjectRole;
import com.nexora.project.domain.repository.ProjectMemberRepository;
import com.nexora.project.domain.repository.ProjectRepository;
import java.time.LocalDate;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * {@code O-37} 的落地验证：<b>部门移动之后，项目成员的部门路径快照必须被刷新</b>。
 *
 * <h2>⚠️ 为什么这个用例必须「真提交」</h2>
 * <p>监听器用的是 {@code @ApplicationModuleListener}，它的语义是
 * <b>发布方事务提交之后</b>才执行。若本类加 {@code @Transactional}，
 * 事务永远不提交（测试结束回滚）→ 监听器<b>一次都不会跑</b>，用例会以
 * 「什么都没发生」的形式通过 —— 那是假绿（{@code MEMORY.md} 2.10）。
 * → 因此本类<b>刻意不加</b> {@code @Transactional}，改为在 {@link #清理()} 里显式删数据。
 *
 * <h2>⚠️ 它钉住的是哪条链路</h2>
 * <pre>
 * M02 移动部门（子树 path 全部重建）→ 提交 → 发 DepartmentMovedEvent
 *   → M06 监听器算出「旧前缀 / 新前缀」→ 按前缀重写 project_member.department_path
 *   → 项目可见性按新路径过滤（旧路径会把整棵子树的人都过滤掉 → 静默漏见）
 * </pre>
 * <p>链路上任何一段断了都<b>不报错</b>：快照还是旧值，而按旧路径过滤的结果
 * 表现为「这些人突然看不到项目了」—— 没有异常、没有日志（除本模块新增的 WARN）。
 */
@DisplayName("O-37：部门移动后项目成员快照必须刷新")
class DepartmentMoveSnapshotRefreshIntegrationTest extends AbstractIntegrationTest {

    /** 专用租户，避免与其它集成测试的数据互相干扰。 */
    private static final long TENANT_ID = 9_500_601L;

    /**
     * 企业标识。
     *
     * <p>⚠️ 不能写死：{@code core.department} 有外键 {@code fk_department_organization}
     * → 必须先在 {@code core.organization} 里有一行真实企业，而它的 id 是自增的。
     */
    private long organizationId;

    private static final String OPERATOR = "system";

    /** 等待异步监听器的最长时间（毫秒）。监听器当前是同步的，这里只作兜底。 */
    private static final long AWAIT_MILLIS = 3_000L;

    @Autowired
    private OrganizationRepository organizationRepository;

    @Autowired
    private DepartmentRepository departmentRepository;

    @Autowired
    private DepartmentCommandService departmentCommandService;

    @Autowired
    private EmployeeRepository employeeRepository;

    @Autowired
    private EmployeeCommandService employeeCommandService;

    @Autowired
    private EmployeeAffiliationCommandService employeeAffiliationCommandService;

    @Autowired
    private ProjectRepository projectRepository;

    @Autowired
    private ProjectMemberRepository memberRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    /**
     * 每个用例前清一遍 —— 本类不参与事务回滚，数据会真的留在库里。
     *
     * <p>⚠️ 顺序不能反：{@code project_member} 有指向 {@code project} 的外键。
     */
    @BeforeEach
    void 准备() {
        删数据();
        // 造一个真实企业：core.department.organization_id 有外键，不能凭空写一个 id
        organizationId = organizationRepository.save(Organization.create(
                        TENANT_ID,
                        OrganizationCode.of("org-snap"),
                        OrganizationName.of("快照刷新测试企业"),
                        null,
                        null,
                        null,
                        OPERATOR))
                .getId();
    }

    /** 用例结束后同样清理，避免污染后续测试与本地库。 */
    @AfterEach
    void 收尾() {
        删数据();
    }

    /**
     * 只删数据（不建任何东西）。
     *
     * <p>⚠️ 顺序不能反：{@code project_member} → {@code project} → {@code department} → {@code organization}
     * 正好是外键依赖的反序。{@code @AfterEach} 只能调这个方法 —— 若调「准备」会顺手再建一个企业，
     * 留下垃圾行。
     */
    private void 删数据() {
        jdbcTemplate.update("delete from project.project_member where tenant_id = ?", TENANT_ID);
        jdbcTemplate.update("delete from project.project where tenant_id = ?", TENANT_ID);
        jdbcTemplate.update("delete from core.employee_department where tenant_id = ?", TENANT_ID);
        jdbcTemplate.update("delete from core.employee where tenant_id = ?", TENANT_ID);
        jdbcTemplate.update("delete from core.department where tenant_id = ?", TENANT_ID);
        jdbcTemplate.update("delete from core.organization where tenant_id = ?", TENANT_ID);
    }

    // ------------------------------------------------------------ 夹具

    /**
     * 造一个部门。
     *
     * <p>⚠️ 层级与父部门必须自洽：{@code Department.create} 会校验
     * 「根部门（{@code parentId = null}）层级必须为 1」「非根部门层级必须大于 1」。
     *
     * @param code     编码
     * @param name     名称
     * @param parentId 父部门标识（根部门传 {@code null}）
     * @param level    层级（根部门 1，其子 2，见 {@code DepartmentTreeService#levelFor}）
     * @param path     物化路径（必须带尾斜杠且以自身 id 结尾 —— 保存拿到 id 后才算得出）
     * @return 已持久化的部门
     */
    private Department 造部门(
            String code,
            String name,
            Long parentId,
            int level,
            java.util.function.LongFunction<String> path) {
        Department department = Department.create(
                TENANT_ID,
                organizationId,
                parentId,
                level,
                DepartmentCode.of(code),
                DepartmentName.of(name),
                null,
                0,
                OPERATOR);
        departmentRepository.save(department);
        department.finalizePath(new DepartmentPath(path.apply(department.getId())));
        return departmentRepository.save(department);
    }

    /**
     * 造一个<b>在职</b>员工（{@code Employee.create} 出来是 PENDING，
     * 而换部门/离职都要求 ACTIVE）。
     *
     * @param employeeNo 工号
     * @return 员工标识
     */
    private long 造员工(String employeeNo) {
        Employee employee = employeeRepository.save(Employee.create(
                TENANT_ID,
                organizationId,
                EmployeeNo.of(employeeNo),
                EmployeeName.of("快照测试员工"),
                Email.of(employeeNo.toLowerCase() + "@example.com"),
                null,
                null,
                OPERATOR));
        employeeCommandService.onboardEmployee(
                TENANT_ID,
                organizationId,
                employee.getId(),
                new OnboardEmployeeCommand(LocalDate.now()),
                OPERATOR);
        return employee.getId();
    }

    private long 造项目(String code) {
        Project project = Project.create(
                TENANT_ID,
                organizationId,
                new ProjectCode(code),
                new ProjectName("项目 " + code),
                null,
                null,
                null,
                null,
                OPERATOR);
        return projectRepository.save(project).id();
    }

    private void 加入成员(long projectId, long employeeId, DepartmentRef department) {
        memberRepository.save(ProjectMember.join(
                TENANT_ID, projectId, employeeId, null, ProjectRole.MEMBER, department, OPERATOR));
    }

    private Optional<String> 快照路径(long projectId, long employeeId) {
        return memberRepository.find(TENANT_ID, projectId, employeeId)
                .map(ProjectMember::department)
                .map(DepartmentRef::path);
    }

    /**
     * 轮询直到条件成立（监听器异步时也能用）。
     *
     * @param what      断言描述
     * @param condition 条件
     */
    private void 等到达成(String what, Supplier<Boolean> condition) {
        long deadline = System.currentTimeMillis() + AWAIT_MILLIS;
        while (System.currentTimeMillis() < deadline) {
            if (Boolean.TRUE.equals(condition.get())) {
                return;
            }
            try {
                Thread.sleep(50L);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("等待被中断", interrupted);
            }
        }
        assertThat(condition.get()).as(what).isTrue();
    }

    // ------------------------------------------------------------ 用例

    @Test
    @DisplayName("部门自身移动 → 成员快照从旧路径改成新路径")
    void 部门自身移动后快照刷新() {
        Department target = 造部门("SNAP-A", "移动目标", null, 1, id -> "/" + id + "/");
        Department moving = 造部门("SNAP-B", "被移动", null, 1, id -> "/" + id + "/");
        long projectId = 造项目("SNAP1");
        加入成员(projectId, 60_001L, new DepartmentRef(moving.getId(), moving.getPath().value()));

        String oldPath = moving.getPath().value();
        departmentCommandService.moveDepartment(
                TENANT_ID,
                organizationId,
                moving.getId(),
                new MoveDepartmentCommand(target.getId(), "集成测试：移动到另一个根部门下", true),
                OPERATOR);

        String expected = target.getPath().value() + moving.getId() + "/";
        assertThat(expected).as("夹具自检：新旧路径必须不同，否则这个用例什么都证明不了")
                .isNotEqualTo(oldPath);
        等到达成("成员快照应变成新路径 " + expected,
                () -> 快照路径(projectId, 60_001L).map(expected::equals).orElse(false));
        assertThat(快照路径(projectId, 60_001L)).contains(expected);
    }

    @Test
    @DisplayName("整棵子树移动 → 子部门成员的快照也一起刷新")
    void 子树移动后子孙快照刷新() {
        Department target = 造部门("SNAP-C", "新的根", null, 1, id -> "/" + id + "/");
        Department moving = 造部门("SNAP-D", "被移动的父部门", null, 1, id -> "/" + id + "/");
        // 子部门的路径 = 父路径 + 自己 id + "/"
        Department child = 造部门(
                "SNAP-E", "子部门", moving.getId(), 2, id -> moving.getPath().value() + id + "/");
        long projectId = 造项目("SNAP2");
        加入成员(projectId, 60_002L, new DepartmentRef(child.getId(), child.getPath().value()));

        departmentCommandService.moveDepartment(
                TENANT_ID,
                organizationId,
                moving.getId(),
                new MoveDepartmentCommand(target.getId(), "集成测试：整棵子树移动", true),
                OPERATOR);

        String expectedChildPath = target.getPath().value() + moving.getId() + "/" + child.getId() + "/";
        等到达成("子部门成员的快照应跟着整棵子树一起变",
                () -> 快照路径(projectId, 60_002L).map(expectedChildPath::equals).orElse(false));
        assertThat(快照路径(projectId, 60_002L)).contains(expectedChildPath);
    }

    @Test
    @DisplayName("前缀必须带尾斜杠：相邻编号部门（/1/5/ vs /1/50/）不被误改")
    void 相邻编号部门不被误改() {
        Department target = 造部门("SNAP-F", "新的根", null, 1, id -> "/" + id + "/");
        Department moving = 造部门("SNAP-G", "被移动", null, 1, id -> "/" + id + "/");
        // ⚠️ 这条成员不在被移动的子树里：它的路径与 moving 的路径「编号相邻」，
        //    若前缀少了尾斜杠就会被一起改掉 —— 那是静默的跨部门越权/漏见。
        Department neighbour = 造部门("SNAP-H", "相邻部门", null, 1, id -> "/" + id + "/");
        long projectId = 造项目("SNAP3");
        加入成员(projectId, 60_003L, new DepartmentRef(moving.getId(), moving.getPath().value()));
        加入成员(projectId, 60_004L,
                new DepartmentRef(neighbour.getId(), neighbour.getPath().value()));

        departmentCommandService.moveDepartment(
                TENANT_ID,
                organizationId,
                moving.getId(),
                new MoveDepartmentCommand(target.getId(), "集成测试：相邻编号隔离", true),
                OPERATOR);

        String expected = target.getPath().value() + moving.getId() + "/";
        等到达成("被移动部门的成员应刷新",
                () -> 快照路径(projectId, 60_003L).map(expected::equals).orElse(false));
        assertThat(快照路径(projectId, 60_004L))
                .as("⚠️ 相邻编号部门的成员快照不能被动过")
                .contains(neighbour.getPath().value());
    }

    @Test
    @DisplayName("没有部门快照的成员不受影响（NULL 不能被前缀匹配命中）")
    void 无快照成员不受影响() {
        Department target = 造部门("SNAP-I", "新的根", null, 1, id -> "/" + id + "/");
        Department moving = 造部门("SNAP-J", "被移动", null, 1, id -> "/" + id + "/");
        long projectId = 造项目("SNAP4");
        加入成员(projectId, 60_005L, new DepartmentRef(moving.getId(), moving.getPath().value()));
        加入成员(projectId, 60_006L, null);

        String expected = target.getPath().value() + moving.getId() + "/";
        departmentCommandService.moveDepartment(
                TENANT_ID,
                organizationId,
                moving.getId(),
                new MoveDepartmentCommand(target.getId(), "集成测试：NULL 快照", true),
                OPERATOR);

        等到达成("有快照的成员应刷新",
                () -> 快照路径(projectId, 60_005L).map(expected::equals).orElse(false));
        assertThat(快照路径(projectId, 60_006L))
                .as("⚠️ 快照为 NULL 的成员不应被写入任何路径")
                .isEmpty();
    }

    // ------------------------------------------------------------ 员工侧（O-37 的「连带失效」）

    @Test
    @DisplayName("员工换主部门 → 所有项目的快照跟着改")
    void 员工换部门后快照刷新() {
        Department from = 造部门("SNAP-K", "原部门", null, 1, id -> "/" + id + "/");
        Department to = 造部门("SNAP-L", "新部门", null, 1, id -> "/" + id + "/");
        long employeeId = 造员工("E-SNAP-1");
        long projectId = 造项目("SNAP5");
        加入成员(projectId, employeeId, new DepartmentRef(from.getId(), from.getPath().value()));

        // 真实链路：M02 新增归属并设为主部门 → 发 EmployeeDepartmentChangedEvent
        employeeAffiliationCommandService.addEmployeeDepartment(
                TENANT_ID,
                organizationId,
                employeeId,
                new AddEmployeeDepartmentCommand(to.getId(), true, LocalDate.now()),
                OPERATOR);

        等到达成("换部门后快照应变成新部门路径",
                () -> 快照路径(projectId, employeeId)
                        .map(to.getPath().value()::equals)
                        .orElse(false));
        assertThat(快照路径(projectId, employeeId)).contains(to.getPath().value());
    }

    @Test
    @DisplayName("员工离职 → 他在所有项目的成员身份被回收（不再是 ACTIVE）")
    void 员工离职后成员身份被回收() {
        Department department = 造部门("SNAP-M", "所在部门", null, 1, id -> "/" + id + "/");
        long employeeId = 造员工("E-SNAP-2");
        long projectId = 造项目("SNAP6");
        加入成员(projectId, employeeId,
                new DepartmentRef(department.getId(), department.getPath().value()));
        assertThat(memberRepository.find(TENANT_ID, projectId, employeeId).orElseThrow().status())
                .as("前置：加入后是 ACTIVE")
                .isEqualTo(MemberStatus.ACTIVE);

        employeeCommandService.resignEmployee(
                TENANT_ID,
                organizationId,
                employeeId,
                new ResignEmployeeCommand(LocalDate.now(), "集成测试：离职回收", true),
                OPERATOR);

        等到达成("离职后成员身份应变成 INACTIVE",
                () -> memberRepository.find(TENANT_ID, projectId, employeeId)
                        .map(member -> member.status() == MemberStatus.INACTIVE)
                        .orElse(false));
        assertThat(memberRepository.find(TENANT_ID, projectId, employeeId).orElseThrow().leftReason())
                .as("⚠️ 离开原因必须是 RESIGNED（后续治理依赖这个区分）")
                .isEqualTo(MemberLeftReason.RESIGNED);
    }
}

package com.nexora.testcase.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.Degradation;
import com.nexora.core.common.response.DegradationCollector;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.tenant.TenantContext;
import com.nexora.organization.api.EmployeeSnapshot;
import com.nexora.project.api.ProjectRole;
import com.nexora.project.api.VisibleProjects;
import com.nexora.testcase.domain.TestCaseErrorCode;
import com.nexora.testcase.domain.model.TestCase;
import com.nexora.testcase.domain.model.TestProject;
import com.nexora.testcase.domain.repository.TestCaseRepository;
import com.nexora.testcase.domain.repository.TestProjectRepository;
import com.nexora.testcase.infrastructure.OrganizationFacadeAdapter;
import com.nexora.testcase.infrastructure.ProjectFacadeAdapter;
import com.nexora.testcase.infrastructure.RequirementFacadeAdapter;
import com.nexora.testcase.infrastructure.TaskFacadeAdapter;
import com.nexora.testcase.infrastructure.TestCaseSettings;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 用例访问守卫：把「可见性 → 容器可写 → 项目角色」这几步的<strong>唯一实现</strong>收在一处。
 *
 * <p>执行顺序<strong>不可调换</strong>（{@code 05-permission-matrix.md} §6.2 的 7 步）：
 *
 * <pre>
 * ① 拦截器：@RequiresPermission("testcase:xxx")  无权限 → 403                     【能力】
 * ② 本类：按 (tenantId, id) + 可见性加载用例      不可见 → 404 TEST_CASE_NOT_FOUND  【可见性】
 * ③ 本类：M06 的 isProjectWritable               已归档 → 403 TEST_CASE_NOT_WRITABLE 【状态 ④a】
 * ④ 本类：本地测试项目 status                     已归档 → 403 TEST_CASE_NOT_WRITABLE 【状态 ④b】
 * ⑤ 本类：ProjectRole.atLeast(MEMBER) 或 governor 不足   → 403 TEST_CASE_NOT_WRITABLE 【身份】
 * ⑥ 聚合 / 策略：状态机、层级、跨模块可写性         → 各自的错误码                   【内控】
 * ⑦ 持久化：带 version 条件更新                   0 行   → 409 VERSION_CONFLICT      【并发】
 * </pre>
 *
 * <p><strong>② 必须在 ③④⑤ 之前</strong>：不先确认可见性就返回 403 会泄露存在性
 * ——攻击者可以用 403/404 的差别枚举出「哪些用例 id 是存在的」。
 *
 * <p><strong>③④ 必须在 ⑤ 之前</strong>：归档容器下的写操作应统一返回
 * 「不可写」，与调用者身份无关。否则「项目已归档」会按调用者的角色
 * 呈现为不同的错误，用户看到的提示取决于他是谁。
 *
 * <p>⚠️ <strong>第 ④ 步是 M09 相对 M08 多出来的一层</strong>：
 * M09 有<strong>两层容器</strong>（M06 项目 + M09 测试项目）。
 * 两者<strong>共用同一个错误码</strong>（{@code TEST_CASE_NOT_WRITABLE}），
 * 但文案必须能区分——因为<strong>三者的排查动作不同</strong>
 * （恢复用例 / 取消测试项目归档 / 取消项目归档）。
 *
 * <p><strong>可见性一律走 M06 的 {@code ProjectVisibilityFacade}</strong>，
 * 本类<strong>不自己写任何过滤逻辑</strong>：用例不存 {@code organization_id}，
 * 也拿不到 {@code project_member} 表，自行拼条件会产生两套可见性真相
 * （硬约束 ②）。本类只把 M06 的 {@code VisibleProjects} 翻译成
 * 「不受限 / 项目集合」两种形态。
 *
 * <p><strong>治理者规则（继承 M06）</strong>：数据范围为 {@code ALL} 的调用方
 * 在项目内<strong>等同 {@code OWNER}</strong>。本类在治理者执行写操作时记
 * WARN 日志——那是一处权力集中点，频繁出现说明「项目角色配置不合理」
 * 或「有人在越权巡视」，两者都值得被看见。
 */
@Component("testCaseAccessGuard")
public class TestCaseAccessGuard {

    private static final Logger log = LoggerFactory.getLogger(TestCaseAccessGuard.class);

    private final TestCaseRepository testCaseRepository;
    private final TestProjectRepository testProjectRepository;
    private final ProjectFacadeAdapter projectAdapter;
    private final OrganizationFacadeAdapter organizationAdapter;
    private final RequirementFacadeAdapter requirementAdapter;
    private final TaskFacadeAdapter taskAdapter;
    private final CurrentOperatorResolver operatorResolver;
    private final TestCaseSettings settings;

    /**
     * 构造守卫。
     *
     * @param testCaseRepository  用例仓储
     * @param testProjectRepository 测试项目仓储（第 ④b 步的本地判定）
     * @param projectAdapter      M06 适配器（可见性 / 项目可写 / 项目角色 / 标签）
     * @param organizationAdapter M02 适配器（当前用户的员工身份）
     * @param requirementAdapter  M07 适配器（降级记录的来源之一）
     * @param taskAdapter         M08 适配器（降级记录的来源之一）
     * @param operatorResolver    当前操作人解析器
     * @param settings            本模块配置（可见项目取用上限）
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public TestCaseAccessGuard(
            TestCaseRepository testCaseRepository,
            TestProjectRepository testProjectRepository,
            ProjectFacadeAdapter projectAdapter,
            OrganizationFacadeAdapter organizationAdapter,
            RequirementFacadeAdapter requirementAdapter,
            TaskFacadeAdapter taskAdapter,
            CurrentOperatorResolver operatorResolver,
            TestCaseSettings settings) {
        this.testCaseRepository = testCaseRepository;
        this.testProjectRepository = testProjectRepository;
        this.projectAdapter = projectAdapter;
        this.organizationAdapter = organizationAdapter;
        this.requirementAdapter = requirementAdapter;
        this.taskAdapter = taskAdapter;
        this.operatorResolver = operatorResolver;
        this.settings = settings;
    }

    /**
     * 当前租户标识。
     *
     * <p>租户一律来自服务端上下文，<strong>不接受客户端传入</strong>（契约 §1.2）。
     * 做成可传入的参数会让任何持有 {@code testcase:view} 的用户读到别的租户的用例，
     * 而这类越权不会报错，只会静默串数据。
     *
     * @return 租户标识
     * @throws NexoraException 缺少租户上下文
     */
    public long tenantId() {
        return TenantContext.requireId();
    }

    /**
     * 当前操作人标识（审计与变更记录用）。
     *
     * @return 操作人；未登录时为 {@code anonymous}
     */
    public String operator() {
        return operatorResolver.resolve();
    }

    /**
     * 当前登录用户的主键。
     *
     * <p>解析不到（未登录 / 标识非数字）时返回 {@code 0}：{@code 0} 会让可见性解析
     * 走「拿不到用户 → 不可见」的失败方向，而不是拿一个假标识去查。
     *
     * @return 用户主键；不可用时返回 {@code 0}
     */
    public long currentUserId() {
        String operator = operator();
        if (operator == null || CurrentOperatorResolver.ANONYMOUS.equals(operator)) {
            return 0L;
        }
        try {
            return Long.parseLong(operator.trim());
        } catch (NumberFormatException ex) {
            return 0L;
        }
    }

    /**
     * 当前用户对应的员工标识。
     *
     * <p>解析不到时为空（例如平台管理员没有员工档案）。
     * <strong>它只用于项目角色判定与姓名显示</strong>——
     * M09 的用例没有负责人字段，因此不存在「指派」这条路径。
     *
     * @return 员工标识；组织模块不可用或无员工档案时为空
     */
    public Optional<Long> currentEmployeeId() {
        long userId = currentUserId();
        if (userId <= 0) {
            return Optional.empty();
        }
        return organizationAdapter.findEmployeeByUserIdQuietly(tenantId(), String.valueOf(userId))
                .map(EmployeeSnapshot::id);
    }

    /**
     * 当前用户的可见项目集合（M06 的原始形态）。
     *
     * @return 可见项目集合；用户标识不可用或 M06 不可用时为 {@code none()}
     */
    public VisibleProjects visibleProjects() {
        long tenantId = tenantId();
        long userId = currentUserId();
        if (userId <= 0) {
            log.warn("无法解析当前用户标识，用例可见范围按「无」处理（租户 {}）", tenantId);
            return VisibleProjects.none();
        }
        return projectAdapter.visibleProjects(
                tenantId, userId, settings.visibleProjectLimit(tenantId));
    }

    /**
     * 当前用户的数据范围是否不受限（治理者）。
     *
     * @return 不受限返回 {@code true}
     */
    public boolean governor() {
        return visibleProjects().unrestricted();
    }

    /**
     * 本次读响应的降级记录（无降级时为空列表）。
     *
     * <p>只汇总四个依赖的「模块不可用」记录；「可见项目被截断」是
     * <strong>条件性</strong>降级，由读用例在解析出 {@code truncated} 之后追加。
     *
     * <p>⚠️ 追加点是 {@link #listVisibleProjects()}（跨项目池视图）。
     * 2026-10-31 之前这里只有这句注释、没有任何调用方 —— 见该方法的说明。
     *
     * @return 降级记录
     */
    public List<Degradation> degradations() {
        List<Degradation> all = new ArrayList<>();
        all.addAll(projectAdapter.degradations());
        all.addAll(organizationAdapter.degradations());
        all.addAll(requirementAdapter.degradations());
        all.addAll(taskAdapter.degradations());
        return all;
    }

    /**
     * 按可见性加载用例；不可见或不存在时抛 404。
     *
     * <p><strong>过滤在 SQL 里完成</strong>（本类的
     * {@link #visibleProjectIds()} 直接进 {@code TestCaseQuery}），
     * <strong>不</strong>「先查全量再在 Java 里判断」——后者在两次调用之间会产生
     * 「项目被转走」的窗口，且极易漏写。
     *
     * <p><strong>M06 不可用时抛 503 而不是降级</strong>：单条读取无法「降级为空」——
     * 那会把「依赖挂了」伪装成「这条用例不存在」。而放行（返回数据）更糟：
     * 拿不到可见性就没有任何东西能证明调用方该看见它。
     * <strong>失败方向必须指向更严。</strong>
     *
     * @param testCaseId 用例标识
     * @return 用例
     * @throws NexoraException 项目模块不可用（503）／用例不存在或不可见（404）
     */
    public TestCase requireVisibleTestCase(long testCaseId) {
        projectAdapter.requireAvailable();
        TestCase testCase = testCaseRepository.findById(tenantId(), testCaseId)
                .orElseThrow(() -> new NexoraException(
                        TestCaseErrorCode.TEST_CASE_NOT_FOUND,
                        "用例不存在或无权访问：" + testCaseId));
        // 可见性判定：治理者直接放行；受限时要求用例的项目在可见集合内。
        // ⚠️ 这里用 isProjectVisible 而不是「查集合再 contains」：
        //    前者是 M06 的一次点查，后者在可见项目很多时会拉回一个大集合
        if (!governor()) {
            long userId = currentUserId();
            if (userId <= 0
                    || !projectAdapter.isProjectVisible(tenantId(), userId, testCase.projectId())) {
                throw new NexoraException(
                        TestCaseErrorCode.TEST_CASE_NOT_FOUND,
                        "用例不存在或无权访问：" + testCaseId);
            }
        }
        return testCase;
    }

    /**
     * 列表分页的每页条数上限。
     *
     * <p>供读用例统一取用，避免每个查询服务各读一次配置——
     * 那会让「某个入口的上限与别处不同」成为一个可能的状态。
     *
     * @return 上限值
     */
    public int pageSizeMax() {
        return settings.listPageSizeMax(tenantId());
    }

    /**
     * 读路径：按可见性加载测试项目（不可见或不存在时 404）。
     *
     * <p>⚠️ <strong>它<u>不</u>校验可写性</strong>——读路径不需要，
     * 且「测试项目已归档」在读取时是<strong>合法状态</strong>
     * （用户仍然应该能看到归档测试项目里的用例）。
     *
     * @param testProjectId 测试项目标识
     * @return 测试项目
     * @throws NexoraException 不存在或不可见（404）
     */
    public TestProject requireVisibleTestProjectForRead(long testProjectId) {
        TestProject testProject = testProjectRepository.findById(tenantId(), testProjectId)
                .orElseThrow(() -> new NexoraException(
                        TestCaseErrorCode.TEST_PROJECT_NOT_FOUND,
                        "测试项目不存在或无权访问：" + testProjectId));
        // 可见性：测试项目本身没有独立的可见性，它继承所属 M06 项目
        if (!governor()) {
            long userId = currentUserId();
            if (userId <= 0
                    || !projectAdapter.isProjectVisible(
                            tenantId(), userId, testProject.projectId())) {
                throw new NexoraException(
                        TestCaseErrorCode.TEST_PROJECT_NOT_FOUND,
                        "测试项目不存在或无权访问：" + testProjectId);
            }
        }
        return testProject;
    }

    /**
     * 静默判定「这条用例当前可写」（<strong>不抛异常</strong>）。
     *
     * <p>供 {@code allowedActions} 的计算使用：详情页要回答「<strong>能做才显示</strong>」，
     * 因此需要一个布尔答案而不是一个异常。
     *
     * <p>⚠️ <strong>它与 {@link #requireWritableTestCase} 必须给出同一个答案</strong>——
     * 若两者分叉，会出现「界面显示了按钮、点下去 403」
     * （{@code 00-scope.md} §5 坑 #9 的形态）。
     * 因此本方法<strong>复用</strong> {@link #requireWritableTestCase} 并捕获异常，
     * 而不是重写一遍判定逻辑（重写必然分叉）。
     *
     * <p><strong>三个条件</strong>：① 用例自身未归档 ② 两层容器都可写 ③ 角色 ≥ MEMBER 或治理者。
     * 任一依赖不可用时返回 {@code false}（fail-closed：按钮不显示，而不是点了报错）。
     *
     * @param testCase 用例
     * @return 可写返回 {@code true}
     */
    public boolean isWritableQuietly(TestCase testCase) {
        if (testCase.id() == null) {
            return false;
        }
        try {
            requireWritableTestCase(testCase.id());
            return true;
        } catch (NexoraException ex) {
            // ⚠️ **只捕 {@code NexoraException}**（项目规则集禁止捕 {@code RuntimeException}）：
            //    守卫的全部失败路径都抛它——依赖不可用（503）、容器已归档（403）、
            //    角色不足（403）。**不捕更宽的类型**是刻意的：
            //    若出现 {@code NullPointerException} 这类编程错误，
            //    它应当<strong>照常抛出</strong>（让 500 暴露问题），
            //    而不是被静默吞成「按钮不显示」——那会把一个缺陷
            //    伪装成一个正常的界面状态。
            log.debug("用例 {} 当前不可写，allowedActions 将不含写操作：{}",
                    testCase.id(), ex.getMessage());
            return false;
        }
    }

    /**
     * 写路径：按 ② → ③ → ④ → ⑤ 的顺序加载用例并校验。
     *
     * @param testCaseId 用例标识
     * @return 用例 + 访问上下文
     * @throws NexoraException 项目模块不可用（503）／不可见（404）／
     *                         容器已归档或角色不足（403）
     */
    public TestCaseAccess requireWritableTestCase(long testCaseId) {
        TestCase testCase = requireVisibleTestCase(testCaseId);
        requireWritableContainer(testCase);
        ProjectRole role = roleOf(testCase.projectId());
        boolean governor = governor();
        if (!governor && !role.atLeast(ProjectRole.MEMBER)) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_NOT_WRITABLE,
                    "你在该项目中的角色不足（需要 MEMBER 及以上）：" + role);
        }
        if (governor) {
            // 治理者绕过项目角色是一处权力集中点：频繁出现说明「项目角色配置不合理」
            // 或「有人在越权巡视」，两者都值得被看见
            log.warn("治理者以隐式 OWNER 身份执行用例写操作：tenantId={} testCaseId={} "
                            + "operator={}",
                    testCase.tenantId(), testCase.id(), operator());
        }
        return new TestCaseAccess(testCase, role, governor);
    }

    /**
     * 第 ③④ 步：两层容器都可写。
     *
     * @param testCase 用例
     * @throws NexoraException 项目模块不可用（503）／容器已归档（403）
     */
    public void requireWritableContainer(TestCase testCase) {
        long tenantId = tenantId();
        // ④a M06 项目
        projectAdapter.requireWritableProject(tenantId, testCase.projectId());
        // ④b M09 测试项目（本地判定，一次查询）
        TestProject testProject = testProjectRepository
                .findById(tenantId, testCase.testProjectId())
                .orElseThrow(() -> new NexoraException(
                        TestCaseErrorCode.TEST_PROJECT_NOT_FOUND,
                        "测试项目不存在或无权访问：" + testCase.testProjectId()));
        if (!testProject.isWritable()) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_NOT_WRITABLE,
                    "该用例所属的测试项目已归档（" + testProject.status()
                            + "），归档后其下内容不可修改");
        }
    }

    /**
     * 创建用例时的项目前置校验。
     *
     * <p>用例的 {@code projectId} <strong>必填</strong>（{@code 02-domain-model.md} §2），
     * 因此这里没有「无项目草稿」的分支。
     *
     * @param projectId 项目标识
     * @throws NexoraException 项目模块不可用（503）／项目不可见（404）／
     *                         已归档（403）／角色不足（403）
     */
    public void requireProjectCreatable(long projectId) {
        projectAdapter.requireAvailable();
        long tenantId = tenantId();
        projectAdapter.requireVisibleProject(tenantId, projectId);
        projectAdapter.requireWritableProject(tenantId, projectId);
        ProjectRole role = roleOf(projectId);
        if (!governor() && !role.atLeast(ProjectRole.MEMBER)) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_NOT_WRITABLE,
                    "你在该项目中的角色不足（需要 MEMBER 及以上）：" + role);
        }
    }

    /**
     * 项目内用例列表的可见性前置（一次判定，永不降级）。
     *
     * <p>与跨项目列表的差别（契约 §4.2 / §4.3）：项目已由 URL 指定，
     * 可见性判定只需要一次；不可见一律 404 {@code TEST_PROJECT_NOT_FOUND}，
     * <strong>不</strong>返回空列表——空列表会让前端把「这个项目不归你」
     * 读成「这个项目还没有用例」。
     *
     * @param projectId 项目标识
     * @throws NexoraException 项目模块不可用（503）／项目不存在或不可见（404）
     */
    public void requireProjectReadable(long projectId) {
        projectAdapter.requireAvailable();
        long userId = currentUserId();
        if (userId <= 0
                || !projectAdapter.isProjectVisible(tenantId(), userId, projectId)) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_PROJECT_NOT_FOUND,
                    "项目不存在或无权访问：" + projectId);
        }
    }

    /**
     * 测试项目是否可写（不含用例自身的状态判定）。
     *
     * <p>供「只改了字段、不涉及状态流转」的写路径使用；调用方必须<strong>先</strong>
     * 完成可见性与角色判定，否则会退回「按身份给出不同错误语义」的老问题。
     *
     * @param testProjectId 测试项目标识
     * @return 可写返回 {@code true}
     * @throws NexoraException 测试项目不存在（404）
     */
    public TestProject requireWritableTestProject(long testProjectId) {
        TestProject testProject = testProjectRepository.findById(tenantId(), testProjectId)
                .orElseThrow(() -> new NexoraException(
                        TestCaseErrorCode.TEST_PROJECT_NOT_FOUND,
                        "测试项目不存在或无权访问：" + testProjectId));
        if (!testProject.isWritable()) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_PROJECT_NOT_WRITABLE,
                    "该测试项目已归档（" + testProject.status() + "），归档后不可修改");
        }
        return testProject;
    }

    /**
     * 查某员工在项目内的角色。
     *
     * <p>M06 返回的是<strong>字符串</strong>，由
     * {@link ProjectRole#fromContractValue} 做 fail-closed 转换——
     * 「未知角色值怎么办」这个问题只有那一处答案。
     *
     * @param projectId 项目标识
     * @return 角色；不是成员或 M06 不可用时为 {@link ProjectRole#NONE}
     */
    public ProjectRole roleOf(long projectId) {
        return currentEmployeeId()
                .flatMap(employeeId ->
                        projectAdapter.projectRoleOf(tenantId(), projectId, employeeId))
                .map(ProjectRole::fromContractValue)
                .orElse(ProjectRole.NONE);
    }

    /**
     * 当前用户可见的项目标识集合（供 {@code TestCaseQuery} 的池视图使用）。
     *
     * <p><strong>不受限时返回空集合</strong>，由调用方把
     * {@code unrestricted = true} 一并传给查询对象——两者必须同时传，
     * 只传其一会让「不受限」被误读成「可见项目为空」。
     *
     * @return 可见项目标识；不受限时为空集合
     */
    public List<Long> visibleProjectIds() {
        return projectIdsOf(visibleProjects());
    }

    /**
     * <strong>跨项目池视图</strong>用的可见项目集合：与 {@link #visibleProjectIds()} 相同，
     * 额外在「可见项目被截断」时记一条降级。
     *
     * <h2>⚠️ 为什么单独开一个入口</h2>
     *
     * <p>「可见项目被截断」只改变<strong>跨项目列表</strong>的语义：列表只覆盖
     * M06 给出的<strong>那一部分</strong>项目。项目内列表（{@code listByProject}）由 URL
     * 指定项目、已经过 {@code requireProjectReadable}，不存在「被收窄」这回事 ——
     * 在那里挂这条降级就是一句假话。
     *
     * <h2>⚠️ 2026-10-31 之前这里是断的</h2>
     *
     * <p>{@code ProjectFacadeAdapter#truncatedDegradation()} 早已存在但<strong>零调用方</strong>；
     * 本类 {@link #degradations()} 的注释写着「由读用例在解析出 {@code truncated} 之后追加」，
     * 而没有任何读用例追加。后果：用户可见项目超过上限时，池视图<strong>静默</strong>只返回
     * 其中一部分项目的用例 —— 与「系统里只有这些用例」不可区分。
     *
     * <p>⚠️ 与 M08 的差别：M08 在截断时把可见性收窄成「与我相关的任务」
     * （{@code TaskVisibility.truncatedToSelf}），而<strong>本模块没有这个动作</strong>
     * （用例没有「分配给我」的概念）。因此本模块的 {@code hint} 也不该说
     * 「已按「与我相关」过滤」—— 那句话是照 M08 抄的，已一并改正。
     *
     * @return 可见项目集合（{@code truncated = true} 时已记录降级）
     */
    public VisibleProjects listVisibleProjects() {
        VisibleProjects visible = visibleProjects();
        if (visible.truncated()) {
            DegradationCollector.record(projectAdapter.truncatedDegradation());
        }
        return visible;
    }

    /**
     * 把可见项目集合翻译成查询用的项目标识集合。
     *
     * <p><strong>不受限时返回空集合</strong>，由调用方把 {@code unrestricted = true}
     * 一并传给查询对象。
     *
     * @param visible 可见项目集合
     * @return 可见项目标识；不受限时为空集合
     */
    public List<Long> projectIdsOf(VisibleProjects visible) {
        return visible.unrestricted() ? List.of() : visible.projectIds();
    }

    /**
     * 用例 + 访问上下文的组合。
     *
     * @param testCase 用例
     * @param role     调用方在该用例所属项目内的角色
     * @param governor 调用方是否治理者（数据范围不受限）
     */
    public record TestCaseAccess(TestCase testCase, ProjectRole role, boolean governor) {

        /**
         * 审计与变更记录用的身份名。
         *
         * @return 身份名（{@code GOVERNOR} / {@code OWNER} / {@code MEMBER} / …）
         */
        public String auditRole() {
            return governor ? "GOVERNOR" : role.name();
        }
    }
}

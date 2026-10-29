package com.nexora.testcase.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.common.response.Degradation;
import com.nexora.testcase.application.query.TestProjectView;
import com.nexora.testcase.domain.model.TestProject;
import com.nexora.testcase.domain.model.TestProjectStatus;
import com.nexora.testcase.domain.repository.TestCaseRepository;
import com.nexora.testcase.domain.repository.TestProjectRepository;
import com.nexora.testcase.infrastructure.OrganizationFacadeAdapter;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 测试项目查询（{@code GET /api/v1/projects/{id}/test-projects} 与
 * {@code GET /api/v1/test-projects/{id}}）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.2 / §3.3。
 *
 * <p><strong>{@code version} 进响应</strong>：客户端下一次 {@code PATCH} 必须带上它——
 * 不返回会让「改一次之后必须刷新页面」成为唯一路径。
 *
 * <p><strong>{@code caseCount} / {@code suiteCount} 进列表项</strong>：
 * 前者让用户知道「这个测试项目有多大」，后者是<strong>删除前的提示</strong>
 * （删除有前置条件：不能还有套件）。
 * 这两个是<strong>派生值</strong>，不落列（{@code 02-domain-model.md} §6.3 的同源判断）——
 * 一次 {@code COUNT} 走索引，代价可接受。
 */
@Service("testProjectQueryService")
public class TestProjectQueryService {

    private final TestCaseAccessGuard guard;
    private final TestProjectRepository testProjectRepository;
    private final TestCaseRepository testCaseRepository;
    private final OrganizationFacadeAdapter organizationAdapter;

    /**
     * 构造服务。
     *
     * @param guard                访问守卫
     * @param testProjectRepository 测试项目仓储
     * @param testCaseRepository   用例仓储（统计用例数）
     * @param organizationAdapter  M02 适配器（创建人姓名）
     */
    public TestProjectQueryService(
            TestCaseAccessGuard guard,
            TestProjectRepository testProjectRepository,
            TestCaseRepository testCaseRepository,
            OrganizationFacadeAdapter organizationAdapter) {
        this.guard = guard;
        this.testProjectRepository = testProjectRepository;
        this.testCaseRepository = testCaseRepository;
        this.organizationAdapter = organizationAdapter;
    }

    /**
     * 本次读响应的降级记录（无降级时为空列表）。
     *
     * <p>测试项目视图里的 {@code createdByName} 来自 M02。组织模块不可用时该列为
     * {@code null}——不把降级带出去，前端会把「组织模块挂了」显示成
     * 「这个人没有名字」（契约 §1.7 第 1 行）。
     *
     * @return 降级记录
     */
    public List<Degradation> degradations() {
        return guard.degradations();
    }

    /**
     * 某项目下的测试项目列表。
     *
     * @param projectId 项目标识
     * @param status    状态筛选，可空（不筛）
     * @param page      页码，从 1 开始
     * @param pageSize  每页条数
     * @return 测试项目分页
     * @throws NexoraException 项目不存在或不可见（404）
     */
    @Transactional(readOnly = true)
    public PageSlice<TestProjectView> list(
            long projectId, TestProjectStatus status, int page, int pageSize) {
        long tenantId = guard.tenantId();
        guard.requireProjectReadable(projectId);
        TestCasePaging.requirePage(page, pageSize, guard.pageSizeMax());

        PageSlice<TestProject> slice = testProjectRepository.listByProject(
                tenantId, projectId, status, page, pageSize);
        var items = slice.items().stream().map(this::toView).toList();
        return new PageSlice<>(items, slice.total(), slice.pageNumber(), slice.pageSize());
    }

    /**
     * 测试项目详情。
     *
     * @param testProjectId 测试项目标识
     * @return 详情
     * @throws NexoraException 不存在或不可见（404）
     */
    @Transactional(readOnly = true)
    public TestProjectView detail(long testProjectId) {
        TestProject testProject = guard.requireVisibleTestProjectForRead(testProjectId);
        return toView(testProject);
    }

    /**
     * 领域对象 → 读模型（含两个派生计数）。
     *
     * @param testProject 测试项目
     * @return 读模型
     */
    private TestProjectView toView(TestProject testProject) {
        long tenantId = guard.tenantId();
        return new TestProjectView(
                testProject.id(),
                testProject.projectId(),
                testProject.name(),
                testProject.description(),
                testProject.status().name(),
                testProject.version(),
                testCaseRepository.countByTestProject(tenantId, testProject.id()),
                testProjectRepository.countSuites(tenantId, testProject.id()),
                testProject.createdAt(),
                organizationAdapter.employeeNameOfOperator(tenantId, testProject.createdBy()),
                testProject.updatedAt());
    }

    /**
     * 按标识加载（供其它服务复用，不存在时 404）。
     *
     * @param testProjectId 测试项目标识
     * @return 测试项目
     * @throws NexoraException 不存在或不可见（404）
     */
    public TestProject requireVisible(long testProjectId) {
        return guard.requireVisibleTestProjectForRead(testProjectId);
    }
}

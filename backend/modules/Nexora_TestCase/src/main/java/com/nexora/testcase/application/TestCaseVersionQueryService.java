package com.nexora.testcase.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.common.response.Degradation;
import com.nexora.testcase.application.query.TestCaseVersionDetailView;
import com.nexora.testcase.application.query.TestCaseVersionView;
import com.nexora.testcase.domain.TestCaseErrorCode;
import com.nexora.testcase.domain.model.TestCase;
import com.nexora.testcase.domain.model.TestCaseVersion;
import com.nexora.testcase.domain.model.VersionNo;
import com.nexora.testcase.domain.repository.TestCaseVersionRepository;
import com.nexora.testcase.infrastructure.OrganizationFacadeAdapter;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用例版本历史查询（{@code GET /api/v1/test-cases/{id}/versions}）。
 *
 * <p>对应 {@code 04-api-contract.md} §9.2 / §9.3。
 *
 * <p>⚠️ <strong>列表不含 {@code snapshot}、单个版本才含</strong>：
 * 快照是历史内容的完整副本（可能含测试账号密码，且体积可能很大），
 * 把它放进列表会让一次「看看改过几次」的请求<strong>拉回几十 MB</strong>。
 *
 * <p>⚠️ <strong>两个接口都先走可见性校验</strong>：版本历史是「历史」，
 * 但它包含<strong>与当前内容同等敏感</strong>的正文——
 * 若只校验「用例存在」而不校验可见性，它会成为一条<strong>绕过可见性的正文读取路径</strong>。
 * 这正是「删除用例时版本历史仍可查看」（契约 §9.1）与
 * 「版本历史要校验可见性」两条并存的理由：前者说的是<strong>数据保留</strong>，
 * 后者说的是<strong>访问控制</strong>。
 */
@Service("testCaseVersionQueryService")
public class TestCaseVersionQueryService {

    private final TestCaseAccessGuard guard;
    private final TestCaseVersionRepository versionRepository;
    private final OrganizationFacadeAdapter organizationAdapter;

    /**
     * 构造服务。
     *
     * @param guard               访问守卫
     * @param versionRepository   版本仓储
     * @param organizationAdapter M02 适配器（创建人姓名）
     */
    public TestCaseVersionQueryService(
            TestCaseAccessGuard guard,
            TestCaseVersionRepository versionRepository,
            OrganizationFacadeAdapter organizationAdapter) {
        this.guard = guard;
        this.versionRepository = versionRepository;
        this.organizationAdapter = organizationAdapter;
    }

    /**
     * 本次读响应的降级记录（无降级时为空列表）。
     *
     * <p>版本视图里的 {@code createdByName} 来自 M02。组织模块不可用时该列为
     * {@code null}——不把降级带出去，前端就会把「组织模块挂了」显示成
     * 「这个人没有名字」（契约 §1.7 第 1 行）。
     *
     * <p>判定与文案的定义在适配器里（「同一规则只能有一个可信实现」），本方法只做转发。
     *
     * @return 降级记录
     */
    public List<Degradation> degradations() {
        return guard.degradations();
    }

    /**
     * 版本列表（{@code version_no DESC}，最新的在前）。
     *
     * @param testCaseId 用例标识
     * @param page       页码，从 1 开始
     * @param pageSize   每页条数
     * @return 版本分页（**不含 snapshot**）
     * @throws NexoraException 不可见（404）
     */
    @Transactional(readOnly = true)
    public PageSlice<TestCaseVersionView> list(long testCaseId, int page, int pageSize) {
        long tenantId = guard.tenantId();
        TestCase testCase = guard.requireVisibleTestCase(testCaseId);
        TestCasePaging.requirePage(page, pageSize, guard.pageSizeMax());

        PageSlice<TestCaseVersion> slice =
                versionRepository.listByTestCase(tenantId, testCase.id(), page, pageSize);
        var items = slice.items().stream()
                .map(version -> new TestCaseVersionView(
                        version.versionNo().value(),
                        version.changeSummary(),
                        version.createdAt(),
                        organizationAdapter.employeeNameOfOperator(
                                tenantId, version.createdBy())))
                .toList();
        return new PageSlice<>(items, slice.total(), slice.pageNumber(), slice.pageSize());
    }

    /**
     * 单个版本（<strong>含快照</strong>）。
     *
     * @param testCaseId 用例标识
     * @param versionNo  业务版本号
     * @return 版本详情
     * @throws NexoraException 不可见（404）／版本不存在（404）
     */
    @Transactional(readOnly = true)
    public TestCaseVersionDetailView detail(long testCaseId, int versionNo) {
        long tenantId = guard.tenantId();
        TestCase testCase = guard.requireVisibleTestCase(testCaseId);
        TestCaseVersion version = versionRepository
                .findByVersionNo(tenantId, testCase.id(), VersionNo.of(versionNo))
                .orElseThrow(() -> new NexoraException(
                        TestCaseErrorCode.TEST_CASE_VERSION_NOT_FOUND,
                        "版本不存在：" + versionNo));
        return new TestCaseVersionDetailView(
                version.versionNo().value(),
                version.changeSummary(),
                version.snapshot(),
                version.createdAt(),
                organizationAdapter.employeeNameOfOperator(tenantId, version.createdBy()));
    }
}

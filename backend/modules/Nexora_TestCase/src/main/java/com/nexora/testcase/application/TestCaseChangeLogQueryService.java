package com.nexora.testcase.application;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.common.response.Degradation;
import com.nexora.testcase.application.query.TestCaseChangeLogView;
import com.nexora.testcase.domain.model.TestCase;
import com.nexora.testcase.domain.model.TestCaseChangeLog;
import com.nexora.testcase.domain.repository.TestCaseChangeLogRepository;
import com.nexora.testcase.infrastructure.OrganizationFacadeAdapter;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用例变更记录查询（{@code GET /api/v1/test-cases/{id}/change-logs}）。
 *
 * <p>对应 {@code 04-api-contract.md} §9.4。
 *
 * <p>⚠️ <strong>不提供 {@code changeType} 筛选</strong>（O-41 的教训）：
 * 第一版就不提供该参数，从而<strong>不可能出现「契约说可选、实现拒绝」的错位</strong>。
 * 列表只按时间倒序。
 *
 * <p>⚠️ <strong>{@code oldValue} / {@code newValue} 是已脱敏的可读摘要</strong>：
 * 正文、步骤内容、附件 {@code storageKey}、版本 {@code snapshot}
 * <strong>一律不进这里</strong>（{@code 02-domain-model.md} §7.3 的脱敏纪律）。
 * 因此本接口<strong>不需要</strong>额外的可见性加固——它本来就不含正文。
 * （但它仍然要走可见性校验：变更记录能揭示「这条用例存在且被改过」。）
 */
@Service("testCaseChangeLogQueryService")
public class TestCaseChangeLogQueryService {

    private final TestCaseAccessGuard guard;
    private final TestCaseChangeLogRepository changeLogRepository;
    private final OrganizationFacadeAdapter organizationAdapter;

    /**
     * 构造服务。
     *
     * @param guard               访问守卫
     * @param changeLogRepository 变更记录仓储
     * @param organizationAdapter M02 适配器（操作人姓名）
     */
    public TestCaseChangeLogQueryService(
            TestCaseAccessGuard guard,
            TestCaseChangeLogRepository changeLogRepository,
            OrganizationFacadeAdapter organizationAdapter) {
        this.guard = guard;
        this.changeLogRepository = changeLogRepository;
        this.organizationAdapter = organizationAdapter;
    }

    /**
     * 本次读响应的降级记录（无降级时为空列表）。
     *
     * <p>变更记录的 {@code operatorName} 来自 M02。组织模块不可用时该列为
     * {@code null}——不把降级带出去，前端会把「组织模块挂了」显示成
     * 「这个人没有名字」（契约 §1.7 第 1 行）。
     *
     * @return 降级记录
     */
    public List<Degradation> degradations() {
        return guard.degradations();
    }

    /**
     * 变更记录列表（{@code created_at DESC}）。
     *
     * @param testCaseId 用例标识
     * @param page       页码，从 1 开始
     * @param pageSize   每页条数
     * @return 变更记录分页
     * @throws com.nexora.core.common.exception.NexoraException 不可见（404）
     */
    @Transactional(readOnly = true)
    public PageSlice<TestCaseChangeLogView> list(long testCaseId, int page, int pageSize) {
        long tenantId = guard.tenantId();
        TestCase testCase = guard.requireVisibleTestCase(testCaseId);
        TestCasePaging.requirePage(page, pageSize, guard.pageSizeMax());

        PageSlice<TestCaseChangeLog> slice =
                changeLogRepository.listByTestCase(tenantId, testCase.id(), page, pageSize);
        var items = slice.items().stream()
                .map(log -> new TestCaseChangeLogView(
                        log.changeType().name(),
                        log.fieldName(),
                        log.oldValue(),
                        log.newValue(),
                        log.createdAt(),
                        organizationAdapter.employeeNameOfOperator(tenantId, log.createdBy())))
                .toList();
        return new PageSlice<>(items, slice.total(), slice.pageNumber(), slice.pageSize());
    }
}

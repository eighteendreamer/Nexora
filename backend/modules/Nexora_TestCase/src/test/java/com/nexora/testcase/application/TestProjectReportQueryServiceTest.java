package com.nexora.testcase.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.nexora.testcase.domain.model.TestProject;
import com.nexora.testcase.domain.model.TestRun;
import com.nexora.testcase.domain.model.TestRunItem;
import com.nexora.testcase.domain.model.TestRunItemResult;
import com.nexora.testcase.domain.model.TestRunStatus;
import com.nexora.testcase.domain.repository.TestRunRepository;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
@DisplayName("测试项目执行报告查询")
class TestProjectReportQueryServiceTest {

    private static final long TENANT_ID = 1L;
    private static final long PROJECT_ID = 10L;
    private static final long TEST_PROJECT_ID = 20L;
    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");

    @Mock
    private TestCaseAccessGuard guard;

    @Mock
    private TestRunRepository runRepository;

    @Test
    @DisplayName("按全部轮次明细统计并返回最新轮次")
    void reportsAllRunItemsAndLatestRun() {
        TestRun latest = run(51L, "最新回归", NOW);
        TestRun previous = run(50L, "历史回归", NOW.minusSeconds(60));
        when(guard.tenantId()).thenReturn(TENANT_ID);
        when(guard.requireVisibleTestProjectForRead(TEST_PROJECT_ID)).thenReturn(mock(TestProject.class));
        when(runRepository.listByTestProject(TENANT_ID, TEST_PROJECT_ID)).thenReturn(List.of(latest, previous));
        when(runRepository.findItemsByRunIds(eq(TENANT_ID), anyCollection())).thenReturn(List.of(
                item(1L, 51L, TestRunItemResult.PASSED),
                item(2L, 51L, TestRunItemResult.FAILED),
                item(3L, 50L, TestRunItemResult.PASSED)));

        TestProjectReportQueryService.TestProjectReportView report = service().getReport(TEST_PROJECT_ID);

        assertThat(report.runCount()).isEqualTo(2);
        assertThat(report.totalCount()).isEqualTo(3);
        assertThat(report.passedCount()).isEqualTo(2);
        assertThat(report.failedCount()).isEqualTo(1);
        assertThat(report.passRate()).isEqualTo(2D / 3D);
        assertThat(report.latestRun().run().id()).isEqualTo(51L);
        assertThat(report.runs()).extracting(summary -> summary.run().id())
                .containsExactly(51L, 50L);
        assertThat(report.runs().get(0).passedCount()).isEqualTo(1);
        assertThat(report.runs().get(0).failedCount()).isEqualTo(1);
        assertThat(report.runs().get(1).passedCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("无执行轮次返回空最新轮次和零通过率")
    void reportsEmptyProject() {
        when(guard.tenantId()).thenReturn(TENANT_ID);
        when(guard.requireVisibleTestProjectForRead(TEST_PROJECT_ID)).thenReturn(mock(TestProject.class));
        when(runRepository.listByTestProject(TENANT_ID, TEST_PROJECT_ID)).thenReturn(List.of());
        when(runRepository.findItemsByRunIds(eq(TENANT_ID), anyCollection())).thenReturn(List.of());

        TestProjectReportQueryService.TestProjectReportView report = service().getReport(TEST_PROJECT_ID);

        assertThat(report.totalCount()).isZero();
        assertThat(report.passRate()).isZero();
        assertThat(report.latestRun()).isNull();
        assertThat(report.runs()).isEmpty();
    }

    private TestProjectReportQueryService service() {
        return new TestProjectReportQueryService(guard, runRepository);
    }

    private static TestRun run(long id, String name, Instant createdAt) {
        return TestRun.restore(id, TENANT_ID, PROJECT_ID, TEST_PROJECT_ID, name,
                TestRunStatus.COMPLETED, "QA", "1", createdAt, createdAt, createdAt, 1L);
    }

    private static TestRunItem item(long id, long runId, TestRunItemResult result) {
        return TestRunItem.restore(id, TENANT_ID, runId, id, "TC-" + id, "用例 " + id,
                result, null, null, null, null, NOW);
    }
}

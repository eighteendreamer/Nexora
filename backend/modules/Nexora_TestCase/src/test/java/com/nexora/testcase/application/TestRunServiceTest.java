package com.nexora.testcase.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.testcase.domain.TestCaseErrorCode;
import com.nexora.testcase.domain.model.TestCase;
import com.nexora.testcase.domain.model.TestCaseCode;
import com.nexora.testcase.domain.model.TestProject;
import com.nexora.testcase.domain.model.TestProjectStatus;
import com.nexora.testcase.domain.model.TestRun;
import com.nexora.testcase.domain.model.TestRunItem;
import com.nexora.testcase.domain.model.TestRunItemResult;
import com.nexora.testcase.domain.model.TestRunStatus;
import com.nexora.testcase.domain.repository.TestCaseRepository;
import com.nexora.testcase.domain.repository.TestRunRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * {@link TestRunService} 单元测试：创建执行轮次、记录执行结果与关联缺陷、完结轮次。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("M09 测试执行轮次（TestRunService）")
class TestRunServiceTest {

    private static final long TENANT_ID = 1L;
    private static final long PROJECT_ID = 10L;
    private static final long TEST_PROJECT_ID = 20L;
    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");

    @Mock
    private TestCaseAccessGuard guard;

    @Mock
    private TestRunRepository runRepository;

    @Mock
    private TestCaseRepository testCaseRepository;

    @Mock
    private TestCaseWriteSupport writeSupport;

    private TestRunService service;

    @BeforeEach
    void setUp() {
        service = new TestRunService(guard, runRepository, testCaseRepository, writeSupport);
    }

    @Test
    @DisplayName("创建执行轮次并初始化待执行明细")
    void createsRunWithSelectedCases() {
        TestProject tp = TestProject.restore(
                TEST_PROJECT_ID, TENANT_ID, PROJECT_ID, "回归测试", null,
                TestProjectStatus.ACTIVE, 0L, NOW, "1", NOW, "1");
        when(guard.tenantId()).thenReturn(TENANT_ID);
        when(guard.operator()).thenReturn("1");
        when(guard.requireVisibleTestProjectForRead(TEST_PROJECT_ID)).thenReturn(tp);
        when(guard.requireWritableTestProject(TEST_PROJECT_ID)).thenReturn(tp);

        TestCase tc = mock(TestCase.class);
        when(tc.id()).thenReturn(100L);
        when(tc.testProjectId()).thenReturn(TEST_PROJECT_ID);
        when(tc.code()).thenReturn(TestCaseCode.of(1L));
        when(tc.title()).thenReturn("登录校验");
        when(testCaseRepository.findAllByIds(eq(TENANT_ID), anyCollection())).thenReturn(List.of(tc));

        when(runRepository.insertRun(any())).thenAnswer(inv -> {
            TestRun r = inv.getArgument(0);
            return TestRun.restore(
                    50L, r.tenantId(), r.projectId(), r.testProjectId(),
                    r.name(), r.status(), r.environment(), r.createdBy(),
                    r.createdAt(), r.completedAt(), r.updatedAt(), 0L);
        });
        when(runRepository.insertItems(any())).thenAnswer(inv -> {
            List<TestRunItem> raw = inv.getArgument(0);
            return List.of(TestRunItem.restore(
                    501L, raw.get(0).tenantId(), raw.get(0).testRunId(),
                    raw.get(0).testCaseId(), raw.get(0).caseCode(), raw.get(0).caseTitle(),
                    raw.get(0).result(), null, null, null, null, raw.get(0).updatedAt()));
        });

        TestRunService.TestRunDetailView detail =
                service.createRun(TEST_PROJECT_ID, "v1.0 冒烟回归", "STAGING", List.of(100L));

        assertThat(detail.summary().run().id()).isEqualTo(50L);
        assertThat(detail.summary().totalCount()).isEqualTo(1);
        assertThat(detail.summary().pendingCount()).isEqualTo(1);
        assertThat(detail.items()).hasSize(1);
        assertThat(detail.items().get(0).caseCode()).isEqualTo("TC000001");
        verify(writeSupport).auditResource(eq(50L), eq("testcase.run.create"), eq(false), any());
    }

    @Test
    @DisplayName("记录失败结果并关联缺陷任务 ID")
    void recordsFailedItemAndLinksDefect() {
        TestRun run = TestRun.restore(
                50L, TENANT_ID, PROJECT_ID, TEST_PROJECT_ID, "回归",
                TestRunStatus.IN_PROGRESS, "QA", "1", NOW, null, NOW, 0L);
        TestRunItem item = TestRunItem.restore(
                501L, TENANT_ID, 50L, 100L, "TC-001", "登录校验",
                TestRunItemResult.PENDING, null, null, null, null, NOW);
        when(guard.tenantId()).thenReturn(TENANT_ID);
        when(guard.operator()).thenReturn("2");
        when(runRepository.findRunById(TENANT_ID, 50L)).thenReturn(Optional.of(run));
        when(runRepository.findItemById(TENANT_ID, 50L, 501L)).thenReturn(Optional.of(item));
        when(runRepository.updateItem(any())).thenAnswer(inv -> inv.getArgument(0));

        TestRunItem updated = service.recordItemResult(
                50L, 501L, TestRunItemResult.FAILED, "500 内部错误", false, 888L);

        assertThat(updated.result()).isEqualTo(TestRunItemResult.FAILED);
        assertThat(updated.actualResult()).isEqualTo("500 内部错误");
        assertThat(updated.defectTaskId()).isEqualTo(888L);
        assertThat(updated.executedBy()).isEqualTo("2");
    }

    @Test
    @DisplayName("已完结的执行轮次禁止再次修改执行结果，但允许补绑缺陷")
    void completedRunRejectsResultMutationButAllowsDefectLink() {
        TestRun completed = TestRun.restore(
                50L, TENANT_ID, PROJECT_ID, TEST_PROJECT_ID, "回归",
                TestRunStatus.COMPLETED, "QA", "1", NOW, NOW, NOW, 1L);
        TestRunItem item = TestRunItem.restore(
                501L, TENANT_ID, 50L, 100L, "TC-001", "登录校验",
                TestRunItemResult.FAILED, "超时", null, "1", NOW, NOW);
        when(guard.tenantId()).thenReturn(TENANT_ID);
        when(runRepository.findRunById(TENANT_ID, 50L)).thenReturn(Optional.of(completed));

        assertThatThrownBy(() -> service.recordItemResult(
                50L, 501L, TestRunItemResult.PASSED, null, false, null))
                .isInstanceOf(NexoraException.class)
                .extracting(ex -> ((NexoraException) ex).getErrorCode())
                .isEqualTo(TestCaseErrorCode.TEST_CASE_STATUS_TRANSITION_INVALID);

        when(guard.operator()).thenReturn("2");
        when(runRepository.findItemById(TENANT_ID, 50L, 501L)).thenReturn(Optional.of(item));
        when(runRepository.updateItem(any())).thenAnswer(inv -> inv.getArgument(0));
        TestRunItem linked = service.recordItemResult(50L, 501L, null, null, false, 999L);
        assertThat(linked.defectTaskId()).isEqualTo(999L);
    }

    @Test
    @DisplayName("完结执行轮次成功，重复完结被拒绝")
    void completesRunAndRejectsDuplicateComplete() {
        TestRun run = TestRun.restore(
                50L, TENANT_ID, PROJECT_ID, TEST_PROJECT_ID, "回归",
                TestRunStatus.IN_PROGRESS, "QA", "1", NOW, null, NOW, 0L);
        when(guard.tenantId()).thenReturn(TENANT_ID);
        when(runRepository.findRunById(TENANT_ID, 50L)).thenReturn(Optional.of(run));
        when(runRepository.updateRunWithVersion(any())).thenAnswer(inv -> Optional.of(inv.getArgument(0)));
        when(runRepository.findItemsByRunId(eq(TENANT_ID), anyLong())).thenReturn(List.of());

        TestRunService.TestRunDetailView detail = service.completeRun(50L);
        assertThat(detail.summary().run().status()).isEqualTo(TestRunStatus.COMPLETED);
        assertThat(detail.summary().run().completedAt()).isNotNull();

        assertThatThrownBy(() -> service.completeRun(50L))
                .isInstanceOf(NexoraException.class)
                .extracting(ex -> ((NexoraException) ex).getErrorCode())
                .isEqualTo(TestCaseErrorCode.TEST_CASE_STATUS_TRANSITION_INVALID);
    }
}

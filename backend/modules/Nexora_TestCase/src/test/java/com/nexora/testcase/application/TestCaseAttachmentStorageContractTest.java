package com.nexora.testcase.application;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.storage.api.StorageFacade;
import com.nexora.storage.api.StorageObjectSnapshot;
import com.nexora.testcase.application.command.ConfirmAttachmentCommand;
import com.nexora.project.api.ProjectRole;
import com.nexora.testcase.domain.model.TestCase;
import com.nexora.testcase.domain.model.TestCaseAttachment;
import com.nexora.testcase.domain.repository.TestCaseAttachmentRepository;
import com.nexora.testcase.infrastructure.TestCaseSettings;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * M09 与 M19 的对接契约（{@code OPEN-DECISIONS} O-45）。
 *
 * <h2>⚠️ 为什么这些断言值得写</h2>
 * <p>M09 的附件此前**永远停在 {@code PENDING}** —— 领域层有
 * {@code confirm(newStorageKey, ...)}、仓储注释也写着「确认上传」，
 * 但**没有服务方法与端点**。本测试守住补上的那条路径，尤其是两条安全规则：
 * <ul>
 *   <li><strong>键必须是 M19 为本租户签发的</strong>（否则可填别的租户的键）；</li>
 *   <li><strong>只有 M19 说「已核实」才置 READY</strong> ——
 *       「客户端说完成了」不是证据。</li>
 * </ul>
 */
@DisplayName("M09 与 M19 的对接契约（确认上传）")
class TestCaseAttachmentStorageContractTest {

    private static final long TENANT = 1L;
    private static final long CASE_ID = 42L;
    private static final long ATTACHMENT = 7L;
    private static final long PROJECT = 9L;
    private static final String KEY = "t1/2026/10/01J8Z9K2M4N6P8Q0R2S4T6V8W0";

    private TestCaseAttachmentRepository repository;
    private StorageFacade storageFacade;
    private TestCaseAttachmentCommandService service;

    @BeforeEach
    void 构造服务() {
        TestCaseAccessGuard guard = mock(TestCaseAccessGuard.class);
        when(guard.tenantId()).thenReturn(TENANT);
        when(guard.operator()).thenReturn("tester");
        when(guard.roleOf(PROJECT)).thenReturn(ProjectRole.MEMBER);

        TestCase testCase = mock(TestCase.class);
        when(testCase.id()).thenReturn(CASE_ID);
        when(testCase.projectId()).thenReturn(PROJECT);
        when(guard.requireWritableTestCase(CASE_ID))
                .thenReturn(
                        new TestCaseAccessGuard.TestCaseAccess(testCase, ProjectRole.MEMBER, false));

        repository = mock(TestCaseAttachmentRepository.class);
        when(repository.findById(TENANT, ATTACHMENT)).thenReturn(Optional.of(待确认的附件()));
        when(repository.updateWithVersion(any()))
                .thenAnswer(invocation -> Optional.of(invocation.getArgument(0)));

        storageFacade = mock(StorageFacade.class);

        service =
                new TestCaseAttachmentCommandService(
                        guard,
                        mock(TestCaseWriteSupport.class),
                        repository,
                        mock(TestCaseSettings.class),
                        storageFacade);
    }

    /** 一个 {@code PENDING}、{@code storageKey} 为空的附件（与登记后的真实状态一致）。 */
    private static TestCaseAttachment 待确认的附件() {
        TestCaseAttachment attachment =
                TestCaseAttachment.register(
                        TENANT, CASE_ID, "a.pdf", 1024L, "application/pdf", "tester", Instant.now());
        attachment.onPersisted(0L);
        return attachment;
    }

    private static StorageObjectSnapshot 快照(String status) {
        boolean ready = "READY".equals(status);
        return new StorageObjectSnapshot(
                KEY,
                status,
                ready ? 1024L : null,
                ready ? "\"etag\"" : null,
                ready ? "application/pdf" : null,
                ready ? Instant.now() : null,
                Instant.now().plusSeconds(900));
    }

    @Test
    @DisplayName("① 确认时**必须**校验「这个键是 M19 为本租户签发的」")
    void 确认时必须校验键已签发() {
        when(storageFacade.findSnapshot(TENANT, KEY)).thenReturn(Optional.of(快照("READY")));

        service.confirm(CASE_ID, ATTACHMENT, new ConfirmAttachmentCommand(KEY));

        verify(storageFacade).requireIssued(KEY, TENANT);
    }

    @Test
    @DisplayName("① 未签发的键：门面的异常**原样抛出**，且**不写库**")
    void 未签发的键被拒() {
        org.mockito.Mockito.doThrow(
                        new NexoraException(ErrorCode.BAD_REQUEST, "键不是本模块签发的"))
                .when(storageFacade)
                .requireIssued(any(), anyLong());

        assertThatThrownBy(
                        () -> service.confirm(CASE_ID, ATTACHMENT, new ConfirmAttachmentCommand(KEY)))
                .isInstanceOf(NexoraException.class);
        verify(repository, never()).updateWithVersion(any());
    }

    @Test
    @DisplayName("② ⚠️ 对象尚未核实 → 抛错且**不写库**（客户端说完成了不是证据）")
    void 未核实时不得置就绪() {
        when(storageFacade.findSnapshot(TENANT, KEY)).thenReturn(Optional.of(快照("PENDING")));

        assertThatThrownBy(
                        () -> service.confirm(CASE_ID, ATTACHMENT, new ConfirmAttachmentCommand(KEY)))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("尚未核实通过");
        verify(repository, never()).updateWithVersion(any());
    }

    @Test
    @DisplayName("③ 已核实 → 写入 storageKey 并置 READY（**走乐观锁**）")
    void 已核实时置就绪() {
        when(storageFacade.findSnapshot(TENANT, KEY)).thenReturn(Optional.of(快照("READY")));

        service.confirm(CASE_ID, ATTACHMENT, new ConfirmAttachmentCommand(KEY));

        verify(repository).updateWithVersion(any());
    }

    @Test
    @DisplayName("⚠️ 附件不属于该用例 → 404（否则可用 B 用例的 id 绕过 A 的可见性判定）")
    void 附件不属于该用例被拒() {
        TestCaseAccessGuard guard = mock(TestCaseAccessGuard.class);
        when(guard.tenantId()).thenReturn(TENANT);
        TestCase other = mock(TestCase.class);
        when(other.id()).thenReturn(999L);
        when(guard.requireWritableTestCase(CASE_ID))
                .thenReturn(
                        new TestCaseAccessGuard.TestCaseAccess(other, ProjectRole.MEMBER, false));

        TestCaseAttachmentCommandService otherService =
                new TestCaseAttachmentCommandService(
                        guard,
                        mock(TestCaseWriteSupport.class),
                        repository,
                        mock(TestCaseSettings.class),
                        storageFacade);

        assertThatThrownBy(
                        () ->
                                otherService.confirm(
                                        CASE_ID, ATTACHMENT, new ConfirmAttachmentCommand(KEY)))
                .isInstanceOf(NexoraException.class);
        verify(repository, never()).updateWithVersion(any());
    }
}

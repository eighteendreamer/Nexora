package com.nexora.task.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.storage.api.StorageFacade;
import com.nexora.storage.api.StorageObjectSnapshot;
import com.nexora.storage.domain.event.StorageObjectFailedEvent;
import com.nexora.storage.domain.event.StorageObjectVerifiedEvent;
import com.nexora.task.application.command.RegisterTaskAttachmentCommand;
import com.nexora.task.domain.model.ProjectRole;
import com.nexora.task.domain.model.TaskActor;
import com.nexora.task.domain.model.TaskAttachment;
import com.nexora.task.domain.model.UploadStatus;
import com.nexora.task.domain.repository.TaskAttachmentRepository;
import com.nexora.task.infrastructure.StorageObjectEventListener;
import com.nexora.task.infrastructure.TaskSettings;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * M08 与 M19 的对接契约（{@code Nexora_Storage/01-module-design} D2 / D3 / D4）。
 *
 * <p>与 M07 的 {@code RequirementAttachmentStorageContractTest} <strong>同形</strong> ——
 * 两个模块的失效模式完全一样，因此断言也应当一样。
 *
 * <h2>⚠️ 为什么这些断言值得写</h2>
 * <p>这几条行为<strong>每一条漏掉都是静默的</strong>：
 * <ul>
 *   <li>漏掉 {@code requireIssued} → 客户端可以填别的租户的 key 前缀，<strong>不报错</strong>；</li>
 *   <li>漏掉「登记时查快照」→ D10 的顺序（先核实后登记）下附件<strong>永远停在 PENDING</strong>；</li>
 *   <li>不拦客户端报 {@code READY} → 「自证清白」，列表显示可下载、点开 404。</li>
 * </ul>
 */
@DisplayName("M08 与 M19 的对接契约")
class TaskAttachmentStorageContractTest {

    private static final long TENANT = 1L;
    private static final long TASK = 42L;
    private static final long ATTACHMENT = 7L;
    private static final String KEY = "t1/2026/10/01ABCDEF";

    private TaskAttachmentRepository repository;
    private StorageFacade storageFacade;
    private TaskAttachmentCommandService service;

    @BeforeEach
    void 构造服务() {
        TaskAccessGuard guard = mock(TaskAccessGuard.class);
        when(guard.tenantId()).thenReturn(TENANT);
        when(guard.operator()).thenReturn("tester");
        when(guard.requireWritableTask(anyLong(), any()))
                .thenReturn(new TaskAccessGuard.TaskAccess(
                        null, new TaskActor("tester", null, ProjectRole.MEMBER, false)));

        TaskSettings settings = mock(TaskSettings.class);
        when(settings.attachmentMaxSizeBytes(TENANT)).thenReturn(20 * 1024 * 1024);

        repository = mock(TaskAttachmentRepository.class);
        // insert 必须返回**带数据库生成标识**的对象
        when(repository.insert(any()))
                .thenAnswer(
                        invocation -> {
                            TaskAttachment created = invocation.getArgument(0);
                            return new TaskAttachment(
                                    ATTACHMENT,
                                    created.tenantId(),
                                    created.taskId(),
                                    created.fileName(),
                                    created.fileSize(),
                                    created.contentType(),
                                    created.storageKey(),
                                    created.uploadStatus(),
                                    created.createdAt(),
                                    created.createdBy(),
                                    created.updatedAt(),
                                    created.updatedBy());
                        });

        storageFacade = mock(StorageFacade.class);

        service = new TaskAttachmentCommandService(
                guard, repository, mock(TaskWriteSupport.class), settings, storageFacade);
    }

    private RegisterTaskAttachmentCommand 登记命令(String uploadStatus) {
        return new RegisterTaskAttachmentCommand(
                "a.pdf", 1024L, "application/pdf", KEY, uploadStatus);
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

    private TaskAttachment 捕获落库的附件() {
        ArgumentCaptor<TaskAttachment> captor = ArgumentCaptor.forClass(TaskAttachment.class);
        verify(repository).insert(captor.capture());
        return captor.getValue();
    }

    @Test
    @DisplayName("① 登记时**必须**校验「这个键是 M19 为本租户签发的」")
    void 登记时必须校验键已签发() {
        service.register(TASK, 登记命令(null));

        verify(storageFacade).requireIssued(KEY, TENANT);
    }

    @Test
    @DisplayName("① 未签发的键：门面的异常**原样抛出**，且**一行都不落库**")
    void 未签发的键被拒() {
        doThrow(new NexoraException(ErrorCode.BAD_REQUEST, "键不是本模块签发的"))
                .when(storageFacade)
                .requireIssued(any(), anyLong());

        assertThatThrownBy(() -> service.register(TASK, 登记命令(null)))
                .isInstanceOf(NexoraException.class);
        verify(repository, never()).insert(any());
    }

    @Test
    @DisplayName("② 先核实后登记（D10 的顺序）：快照已 READY → 落库时就是 READY")
    void 快照已就绪时登记即为就绪() {
        when(storageFacade.findSnapshot(TENANT, KEY)).thenReturn(Optional.of(快照("READY")));

        service.register(TASK, 登记命令(null));

        assertThat(捕获落库的附件().uploadStatus()).isEqualTo(UploadStatus.READY);
    }

    @Test
    @DisplayName("② 快照仍是 PENDING → 落库时保持 PENDING")
    void 快照未就绪时保持待定() {
        when(storageFacade.findSnapshot(TENANT, KEY)).thenReturn(Optional.of(快照("PENDING")));

        service.register(TASK, 登记命令(null));

        assertThat(捕获落库的附件().uploadStatus()).isEqualTo(UploadStatus.PENDING);
    }

    @Test
    @DisplayName("③ 客户端**不得**报 READY（自证清白的口子）→ 400，且不落库")
    void 客户端不得报就绪() {
        when(storageFacade.findSnapshot(TENANT, KEY)).thenReturn(Optional.of(快照("PENDING")));

        assertThatThrownBy(() -> service.register(TASK, 登记命令("READY")))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("不能由客户端置 READY");
        verify(repository, never()).insert(any());
    }

    @Test
    @DisplayName("③ 客户端**可以**报 FAILED（它知道得比服务端多：网络断了）")
    void 客户端可以报失败() {
        when(storageFacade.findSnapshot(TENANT, KEY)).thenReturn(Optional.of(快照("PENDING")));

        service.register(TASK, 登记命令("FAILED"));

        assertThat(捕获落库的附件().uploadStatus()).isEqualTo(UploadStatus.FAILED);
    }

    @Test
    @DisplayName("③ ⚠️ 快照说已核实 → **覆盖**客户端的自述（事实优先）")
    void 快照优先于客户端自述() {
        when(storageFacade.findSnapshot(TENANT, KEY)).thenReturn(Optional.of(快照("READY")));

        service.register(TASK, 登记命令("FAILED"));

        assertThat(捕获落库的附件().uploadStatus()).isEqualTo(UploadStatus.READY);
    }

    @Test
    @DisplayName("④ 订阅者：核实通过 → 按 storage_key 幂等置 READY")
    void 订阅者按键置就绪() {
        StorageObjectEventListener listener = new StorageObjectEventListener(repository);

        listener.onVerified(new StorageObjectVerifiedEvent(
                TENANT, KEY, 1024L, "\"e\"", null, Instant.now()));

        verify(repository).updateStatusByStorageKey(TENANT, KEY, UploadStatus.READY);
    }

    @Test
    @DisplayName("④ 订阅者：核实失败 → 按 storage_key 置 FAILED")
    void 订阅者按键置失败() {
        StorageObjectEventListener listener = new StorageObjectEventListener(repository);

        listener.onFailed(new StorageObjectFailedEvent(TENANT, KEY, "ABSENT", Instant.now()));

        verify(repository).updateStatusByStorageKey(TENANT, KEY, UploadStatus.FAILED);
    }

    @Test
    @DisplayName("④ 订阅者：附件还没登记（影响 0 行）**不抛异常** —— D10 的顺序下这是常态")
    void 订阅者影响零行不抛异常() {
        when(repository.updateStatusByStorageKey(eq(TENANT), eq(KEY), any())).thenReturn(0);
        StorageObjectEventListener listener = new StorageObjectEventListener(repository);

        listener.onVerified(new StorageObjectVerifiedEvent(
                TENANT, KEY, 1L, "\"e\"", null, Instant.now()));
    }
}

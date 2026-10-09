package com.nexora.requirement.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.requirement.application.command.RegisterRequirementAttachmentCommand;
import com.nexora.requirement.application.command.UpdateRequirementAttachmentStatusCommand;
import com.nexora.requirement.domain.model.AttachmentStatus;
import com.nexora.requirement.domain.model.RequirementAttachment;
import com.nexora.requirement.domain.repository.RequirementAttachmentRepository;
import com.nexora.requirement.infrastructure.RequirementSettings;
import com.nexora.requirement.infrastructure.StorageObjectEventListener;
import com.nexora.storage.api.StorageFacade;
import com.nexora.storage.api.StorageObjectSnapshot;
import com.nexora.storage.domain.event.StorageObjectFailedEvent;
import com.nexora.storage.domain.event.StorageObjectVerifiedEvent;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

/**
 * M07 与 M19 的对接契约（{@code Nexora_Storage/01-module-design} D2 / D3 / D4）。
 *
 * <h2>⚠️ 为什么这些断言值得写</h2>
 * <p>这四条行为**每一条漏掉都是静默的**：
 * <ul>
 *   <li>漏掉 {@code requireIssued} → 客户端可以填别的租户的 key 前缀，**不报错**；</li>
 *   <li>漏掉「登记时查快照」→ D10 的顺序（先核实后登记）下附件**永远停在 PENDING**；</li>
 *   <li>不拦客户端置 {@code READY} → 「自证清白」，列表显示可下载、点开 404；</li>
 *   <li>订阅者按错键置位 → 状态改了但改的是别人的行（或 0 行）。</li>
 * </ul>
 */
@DisplayName("M07 与 M19 的对接契约")
class RequirementAttachmentStorageContractTest {

    private static final long TENANT = 1L;
    private static final long REQUIREMENT = 42L;
    private static final long ATTACHMENT = 7L;
    private static final String KEY = "t1/2026/10/01ABCDEF";

    private RequirementAttachmentRepository repository;
    private StorageFacade storageFacade;
    private RequirementAttachmentCommandService service;

    @BeforeEach
    void 构造服务() {
        RequirementAccessGuard guard = mock(RequirementAccessGuard.class);
        when(guard.tenantId()).thenReturn(TENANT);
        when(guard.operator()).thenReturn("tester");
        RequirementAccessGuard.RequirementAccess access =
                mock(RequirementAccessGuard.RequirementAccess.class);
        when(access.auditRole()).thenReturn("MEMBER");
        when(guard.requireWritableRequirement(anyLong(), any())).thenReturn(access);

        RequirementSettings settings = mock(RequirementSettings.class);
        when(settings.attachmentMaxSizeBytes(TENANT)).thenReturn(20 * 1024 * 1024);
        when(settings.attachmentMaxCount(TENANT)).thenReturn(50);

        repository = mock(RequirementAttachmentRepository.class);
        when(repository.countByRequirement(TENANT, REQUIREMENT)).thenReturn(0);
        // insert 必须返回**带数据库生成标识**的对象（否则 saved.id() 为 null）
        when(repository.insert(any()))
                .thenAnswer(
                        invocation -> {
                            RequirementAttachment created = invocation.getArgument(0);
                            return new RequirementAttachment(
                                    ATTACHMENT,
                                    created.tenantId(),
                                    created.requirementId(),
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

        service = new RequirementAttachmentCommandService(
                guard,
                repository,
                settings,
                mock(AuditEventPublisher.class),
                mock(ApplicationEventPublisher.class),
                storageFacade);
    }

    private RegisterRequirementAttachmentCommand 登记命令() {
        return new RegisterRequirementAttachmentCommand("a.pdf", 1024L, "application/pdf", KEY);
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
    @DisplayName("① 登记时**必须**校验「这个键是 M19 为本租户签发的」")
    void 登记时必须校验键已签发() {
        service.register(REQUIREMENT, 登记命令());

        verify(storageFacade).requireIssued(KEY, TENANT);
    }

    @Test
    @DisplayName("① 未签发的键：门面的异常**原样抛出**（不吞、不降级）")
    void 未签发的键被拒() {
        org.mockito.Mockito.doThrow(
                        new NexoraException(ErrorCode.BAD_REQUEST, "键不是本模块签发的"))
                .when(storageFacade)
                .requireIssued(any(), anyLong());

        assertThatThrownBy(() -> service.register(REQUIREMENT, 登记命令()))
                .isInstanceOf(NexoraException.class);
        // ⚠️ 校验没过就**不该落库** —— 否则会留下一行指向不存在对象的附件
        verify(repository, never()).insert(any());
    }

    @Test
    @DisplayName("② 先核实后登记（D10 的顺序）：快照已 READY → 附件直接是 READY")
    void 快照已就绪时登记即为就绪() {
        when(storageFacade.findSnapshot(TENANT, KEY)).thenReturn(Optional.of(快照("READY")));

        var result = service.register(REQUIREMENT, 登记命令());
        assertThat(result).isNotNull();
        // 落库后必须再补一次「置 READY」—— 因为事件在这个顺序下**早就发完了**
        verify(repository).updateStatus(TENANT, ATTACHMENT, AttachmentStatus.READY);
    }

    @Test
    @DisplayName("② 快照仍是 PENDING → 不补置位（等核实事件或客户端报 FAILED）")
    void 快照未就绪时保持待定() {
        when(storageFacade.findSnapshot(TENANT, KEY)).thenReturn(Optional.of(快照("PENDING")));

        service.register(REQUIREMENT, 登记命令());

        verify(repository, never()).updateStatus(anyLong(), anyLong(), any());
    }

    @Test
    @DisplayName("③ 客户端**不得**把附件置为 READY（自证清白的口子）")
    void 客户端不得置就绪() {
        assertThatThrownBy(() -> service.updateStatus(
                        REQUIREMENT, ATTACHMENT, new UpdateRequirementAttachmentStatusCommand("READY")))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("不能由客户端置 READY");
    }

    @Test
    @DisplayName("④ 订阅者：核实通过 → 按 storage_key 幂等置 READY")
    void 订阅者按键置就绪() {
        StorageObjectEventListener listener = new StorageObjectEventListener(repository);

        listener.onVerified(new StorageObjectVerifiedEvent(TENANT, KEY, 1024L, "\"e\"", null, Instant.now()));

        verify(repository).updateStatusByStorageKey(TENANT, KEY, AttachmentStatus.READY);
    }

    @Test
    @DisplayName("④ 订阅者：核实失败 → 按 storage_key 置 FAILED")
    void 订阅者按键置失败() {
        StorageObjectEventListener listener = new StorageObjectEventListener(repository);

        listener.onFailed(new StorageObjectFailedEvent(TENANT, KEY, "ABSENT", Instant.now()));

        verify(repository).updateStatusByStorageKey(TENANT, KEY, AttachmentStatus.FAILED);
    }

    @Test
    @DisplayName("④ 订阅者：附件还没登记（影响 0 行）**不抛异常** —— D10 的顺序下这是常态")
    void 订阅者影响零行不抛异常() {
        when(repository.updateStatusByStorageKey(eq(TENANT), eq(KEY), any())).thenReturn(0);
        StorageObjectEventListener listener = new StorageObjectEventListener(repository);

        listener.onVerified(new StorageObjectVerifiedEvent(TENANT, KEY, 1L, "\"e\"", null, Instant.now()));
    }
}

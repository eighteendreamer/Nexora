package com.nexora.testcase.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.testcase.application.command.ConfirmAttachmentCommand;
import com.nexora.testcase.application.command.DeleteAttachmentCommand;
import com.nexora.testcase.application.command.RegisterAttachmentCommand;
import com.nexora.testcase.domain.TestCaseErrorCode;
import com.nexora.testcase.domain.event.TestCaseAttachmentAddedEvent;
import com.nexora.testcase.domain.model.TestCase;
import com.nexora.testcase.domain.model.TestCaseAttachment;
import com.nexora.testcase.domain.repository.TestCaseAttachmentRepository;
import com.nexora.storage.api.StorageFacade;
import com.nexora.storage.api.StorageObjectSnapshot;
import com.nexora.testcase.infrastructure.TestCaseSettings;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用例附件的登记与删除。
 *
 * <p>对应 {@code 04-api-contract.md} §7.4 / §7.5。
 *
 * <p>⚠️ <strong>本阶段只登记元数据，不做文件上传</strong>（M19 Storage 未交付）：
 * 登记后 {@code uploadStatus = PENDING}、{@code storageKey} 为空；
 * 前端拿到记录后自行上传，再回调确认。
 *
 * <p><strong>为什么登记附件<u>不</u>动用例行</strong>：
 * 附件是<strong>独立聚合</strong>（{@code 02-domain-model.md} §1.1），
 * 它有自己的 {@code version} 与审计。让「登记附件」去改用例行会让
 * 两个不相关的并发操作互相冲突（改附件的版本会顶掉改标题的版本）。
 * <strong>因此本服务不调用 {@code writeSupport.persist}</strong>——
 * 这与标签 / 链接的处理<strong>刻意不同</strong>（那两者要动用例行，
 * 因为它们是对用例内容的补充，而附件是「资料」）。
 */
@Service("testCaseAttachmentCommandService")
public class TestCaseAttachmentCommandService {

    private final TestCaseAccessGuard guard;
    private final TestCaseWriteSupport writeSupport;
    private final TestCaseAttachmentRepository attachmentRepository;
    private final TestCaseSettings settings;
    private final StorageFacade storageFacade;

    /**
     * 构造服务。
     *
     * @param guard                访问守卫
     * @param writeSupport         写操作公共动作
     * @param attachmentRepository 附件仓储
     * @param settings             本模块配置（附件大小上限）
     * @param storageFacade        M19 的对象存储门面（只用于 {@code requireIssued} / 快照）
     */
    public TestCaseAttachmentCommandService(
            TestCaseAccessGuard guard,
            TestCaseWriteSupport writeSupport,
            TestCaseAttachmentRepository attachmentRepository,
            TestCaseSettings settings,
            StorageFacade storageFacade) {
        this.guard = guard;
        this.writeSupport = writeSupport;
        this.attachmentRepository = attachmentRepository;
        this.settings = settings;
        this.storageFacade = storageFacade;
    }

    /**
     * 登记附件元数据（对应 {@code POST /api/v1/test-cases/{id}/attachments}）。
     *
     * @param testCaseId 用例标识
     * @param command    命令
     * @return 新附件的标识
     * @throws NexoraException 不可见（404）／容器已归档或角色不足（403）／
     *                         文件名非法或大小非法（400）
     */
    @Transactional
    public long register(long testCaseId, RegisterAttachmentCommand command) {
        long tenantId = guard.tenantId();
        TestCase testCase = guard.requireWritableTestCase(testCaseId).testCase();

        long maxBytes = settings.attachmentMaxSizeBytes(tenantId);
        if (command.fileSize() > maxBytes) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_ATTACHMENT_SIZE_INVALID,
                    "附件大小超过上限 " + maxBytes + " 字节：" + command.fileSize());
        }
        // TestCaseAttachment.register 会校验文件名（长度 / 路径分隔符 / 控制字符）
        TestCaseAttachment attachment = TestCaseAttachment.register(
                tenantId,
                testCaseId,
                command.fileName(),
                command.fileSize(),
                command.contentType(),
                guard.operator(),
                Instant.now());
        TestCaseAttachment saved = attachmentRepository.insert(attachment);

        writeSupport.audit(testCaseId, "testcase.attachment.add", false,
                "asRole=" + guard.roleOf(testCase.projectId())
                        + "; attachmentId=" + saved.id()
                        + "; fileSize=" + saved.fileSize());
        // ⚠️ 事件带 fileName（元数据，§3.4 的明示例外），但**不带 storageKey**（敏感值）
        writeSupport.publish(List.of(new TestCaseAttachmentAddedEvent(
                tenantId,
                testCaseId,
                testCase.projectId(),
                saved.id(),
                saved.fileName(),
                Instant.now())));
        return saved.id();
    }

    /**
     * 确认附件上传完成（{@code PATCH /api/v1/test-cases/{id}/attachments/{attachmentId}}）。
     *
     * <p>⚠️ <strong>2026-10-09 新增</strong>：补上 {@code 04-api-contract} §7.4 里
     * <strong>一直缺失的「确认动作」</strong>（登记为 {@code OPEN-DECISIONS} O-45）。
     * 领域层的 {@link TestCaseAttachment#confirm} 与仓储的 {@code updateWithVersion}
     * 注释里都写着它的存在，只是<strong>没有服务方法与端点</strong> ——
     * 于是附件永远停在 {@code PENDING}。
     *
     * <h2>⚠️⚠️ 「客户端说完成了」不是证据</h2>
     * <p>本方法<strong>不信</strong>客户端提交的键，而是：
     * <ol>
     *   <li>调 {@link StorageFacade#requireIssued} —— 键必须是 M19 为<strong>本租户</strong>
     *       签发过的（否则客户端可以填别的租户的键）；</li>
     *   <li>查一次快照 —— <strong>只有 M19 说已核实</strong>才置 {@code READY}。</li>
     * </ol>
     * 少了第 2 步，附件会在「存储里没有字节」的情况下被标成就绪，而
     * <strong>下载时才发现是坏的</strong>。
     *
     * <h2>⚠️ 为什么不用 M19 的事件订阅</h2>
     * <p>M07/M08 靠「按 {@code storage_key} 置位」的订阅者兜「先登记后核实」的顺序，
     * 而本模块的 {@code PENDING} 行<strong>还没有键</strong>（键正是本方法写进去的）——
     * 事件<strong>无从关联</strong>。因此 M09 只能走显式确认，
     * 且必须<strong>先核实、后确认</strong>。
     *
     * @param testCaseId   用例标识
     * @param attachmentId 附件标识
     * @param command      确认命令（只带 {@code storageKey}）
     * @throws NexoraException 不可见（404）／容器已归档或角色不足（403）／
     *                         附件不存在（404）／键不是 M19 签发的（400/404）／
     *                         键指向的对象尚未核实（409）／状态不是 {@code PENDING}（409）
     */
    @Transactional
    public void confirm(long testCaseId, long attachmentId, ConfirmAttachmentCommand command) {
        long tenantId = guard.tenantId();
        TestCase testCase = guard.requireWritableTestCase(testCaseId).testCase();

        TestCaseAttachment attachment = attachmentRepository.findById(tenantId, attachmentId)
                .orElseThrow(() -> new NexoraException(
                        TestCaseErrorCode.TEST_CASE_ATTACHMENT_NOT_FOUND,
                        "附件不存在或无权访问：" + attachmentId));
        if (attachment.testCaseId() != testCase.id()) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_ATTACHMENT_NOT_FOUND,
                    "附件不属于该用例：" + attachmentId);
        }

        String storageKey = command.storageKey();
        // ① 键必须是 M19 为本租户签发过的（未签发 400 / 别的租户 404 / 已删除 409）
        storageFacade.requireIssued(storageKey, tenantId);

        // ② ⚠️ 只有 M19 说「已核实」才置 READY —— 客户端说了不算
        boolean verified = storageFacade
                .findSnapshot(tenantId, storageKey)
                .map(StorageObjectSnapshot::isReady)
                .orElse(false);
        if (!verified) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_ATTACHMENT_NOT_WRITABLE,
                    "对象尚未核实通过，请先调 M19 的 POST /storage/objects/{id}/verify");
        }

        // ③ 领域层置位（PENDING → READY，并写入 storageKey）
        attachment.confirm(storageKey, guard.operator(), Instant.now());
        attachmentRepository
                .updateWithVersion(attachment)
                .orElseThrow(() -> new NexoraException(
                        TestCaseErrorCode.TEST_CASE_ATTACHMENT_NOT_WRITABLE,
                        "附件已被他人修改，请刷新后重试：" + attachmentId));

        writeSupport.audit(testCaseId, "testcase.attachment.confirm", false,
                "asRole=" + guard.roleOf(testCase.projectId())
                        + "; attachmentId=" + attachmentId + "; key=" + storageKey);
    }

    /**
     * 删除附件（{@code DELETE /api/v1/test-cases/{id}/attachments/{attachmentId}}）。
     *
     * <p><strong>高危 + 二次确认</strong>：附件是「资料」，删了就无法从数据库恢复。
     *
     * <p>⚠️ <strong>本方法只删数据库行，不删对象存储里的文件</strong>——
     * M19 Storage 未交付，因此「删了行但对象还在」是当前的<strong>已知状态</strong>。
     * 交付 M19 后需要补一个「先标记待删、再由后台任务清理对象」的流程。
     *
     * @param testCaseId   用例标识
     * @param attachmentId 附件标识
     * @param command      命令（{@code confirmed} 必须为 {@code true}）
     * @throws NexoraException 未二次确认（428）／不可见（404）／
     *                         容器已归档或角色不足（403）／附件不存在（404）
     */
    @Transactional
    public void delete(long testCaseId, long attachmentId, DeleteAttachmentCommand command) {
        CommandSupport.requireConfirmed(command.confirmed(), "删除附件");

        long tenantId = guard.tenantId();
        TestCase testCase = guard.requireWritableTestCase(testCaseId).testCase();

        TestCaseAttachment attachment = attachmentRepository.findById(tenantId, attachmentId)
                .orElseThrow(() -> new NexoraException(
                        TestCaseErrorCode.TEST_CASE_ATTACHMENT_NOT_FOUND,
                        "附件不存在或无权访问：" + attachmentId));
        // 附件必须属于该用例：否则「删 A 用例的附件」可以用 B 用例的 id 绕过——
        // 两者的可见性判定可能不同（不同项目），而那是一条静默的越权路径
        if (attachment.testCaseId() != testCase.id()) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_ATTACHMENT_NOT_FOUND,
                    "附件不属于该用例：" + attachmentId);
        }
        attachmentRepository.delete(tenantId, attachmentId);

        writeSupport.audit(testCaseId, "testcase.attachment.delete", true,
                "asRole=" + guard.roleOf(testCase.projectId())
                        + "; attachmentId=" + attachmentId);
    }
}

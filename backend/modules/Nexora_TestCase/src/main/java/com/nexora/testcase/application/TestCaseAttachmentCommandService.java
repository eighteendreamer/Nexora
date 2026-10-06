package com.nexora.testcase.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.testcase.application.command.DeleteAttachmentCommand;
import com.nexora.testcase.application.command.RegisterAttachmentCommand;
import com.nexora.testcase.domain.TestCaseErrorCode;
import com.nexora.testcase.domain.event.TestCaseAttachmentAddedEvent;
import com.nexora.testcase.domain.model.TestCase;
import com.nexora.testcase.domain.model.TestCaseAttachment;
import com.nexora.testcase.domain.repository.TestCaseAttachmentRepository;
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

    /**
     * 构造服务。
     *
     * @param guard                访问守卫
     * @param writeSupport         写操作公共动作
     * @param attachmentRepository 附件仓储
     * @param settings             本模块配置（附件大小上限）
     */
    public TestCaseAttachmentCommandService(
            TestCaseAccessGuard guard,
            TestCaseWriteSupport writeSupport,
            TestCaseAttachmentRepository attachmentRepository,
            TestCaseSettings settings) {
        this.guard = guard;
        this.writeSupport = writeSupport;
        this.attachmentRepository = attachmentRepository;
        this.settings = settings;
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

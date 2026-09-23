package com.nexora.task;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.AbstractIntegrationTest;
import com.nexora.task.domain.model.AttachmentFileName;
import com.nexora.task.domain.model.StorageKey;
import com.nexora.task.domain.model.Task;
import com.nexora.task.domain.model.TaskAttachment;
import com.nexora.task.domain.model.TaskCode;
import com.nexora.task.domain.model.TaskTitle;
import com.nexora.task.domain.model.TaskType;
import com.nexora.task.domain.model.UploadStatus;
import com.nexora.task.domain.repository.TaskAttachmentRepository;
import com.nexora.task.domain.repository.TaskRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * M08 附件「写入可查」集成测试（P0 缺陷 O-30 的同类守门）。
 *
 * <p>M08 的 {@code V801} <strong>抄了 M07 附件表同一个错误模式</strong>
 * （{@code {0,510}} 超 PostgreSQL 正则上限），本轮已改成 {@code *}
 * 并补上独立的长度 CHECK。本类与
 * {@link com.nexora.requirement.RequirementAttachmentWriteIntegrationTest}
 * 对称：都必须<strong>真的插一行附件</strong>，而不是只断言「读空表」——
 * 空表读取不触发 CHECK，正是原缺陷躲过全部断言的原因。
 *
 * <p>长度边界（511 成功 / 512 被拒）用原生 {@code JdbcTemplate} 直插，
 * 绕过领域值对象，专测<strong>库层那道兜底</strong>。
 *
 * <p>类级退出外层事务（{@code NOT_SUPPORTED}）的理由同 M07 的对称测试：
 * 边界用例会制造一次失败的语句，留在同一事务里会让后续语句全部被中止。
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class TaskAttachmentWriteIntegrationTest extends AbstractIntegrationTest {

    /** 本类专用租户，避免与其它测试互相干扰。 */
    private static final long TENANT = 9_880_001L;

    /** 本类专用项目（{@code project.task} 刻意不建到 {@code project.project} 的外键）。 */
    private static final long PROJECT = 98_800_001L;

    /** 员工标识（任务创建人 / 负责人）。 */
    private static final long EMPLOYEE = 9_880_002L;

    @Autowired
    private TaskRepository taskRepository;

    @Autowired
    private TaskAttachmentRepository attachmentRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void 清理本租户的任务数据() {
        // task_attachment 由 ON DELETE CASCADE 一并清理。
        jdbcTemplate.update("DELETE FROM project.task WHERE tenant_id = ?", TENANT);
    }

    @Test
    @DisplayName("附件写入可查：真实插入一行 task_attachment 并读回")
    void 附件写入可查() {
        Task task = taskRepository.insert(newTask("TASK880001", "附件宿主"));

        TaskAttachment saved = attachmentRepository.insert(TaskAttachment.create(
                TENANT, task.id(), new AttachmentFileName("设计稿.pdf"), 1024L,
                "application/pdf", new StorageKey("tenant/88/task/1/uuid.pdf"),
                20 * 1024 * 1024L, "system"));

        assertThat(saved.id()).as("插入应返回生成的标识").isNotNull();
        assertThat(attachmentRepository.findById(TENANT, saved.id()))
                .as("写入后必须能按标识查回（写入可查）")
                .isPresent()
                .get()
                .satisfies(attachment -> {
                    assertThat(attachment.storageKey().value())
                            .isEqualTo("tenant/88/task/1/uuid.pdf");
                    assertThat(attachment.uploadStatus()).isEqualTo(UploadStatus.PENDING);
                });
        assertThat(attachmentRepository.listByTask(TENANT, task.id())).hasSize(1);
    }

    @Test
    @DisplayName("storage_key 长度边界：511 字符成功、512 字符被库层拒绝")
    void 存储键长度边界() {
        long taskId = taskRepository.insert(newTask("TASK880002", "边界宿主")).id();

        assertThat(insertAttachmentRaw(taskId, "a".repeat(511)))
                .as("511 字符是原语义的上界，必须被接受")
                .isEqualTo(1);
        assertThatThrownBy(() -> insertAttachmentRaw(taskId, "a".repeat(512)))
                .as("512 字符超过上界，必须被库层拒绝")
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /**
     * 直接插一行附件（绕过领域层，专测库层 CHECK）。
     *
     * <p>库层长度上界必须<strong>真的存在</strong>：仅靠
     * {@code varchar(512)} 会让 512 字符的键通过，比原正则的 511 上界宽一格。
     */
    private int insertAttachmentRaw(long taskId, String storageKey) {
        return jdbcTemplate.update(
                "INSERT INTO project.task_attachment (tenant_id, task_id, file_name,"
                        + " file_size, storage_key, upload_status, created_at, updated_at)"
                        + " VALUES (?, ?, 'a.pdf', 1024, ?, 'PENDING', now(), now())",
                TENANT, taskId, storageKey);
    }

    private Task newTask(String code, String title) {
        return Task.create(
                TENANT, PROJECT, new TaskCode(code), new TaskTitle(title), null,
                TaskType.TASK, null, null, 0, null, EMPLOYEE, null, null, null,
                "system", EMPLOYEE);
    }
}

package com.nexora.requirement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.AbstractIntegrationTest;
import com.nexora.requirement.domain.model.AttachmentFileName;
import com.nexora.requirement.domain.model.AttachmentStatus;
import com.nexora.requirement.domain.model.Requirement;
import com.nexora.requirement.domain.model.RequirementAttachment;
import com.nexora.requirement.domain.model.RequirementCode;
import com.nexora.requirement.domain.model.RequirementTitle;
import com.nexora.requirement.domain.model.RequirementType;
import com.nexora.requirement.domain.model.StorageKey;
import com.nexora.requirement.domain.repository.RequirementAttachmentRepository;
import com.nexora.requirement.domain.repository.RequirementRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * M07 附件「写入可查」集成测试（P0 缺陷 O-30 的回归守门）。
 *
 * <p><strong>本类存在的唯一理由</strong>：M07 的附件功能交付时只测过「读」
 * （空表 → 200），而<strong>空表读取不触发 CHECK</strong>，
 * 于是 {@code V701} 里 {@code storage_key} 的
 * {@code CHECK (... ~ '^[A-Za-z0-9][A-Za-z0-9/_.-]{0,510}$')} 从未被执行过。
 * PostgreSQL 的正则重复上限是 255（{@code RE_DUP_MAX}），
 * 该正则会让<strong>任何一次 {@code requirement_attachment} 插入</strong>都报
 * {@code invalid regular expression: invalid repetition count(s)}——
 * 即「附件功能从交付起就是坏的，却没有任何构建失败」。
 *
 * <p>因此本类必须<strong>真的插一行附件</strong>并断言成功，
 * 而不是只断言「读空表返回 200」。这正是项目纪律要求的「写入可查」。
 *
 * <p><strong>类级退出外层事务</strong>（{@code NOT_SUPPORTED}）：边界用例会制造
 * 一次<strong>失败的语句</strong>，留在同一事务里会让后续语句全部报
 * 「当前事务已被中止」；退出后每条语句各自提交 / 回滚，断言互不影响。
 * 代价是数据不自动回滚，故 {@link BeforeEach} 必须清理。
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class RequirementAttachmentWriteIntegrationTest extends AbstractIntegrationTest {

    /** 本类专用租户，避免与其它测试互相干扰。 */
    private static final long TENANT = 9_870_001L;

    /** 员工标识（需求创建人）。 */
    private static final long EMPLOYEE = 8_700_001L;

    @Autowired
    private RequirementRepository requirementRepository;

    @Autowired
    private RequirementAttachmentRepository attachmentRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void 清理本租户的需求数据() {
        // requirement_attachment 由 ON DELETE CASCADE 一并清理。
        // 不清理会在重跑时撞 uk_requirement_code（本类用固定编码）。
        jdbcTemplate.update("DELETE FROM project.requirement WHERE tenant_id = ?", TENANT);
    }

    @Test
    @DisplayName("附件写入可查：真实插入一行 requirement_attachment 并读回")
    void 附件写入可查() {
        Requirement requirement = requirementRepository.insert(draft("REQ870001", "附件宿主"));

        RequirementAttachment saved = attachmentRepository.insert(RequirementAttachment.create(
                TENANT, requirement.id(), new AttachmentFileName("设计稿.pdf"), 1024L,
                "application/pdf", new StorageKey("tenant/87/req/1/uuid.pdf"),
                20 * 1024 * 1024L, "system"));

        assertThat(saved.id()).as("插入应返回生成的标识").isNotNull();
        // ★ 写入之后必须能查回来——「插入成功」本身要由读路径确认，
        //   否则「插了个寂寞」也会通过
        assertThat(attachmentRepository.findById(TENANT, saved.id()))
                .as("写入后必须能按标识查回（写入可查）")
                .isPresent()
                .get()
                .satisfies(attachment -> {
                    assertThat(attachment.storageKey().value())
                            .isEqualTo("tenant/87/req/1/uuid.pdf");
                    assertThat(attachment.uploadStatus()).isEqualTo(AttachmentStatus.PENDING);
                });
        assertThat(attachmentRepository.listByRequirement(TENANT, requirement.id())).hasSize(1);
    }

    @Test
    @DisplayName("storage_key 长度边界：511 字符成功、512 字符被库层拒绝")
    void 存储键长度边界() {
        long requirementId = requirementRepository.insert(draft("REQ870002", "边界宿主")).id();

        // 恰好 511：原正则 ^[A-Za-z0-9][A-Za-z0-9/_.-]{0,510}$ 的闭区间上界，
        // 修复后必须仍被接受（长度上界由独立的 CHECK 承担）
        assertThat(insertAttachmentRaw(requirementId, "a".repeat(511)))
                .as("511 字符是原语义的上界，必须被接受")
                .isEqualTo(1);
        // 512：超出上界，必须被库层拒绝
        assertThatThrownBy(() -> insertAttachmentRaw(requirementId, "a".repeat(512)))
                .as("512 字符超过上界，必须被库层拒绝")
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /**
     * 直接插一行附件（绕过领域层，专测库层 CHECK）。
     *
     * <p>刻意用原生 {@code JdbcTemplate}：领域值对象 {@code StorageKey} 自己也会校验，
     * 走仓储会被领域层抢先拦下，就测不到<strong>库层那道兜底</strong>——
     * 而本缺陷恰恰只在库层。
     */
    private int insertAttachmentRaw(long requirementId, String storageKey) {
        return jdbcTemplate.update(
                "INSERT INTO project.requirement_attachment (tenant_id, requirement_id, file_name,"
                        + " file_size, storage_key, upload_status, created_at, updated_at)"
                        + " VALUES (?, ?, 'a.pdf', 1024, ?, 'PENDING', now(), now())",
                TENANT, requirementId, storageKey);
    }

    private Requirement draft(String code, String title) {
        return Requirement.createDraft(
                TENANT, new RequirementCode(code), new RequirementTitle(title), null,
                RequirementType.STORY, null, null, null, 0, null, null, "system", EMPLOYEE);
    }
}

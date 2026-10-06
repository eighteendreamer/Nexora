package com.nexora.testcase.adapter.output.persistence;

import static com.nexora.testcase.adapter.output.persistence.entity.table.TestCaseAttachmentEntityTableDef.TEST_CASE_ATTACHMENT_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.testcase.adapter.output.persistence.entity.TestCaseAttachmentEntity;
import com.nexora.testcase.adapter.output.persistence.mapper.TestCaseAttachmentMapper;
import com.nexora.testcase.domain.model.TestCaseAttachment;
import com.nexora.testcase.domain.model.UploadStatus;
import com.nexora.testcase.domain.repository.TestCaseAttachmentRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * 用例附件仓储实现（MyBatis-Flex）。
 *
 * <p>⚠️ <strong>本类<u>有</u> {@code delete}</strong>——与 {@code TestCaseRepository}
 * （无删除，只有归档）相反。理由：附件是<strong>「资料」而不是「内容」</strong>，
 * 删掉一个附件不会让用例本身变得不可理解。
 *
 * <p><strong>★ {@code updateByQuery} 必须用 {@code ignoreNulls = false}</strong>：
 * 「标记失败时清空 {@code storage_key}」是一个把列写成 {@code NULL} 的操作，
 * 用默认的 {@code ignoreNulls = true} 会让它<strong>静默无效</strong>，
 * 然后被 {@code ck_test_case_attachment_failed_no_key} 拒绝——
 * 用户看到「附件不可修改」而真实原因是「键没被清掉」。
 *
 * <p><strong>{@code delete} 只删数据库行，不删对象存储里的文件</strong>：
 * M19 Storage 未交付，因此「删了行但对象还在」是当前的<strong>已知状态</strong>
 * （已在仓储接口的 Javadoc 登记）。
 */
@Repository
public class TestCaseAttachmentRepositoryImpl implements TestCaseAttachmentRepository {

    private final TestCaseAttachmentMapper attachmentMapper;

    private final JdbcTemplate jdbcTemplate;

    /**
     * 构造仓储实现。
     *
     * @param attachmentMapper 附件 Mapper
     * @param jdbcTemplate     JDBC 模板（仅用于长期 PENDING 巡检）
     */
    public TestCaseAttachmentRepositoryImpl(
            TestCaseAttachmentMapper attachmentMapper, JdbcTemplate jdbcTemplate) {
        this.attachmentMapper = attachmentMapper;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public TestCaseAttachment insert(TestCaseAttachment attachment) {
        TestCaseAttachmentEntity entity = toEntity(attachment);
        attachmentMapper.insert(entity);
        // ⚠️ **必须回填数据库生成的 id**（本缺陷由集成测试抓到）：
        //    返回传入的对象会让 `saved.id()` 为 null，于是
        //    `TestCaseAttachmentCommandService.register` 返回 null，
        //    「登记附件」接口的响应里没有新附件标识——前端拿不到它，
        //    也就无法随后上传与回调确认。**编译、启动、代码审查都发现不了它。**
        return TestCaseAttachment.restore(
                entity.getId(),
                attachment.tenantId(),
                attachment.testCaseId(),
                attachment.fileName(),
                attachment.fileSize(),
                attachment.contentType(),
                attachment.storageKey(),
                attachment.uploadStatus(),
                attachment.version(),
                attachment.createdAt(),
                attachment.createdBy(),
                attachment.updatedAt(),
                attachment.updatedBy());
    }

    @Override
    public Optional<TestCaseAttachment> updateWithVersion(TestCaseAttachment attachment) {
        if (attachment.id() == null) {
            // 没有 id 时 eq(null) 会被 MyBatis-Flex 当成「条件不生效」直接忽略，
            // 于是 WHERE 只剩 tenant_id + version——一次更新会改掉本租户内所有
            // 版本号相同的附件行，且不报错。必须在这里拦下
            throw new IllegalArgumentException("乐观锁更新必须携带附件标识（id 不能为空）");
        }
        long expectedVersion = attachment.version();
        TestCaseAttachmentEntity entity = toEntity(attachment);
        // 版本递增只能有一处定义（M08 的 O-36 教训）
        entity.setVersion(expectedVersion + 1);
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_CASE_ATTACHMENT_ENTITY.ID.eq(attachment.id()))
                .and(TEST_CASE_ATTACHMENT_ENTITY.TENANT_ID.eq(attachment.tenantId()))
                .and(TEST_CASE_ATTACHMENT_ENTITY.VERSION.eq(expectedVersion));
        // ignoreNulls = false：见类注释——清空 storage_key 必须真的写下去
        int rows = attachmentMapper.updateByQuery(entity, false, wrapper);
        if (rows == 0) {
            return Optional.empty();
        }
        attachment.onPersisted(expectedVersion + 1);
        return Optional.of(attachment);
    }

    @Override
    public Optional<TestCaseAttachment> findById(long tenantId, long id) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_CASE_ATTACHMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_ATTACHMENT_ENTITY.ID.eq(id));
        return Optional.ofNullable(attachmentMapper.selectOneByQuery(wrapper))
                .map(TestCaseAttachmentRepositoryImpl::toDomain);
    }

    @Override
    public List<TestCaseAttachment> listByTestCase(long tenantId, long testCaseId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_CASE_ATTACHMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_ATTACHMENT_ENTITY.TEST_CASE_ID.eq(testCaseId))
                .orderBy(TEST_CASE_ATTACHMENT_ENTITY.CREATED_AT.asc(),
                        TEST_CASE_ATTACHMENT_ENTITY.ID.asc());
        return attachmentMapper.selectListByQuery(wrapper).stream()
                .map(TestCaseAttachmentRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public Map<Long, List<TestCaseAttachment>> listByTestCases(
            long tenantId, Collection<Long> testCaseIds) {
        if (testCaseIds == null || testCaseIds.isEmpty()) {
            return Map.of();
        }
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEST_CASE_ATTACHMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_ATTACHMENT_ENTITY.TEST_CASE_ID.in(testCaseIds))
                .orderBy(TEST_CASE_ATTACHMENT_ENTITY.CREATED_AT.asc(),
                        TEST_CASE_ATTACHMENT_ENTITY.ID.asc());
        Map<Long, List<TestCaseAttachment>> grouped = new LinkedHashMap<>();
        for (TestCaseAttachmentEntity entity : attachmentMapper.selectListByQuery(wrapper)) {
            grouped.computeIfAbsent(entity.getTestCaseId(), key -> new ArrayList<>())
                    .add(toDomain(entity));
        }
        return grouped;
    }

    @Override
    public int countByTestCase(long tenantId, long testCaseId) {
        return (int) attachmentMapper.selectCountByQuery(QueryWrapper.create()
                .where(TEST_CASE_ATTACHMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_ATTACHMENT_ENTITY.TEST_CASE_ID.eq(testCaseId)));
    }

    @Override
    public int delete(long tenantId, long id) {
        return attachmentMapper.deleteByQuery(QueryWrapper.create()
                .where(TEST_CASE_ATTACHMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEST_CASE_ATTACHMENT_ENTITY.ID.eq(id)));
    }

    @Override
    public List<Long> findStalePending(long tenantId, int pendingHours, int limit) {
        // 巡检：前端登记元数据后从未回调确认 → 永远停在 PENDING，
        // 用户看到一个「上传中」的附件，而实际上传早已失败。
        // 这类缺陷**不会报错**，只能靠巡检发现。
        // ⚠️ 用 now() - make_interval(hours => ?) 而不是 now() - (? || ' hours')::interval：
        //    后者把整数拼进字符串，是一个「看起来对但依赖隐式转换」的写法
        return jdbcTemplate.queryForList(
                "SELECT a.id FROM project.test_case_attachment a"
                        + " WHERE a.tenant_id = ?"
                        + " AND a.upload_status = 'PENDING'"
                        + " AND a.created_at < now() - make_interval(hours => ?)"
                        + " ORDER BY a.created_at"
                        + " LIMIT ?",
                Long.class,
                tenantId,
                pendingHours,
                limit);
    }

    private static TestCaseAttachmentEntity toEntity(TestCaseAttachment attachment) {
        TestCaseAttachmentEntity entity = new TestCaseAttachmentEntity();
        entity.setId(attachment.id());
        entity.setTenantId(attachment.tenantId());
        entity.setTestCaseId(attachment.testCaseId());
        entity.setFileName(attachment.fileName());
        entity.setFileSize(attachment.fileSize());
        entity.setContentType(attachment.contentType());
        entity.setStorageKey(attachment.storageKey());
        entity.setUploadStatus(attachment.uploadStatus().name());
        entity.setVersion(attachment.version());
        entity.setCreatedAt(attachment.createdAt());
        entity.setCreatedBy(attachment.createdBy());
        entity.setUpdatedAt(attachment.updatedAt());
        entity.setUpdatedBy(attachment.updatedBy());
        return entity;
    }

    private static TestCaseAttachment toDomain(TestCaseAttachmentEntity entity) {
        return TestCaseAttachment.restore(
                entity.getId(),
                entity.getTenantId() == null ? 0L : entity.getTenantId(),
                entity.getTestCaseId() == null ? 0L : entity.getTestCaseId(),
                entity.getFileName(),
                entity.getFileSize() == null ? 0L : entity.getFileSize(),
                entity.getContentType(),
                entity.getStorageKey(),
                // 取值由库层 ck_test_case_attachment_status 保证，直接 valueOf
                UploadStatus.valueOf(entity.getUploadStatus()),
                entity.getVersion() == null ? 0L : entity.getVersion(),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy());
    }
}

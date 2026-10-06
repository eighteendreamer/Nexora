package com.nexora.testcase.domain.repository;

import com.nexora.testcase.domain.model.TestCaseAttachment;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 用例附件仓储。
 *
 * <p>⚠️ <strong>本接口<u>有</u> {@code delete}</strong>——与
 * {@code TestCaseRepository}（无删除，只有归档）相反。
 * 理由：附件是<strong>「资料」而不是「内容」</strong>，
 * 删掉一个附件不会让用例本身变得不可理解；
 * 而「用例」的删除会让审计链断裂（{@code 02-domain-model.md} §1.2）。
 *
 * <p><strong>本阶段只登记元数据，不做文件上传</strong>（M19 Storage 未交付）：
 * {@link #insert} 写入的 {@code storageKey} 恒为空、状态恒为 {@code PENDING}。
 */
public interface TestCaseAttachmentRepository {

    /**
     * 登记附件元数据（{@code storageKey} 为空、状态为 {@code PENDING}）。
     *
     * @param attachment 附件（{@code id} 为空）
     * @return 落库后的附件（含生成的主键）
     */
    TestCaseAttachment insert(TestCaseAttachment attachment);

    /**
     * 按乐观锁更新（确认上传 / 标记失败 / 重试）。
     *
     * <p>⚠️ 与 {@code TestCaseRepository.updateWithVersion} 同一纪律：
     * 新版本 = {@code attachment.version() + 1}，<strong>递增只能有一处定义</strong>；
     * 且必须校验 {@code id} 非空（{@code eq(null)} 会被静默忽略）。
     *
     * <p>⚠️ <strong>{@code storage_key} 允许被写回 {@code null}</strong>
     * （{@code FAILED} 状态要求它为空）——因此实现的 UPDATE
     * <strong>必须使用 {@code ignoreNulls = false}</strong>。
     * 用默认的 {@code ignoreNulls = true} 会让「清空 storage_key」静默失效，
     * 而库层的 {@code ck_test_case_attachment_failed_no_key} 会拒绝这次写入 →
     * 用户看到「附件不可修改」而真实原因是「键没被清掉」。
     *
     * @param attachment 附件（其 {@code version} 是期望的旧版本）
     * @return 更新后的附件；版本不匹配时为空
     */
    Optional<TestCaseAttachment> updateWithVersion(TestCaseAttachment attachment);

    /**
     * 按标识查（带租户过滤）。
     *
     * @param tenantId 租户标识
     * @param id       附件标识
     * @return 附件，不存在时为空
     */
    Optional<TestCaseAttachment> findById(long tenantId, long id);

    /**
     * 列出某用例的附件（按 {@code created_at} 升序）。
     *
     * @param tenantId   租户标识
     * @param testCaseId 用例标识
     * @return 附件列表
     */
    List<TestCaseAttachment> listByTestCase(long tenantId, long testCaseId);

    /**
     * 批量列出多个用例的附件（<strong>避免列表页 N+1</strong>）。
     *
     * @param tenantId    租户标识
     * @param testCaseIds 用例标识集合，不可为空
     * @return 用例标识 → 附件列表
     */
    Map<Long, List<TestCaseAttachment>> listByTestCases(
            long tenantId, Collection<Long> testCaseIds);

    /**
     * 附件数。
     *
     * @param tenantId   租户标识
     * @param testCaseId 用例标识
     * @return 附件数
     */
    int countByTestCase(long tenantId, long testCaseId);

    /**
     * 删除附件（<strong>物理删除</strong>）。
     *
     * <p>⚠️ <strong>本方法只删数据库行，不删对象存储里的文件</strong>——
     * M19 Storage 未交付，因此「删了行但对象还在」是当前的<strong>已知状态</strong>。
     * 交付 M19 后需要补一个「先标记待删、再由后台任务清理对象」的流程；
     * 直接在这里调 Storage 会把一个<strong>跨模块的外部调用</strong>塞进仓储实现，
     * 而它失败时没有补偿机制。
     *
     * @param tenantId 租户标识
     * @param id       附件标识
     * @return 删除的行数（0 表示不存在或不属于该租户）
     */
    int delete(long tenantId, long id);

    /**
     * 长期 {@code PENDING} 的附件巡检（{@code 03-database-design.md} §11）。
     *
     * <p>前端登记元数据后若从未回调确认，这条记录会永远停在 {@code PENDING}——
     * 用户看到一个「上传中」的附件，而实际上传早已失败。
     * 这类缺陷<strong>不会报错</strong>，只能靠巡检发现。
     *
     * @param tenantId       租户标识
     * @param pendingHours   超过多少小时仍 {@code PENDING} 视为异常
     * @param limit          最多返回多少条
     * @return 异常附件的标识
     */
    List<Long> findStalePending(long tenantId, int pendingHours, int limit);
}

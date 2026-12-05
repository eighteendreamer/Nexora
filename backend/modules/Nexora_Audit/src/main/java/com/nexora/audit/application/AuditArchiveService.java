package com.nexora.audit.application;

import com.nexora.audit.domain.AuditErrorCode;
import com.nexora.audit.domain.AuditSettings;
import com.nexora.audit.domain.model.ArchivePartitionName;
import com.nexora.audit.domain.event.AuditArchiveCompletedEvent;
import com.nexora.audit.domain.model.AuditArchiveBatch;
import com.nexora.audit.domain.repository.AuditArchiveBatchRepository;
import com.nexora.audit.domain.repository.AuditArchiveStore;
import com.nexora.audit.domain.service.AuditRetentionPolicy;
import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import java.io.UncheckedIOException;
import java.time.Instant;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

/**
 * 归档批次编排。
 *
 * <p>状态机（{@code 03-database-design.md} §5、{@code 04-api-contract.md} §8）：
 *
 * <pre>
 * PENDING ──导出──▶ EXPORTED ──校验──▶ VERIFIED ──detach──▶ DETACHED ──purge──▶ PURGED
 *    └──────────────────────── 任一步失败 ────────────────────────▶ FAILED
 * </pre>
 *
 * <p><strong>不允许跳步</strong>：状态推进由 {@link AuditArchiveBatch} 的各转换方法
 * 自行校验，例如 {@code VERIFIED.detach(...)} 之外的调用会抛
 * {@code AUDIT_ARCHIVE_STATE_INVALID}。把规则放在领域对象里而不是服务里，
 * 是为了让「非法推进」在编译与单元测试层面就无法表达。
 *
 * <p><strong>刻意不加类级 {@code @Transactional}</strong>：
 * 归档是「多步、可观察、每步留痕」的运维流程，不是一次原子业务操作。
 * 若整个流程共用一个事务，导出失败时写入的 {@code FAILED} 状态会随事务一起回滚，
 * 结果是「批次消失了」——而管理员最需要知道的恰恰是「这批失败了、失败在哪一步」。
 * 因此每一步各自提交（仓储调用各自成事务），失败也能留下痕迹。
 * 代价是流程中途崩溃会停在某个中间态，但中间态本身是可见且可继续的
 * （例如停在 {@code EXPORTED} 可以重新校验）。
 */
@Service
public class AuditArchiveService {

    /** 归档相关审计的资源类型。 */
    private static final String RESOURCE_TYPE = "audit";

    private final AuditArchiveBatchRepository batchRepository;
    private final AuditArchiveStore archiveStore;
    private final AuditSettings settings;
    private final AuditEventPublisher auditPublisher;
    /**
     * 归档完成事件的发布口（契约 §4.3 要求与 M12/M13/运维 解耦）。
     */
    private final ApplicationEventPublisher eventPublisher;

    public AuditArchiveService(
            AuditArchiveBatchRepository batchRepository,
            AuditArchiveStore archiveStore,
            AuditSettings settings,
            AuditEventPublisher auditPublisher,
            ApplicationEventPublisher eventPublisher) {
        this.batchRepository = batchRepository;
        this.archiveStore = archiveStore;
        this.settings = settings;
        this.auditPublisher = auditPublisher;
        this.eventPublisher = eventPublisher;
    }

    /**
     * 创建归档批次并立即导出。
     *
     * <p>校验顺序是刻意的——**先查可归档性，再动文件**：
     * 分区不存在或还没到归档期就直接拒绝，避免先导出一个不该导的分区再回滚。
     *
     * @param rawPartitionName 分区名（{@code audit_log_YYYY_MM}）
     * @param targetUri        归档目标（部署环境相关，由调用方给出）
     * @param confirmed        是否已二次确认
     * @param operator         操作人
     * @return 批次
     */
    public AuditArchiveBatch create(
            String rawPartitionName, String targetUri, boolean confirmed, String operator) {
        CommandSupport.requireConfirmed(confirmed, "创建归档批次");
        ArchivePartitionName partitionName = ArchivePartitionName.of(rawPartitionName);

        if (batchRepository.existsActiveByPartition(partitionName.value())) {
            throw new NexoraException(
                    AuditErrorCode.AUDIT_ARCHIVE_IN_PROGRESS,
                    "该分区已有进行中的归档批次，请等待其结束或失败后再试。分区："
                            + partitionName.value());
        }
        if (!archiveStore.partitionExists(partitionName)) {
            throw new NexoraException(
                    AuditErrorCode.AUDIT_ARCHIVE_PARTITION_MISSING,
                    "分区不存在，无需归档。分区：" + partitionName.value());
        }
        if (!AuditRetentionPolicy.isArchivable(
                partitionName.rangeEnd(), Instant.now(), settings.retentionOnlineDays())) {
            throw new NexoraException(
                    AuditErrorCode.AUDIT_ARCHIVE_NOT_ELIGIBLE,
                    "分区尚未超出在线保留期（"
                            + settings.retentionOnlineDays()
                            + " 天），不可归档。分区："
                            + partitionName.value());
        }

        AuditArchiveBatch batch =
                batchRepository.save(AuditArchiveBatch.pending(partitionName, targetUri, operator));

        AuditArchiveBatch exported;
        try {
            AuditArchiveStore.ArchiveFile file = archiveStore.exportPartition(partitionName, targetUri);
            // ⚠️⚠️ 这里**必须存目录（targetUri），不能存 `file.uri()`**（2026-10-23 实测修复）：
            //    `AuditArchiveStore` 的**两个方法签名都是 `(partitionName, targetUri)`** ——
            //    `targetUri` 的契约是**目录**，文件名由 store 按 `<目录>/<分区名>.csv` 派生。
            //    原先写 `file.uri()`（文件全路径，含 `.csv`）→ 覆盖了这一列；
            //    随后 `verify` 再拿它当**目录**去 `resolveFile(...)` →
            //    路径被拼两次（`.../audit_log_2026_09.csv/audit_log_2026_09.csv`）→
            //    **归档校验永远失败**（`AUDIT_ARCHIVE_EXPORT_FAILED`）。
            //
            //    ⚠️ 文件全路径仍然有用（响应里给运维看「文件在哪」），
            //    但它不该占用「归档目标」这一列 —— 一个列只有一种语义。
            exported =
                    batchRepository.save(
                            batch.exported(file.rowCount(), file.checksum(), targetUri, operator));
        } catch (NexoraException | DataAccessException | UncheckedIOException ex) {
            // 先把失败写进批次再抛出：管理员需要看到「这批失败了、原因是什么」，
            // 而不是一条孤零零的异常
            batchRepository.save(batch.failed(ex.getMessage(), operator));
            throw ex;
        }

        audit(
                "audit.archive.create",
                partitionName.value(),
                true,
                "创建归档批次，分区 "
                        + partitionName.value()
                        + "，行数 "
                        + exported.rowCount()
                        + "，目标 "
                        + targetUri);
        return exported;
    }

    /**
     * 校验归档文件（重新计算校验和并比对）。
     *
     * @param batchId  批次标识
     * @param operator 操作人
     * @return 校验后的批次
     */
    public AuditArchiveBatch verify(long batchId, String operator) {
        AuditArchiveBatch batch = requireBatch(batchId);
        // 先过状态机再做文件 I/O（与 detach / purge 同序）：
        // 若批次已处于 DETACHED / VERIFIED / PENDING / 终态，状态机拒绝不得改写批次为 FAILED，
        // 否则会掩盖「分区已摘除（DETACHED）」这一不可逆事实（BUG-01）。
        AuditArchiveBatch verifiedTarget = batch.verified(operator);
        AuditArchiveBatch verified;
        try {
            AuditArchiveStore.ArchiveFile file =
                    archiveStore.verifyFile(batch.partitionName(), batch.targetUri());
            if (!file.checksum().equals(batch.checksum())) {
                throw new NexoraException(
                        AuditErrorCode.AUDIT_ARCHIVE_STATE_INVALID,
                        "归档文件校验和不匹配，文件可能已损坏或被改动。批次："
                                + batchId
                                + " 期望："
                                + batch.checksum()
                                + " 实际："
                                + file.checksum());
            }
            verified = batchRepository.save(verifiedTarget);
        } catch (NexoraException | DataAccessException | UncheckedIOException ex) {
            batchRepository.save(batch.failed(ex.getMessage(), operator));
            throw ex;
        }
        audit("audit.archive.verify", batch.partitionName().value(), true, "校验归档批次 " + batchId);
        return verified;
    }

    /**
     * 分离分区（把数据从在线表移出，文件已归档）。
     *
     * @param batchId  批次标识
     * @param operator 操作人
     * @return 分离后的批次
     */
    public AuditArchiveBatch detach(long batchId, String operator) {
        AuditArchiveBatch batch = requireBatch(batchId);
        // 必须先过状态机再动 DDL：detach 会把分区从在线表摘掉（不可逆，直到重新 ATTACH）。
        // 若先执行 DDL，一个 PENDING / EXPORTED（未校验）的批次也能把分区摘走，
        // 然后才抛「状态不允许」——数据已经离开在线表，而管理员看到的只是一条错误。
        AuditArchiveBatch detached = batch.detached(operator);
        archiveStore.detach(batch.partitionName());
        AuditArchiveBatch saved = batchRepository.save(detached);
        audit(
                "audit.archive.detach",
                batch.partitionName().value(),
                true,
                "分离归档分区 " + batch.partitionName().value() + "，批次 " + batchId);
        publishCompleted(saved);
        return saved;
    }

    /**
     * 清除归档文件（保留期已过，最终删除）。
     *
     * <p>这是**唯一会真正删除审计数据的操作**，因此强制要求批次已到
     * {@code DETACHED}（由领域对象的状态机保证），且必须二次确认。
     *
     * @param batchId  批次标识
     * @param confirmed 是否已二次确认
     * @param operator 操作人
     * @return 清除后的批次
     */
    public AuditArchiveBatch purge(long batchId, boolean confirmed, String operator) {
        CommandSupport.requireConfirmed(confirmed, "清除归档文件");
        AuditArchiveBatch batch = requireBatch(batchId);
        // 同 detach：purge 是本模块唯一会真正删除审计数据的操作，
        // 必须先由状态机确认「已 detach（即已校验并导出）」，再 DROP TABLE
        AuditArchiveBatch purged = batch.purged(operator);
        archiveStore.drop(batch.partitionName());
        AuditArchiveBatch saved = batchRepository.save(purged);
        audit(
                "audit.archive.purge",
                batch.partitionName().value(),
                true,
                "清除归档分区 " + batch.partitionName().value() + "，批次 " + batchId);
        publishCompleted(saved);
        return saved;
    }

    /**
     * 发布「归档完成」事件（`06-event-contract.md` §4.3）。
     *
     * <p>⚠️ **本方法补的是一个从未被发布过的事件**：契约写明触发点是
     * 「归档批次到达 {@code DETACHED} 或 {@code PURGED}」、订阅方是 M12 / M13 / 运维，
     * 而实测（2026-10-25）该事件类**既无发布方、也无订阅方**。
     *
     * <p>**为什么归档完成要发事件**（契约原文）：归档是**唯一能删除审计的动作**，
     * 「哪个时间段的数据已经不在在线表里了」必须可被监控与通知 ——
     * 否则「查不到某个月的审计」会被当成系统故障，而实际是正常归档。
     *
     * @param batch 到达 {@code DETACHED} / {@code PURGED} 的批次
     */
    private void publishCompleted(AuditArchiveBatch batch) {
        // ⚠️ 用构造器（该 record 无静态工厂），字段顺序照 record 定义
        eventPublisher.publishEvent(new AuditArchiveCompletedEvent(
                batch.id(),
                batch.partitionName().value(),
                batch.rangeStart(),
                batch.rangeEnd(),
                batch.rowCount(),
                batch.status(),
                Instant.now()));
    }

    /**
     * 分页查询归档批次。
     *
     * @param page     页码
     * @param pageSize 每页条数
     * @return 分页结果
     */
    public PageSlice<AuditArchiveBatch> page(int page, int pageSize) {
        int effectivePage = page <= 0 ? 1 : page;
        int effectiveSize = pageSize <= 0 ? settings.defaultPageSize() : Math.min(pageSize, settings.maxPageSize());
        return batchRepository.page(effectivePage, effectiveSize);
    }

    /**
     * 查批次详情。
     *
     * @param batchId 批次标识
     * @return 批次
     * @throws NexoraException 批次不存在时
     */
    public AuditArchiveBatch detail(long batchId) {
        return requireBatch(batchId);
    }

    /**
     * 按标识取批次，不存在即抛。
     *
     * @param batchId 批次标识
     * @return 批次
     */
    private AuditArchiveBatch requireBatch(long batchId) {
        return batchRepository
                .findById(batchId)
                .orElseThrow(
                        () ->
                                new NexoraException(
                                        AuditErrorCode.AUDIT_ARCHIVE_NOT_FOUND,
                                        "归档批次不存在。标识：" + batchId));
    }

    /**
     * 发一条归档操作自身的审计。
     *
     * <p>归档是平台级运维动作，`TenantContext` 此时可能没有租户（运维在平台上下文操作），
     * 因此不强制租户存在——审计归类到平台级比丢掉这条记录好。
     *
     * @param action     动作
     * @param resourceId 资源标识（分区名）
     * @param highRisk   是否高危
     * @param detail     明细
     */
    private void audit(String action, String resourceId, boolean highRisk, String detail) {
        CommandSupport.audit(auditPublisher, RESOURCE_TYPE, action, resourceId, highRisk, detail);
    }

}

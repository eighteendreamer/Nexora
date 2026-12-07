package com.nexora.artifact.application;

import com.nexora.artifact.application.command.RegisterArtifactCommand;
import com.nexora.artifact.domain.ArtifactErrorCode;
import com.nexora.artifact.domain.model.Artifact;
import com.nexora.artifact.domain.model.ArtifactKind;
import com.nexora.artifact.domain.model.ArtifactRepository;
import com.nexora.artifact.domain.model.OciCoordinate;
import com.nexora.artifact.domain.repository.ArtifactRepositoryStore;
import com.nexora.artifact.domain.repository.ArtifactStore;
import com.nexora.artifact.infrastructure.ArtifactSettings;
import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 制品写操作（登记 / 删除 / 批量清理）。
 *
 * <h2>⚠️⚠️ 登记的四个前置动作顺序不能乱（{@code 04} §3.1）</h2>
 * <ol>
 *   <li>仓库存在 + <b>启用</b> + {@code kind} 一致；</li>
 *   <li>形状校验（版本 / sha256 / 大小 / fileType / 坐标 / 载荷双向）；</li>
 *   <li>{@code FILE}：{@code StorageFacade.requireIssued}（键是我们签发的吗）；</li>
 *   <li>{@code FILE}：{@code findSnapshot → isReady}（字节到了吗）。</li>
 * </ol>
 * <p>顺序的理由：形状错了就不该去打扰 M19（一次跨模块调用）；
 * 而「键不是我们签发的」与「字节还没到」是<b>两个不同的下一步</b>
 * （换键 vs 等上传），不能合成一个 400。
 *
 * <h2>⚠️⚠️ 删除<b>不删字节</b>（实现期修正，{@code 02} §3.5 已回写）</h2>
 * <p>设计稿写的是「① 软删记录 → ② 删存储对象」。实现时发现第二步<b>做不到</b>，
 * 三条独立理由：
 * <ol>
 *   <li>M19 的 {@code StorageFacade} 只有 {@code requireIssued} / {@code findSnapshot}，
 *       <b>没有删除方法</b>；而 M19 自己的删除端点要求 {@code objectId + version}
 *       （乐观锁），本模块只知道 {@code key}；</li>
 *   <li>若给门面加「按 key 删」，本模块的 {@code artifact:manage} 持有者就能删字节 ——
 *       <b>绕过 M19 的 {@code storage:delete}</b>（跨模块提权）；</li>
 *   <li>字节的生命周期属于 M19（它有自己的对象、状态与删除端点）。
 *       本模块<b>只拥有登记记录</b>（{@code 01} D211：字节不经过本模块）。</li>
 * </ol>
 * <p>因此：软删记录 + 审计 + <b>在响应里明说「字节还在」</b>（{@link PurgeResultView}）。
 * 这是「可接受的浪费」，而不是静默的缺陷。
 */
@Component("artifactCommandService")
public class ArtifactCommandService {

    private static final Logger log = LoggerFactory.getLogger(ArtifactCommandService.class);

    /**
     * 一次 {@code purge} 最多清多少条。
     *
     * <p>⚠️ 刻意<b>不</b>「一次删光」：单次请求删 10 万条会让事务/连接占满，
     * 且中途失败时用户无法判断删到哪了。分批发让「再点一次」成为自然的重试。
     */
    public static final int PURGE_BATCH_LIMIT = 200;

    private final ArtifactStore artifactStore;

    private final ArtifactRepositoryStore repositoryStore;

    private final ArtifactDependencyGateway gateway;

    private final ArtifactSettings settings;

    private final ArtifactWriteSupport writeSupport;

    private final ArtifactQueryService queryService;

    /**
     * 构造。
     *
     * @param artifactStore   制品仓储
     * @param repositoryStore 仓库仓储
     * @param gateway         M19 / M14 依赖收敛点
     * @param settings        配置读取（单文件上限）
     * @param writeSupport    写支持（审计）
     * @param queryService    读服务（复用「取未删制品或 404」—— 同一规则只留一个实现）
     */
    public ArtifactCommandService(
            ArtifactStore artifactStore,
            ArtifactRepositoryStore repositoryStore,
            ArtifactDependencyGateway gateway,
            ArtifactSettings settings,
            ArtifactWriteSupport writeSupport,
            ArtifactQueryService queryService) {
        this.artifactStore = artifactStore;
        this.repositoryStore = repositoryStore;
        this.gateway = gateway;
        this.settings = settings;
        this.writeSupport = writeSupport;
        this.queryService = queryService;
    }

    /**
     * 登记制品（201）。
     *
     * @param tenantId 租户
     * @param command  命令
     * @param now      时间
     * @return 视图
     * @throws NexoraException 缺确认（428）/ 仓库不存在（404）/ 停用（409）/
     *                         形状错（400）/ 键未签发（M19 的码）/ 字节未到（400）/
     *                         版本已存在（409）/ 来源 run 不存在（404）
     */
    @Transactional
    public ArtifactView register(long tenantId, RegisterArtifactCommand command, Instant now) {
        TenantContext.requireBusinessId(tenantId);
        CommandSupport.requireConfirmed(command.confirmed(), "登记制品");
        if (command.repositoryId() == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "必须指定制品仓库（repositoryId）");
        }
        // ── ① 仓库：存在 + 启用（kind 一致性在聚合里判 —— 那是「形状」不是「状态」）
        ArtifactRepository repository = repositoryStore
                .findById(tenantId, command.repositoryId())
                .orElseThrow(() -> new NexoraException(
                        ArtifactErrorCode.ARTIFACT_REPOSITORY_NOT_FOUND, "制品仓库不存在"));
        if (!repository.enabled()) {
            throw new NexoraException(
                    ArtifactErrorCode.ARTIFACT_REPOSITORY_DISABLED,
                    "仓库「" + repository.name().value() + "」已停用，不能再登记新制品");
        }

        // ── ② 形状 + 载荷（全部在聚合的构造器里 —— 单一实现）
        Artifact artifact = Artifact.register(
                repository,
                command.version(),
                ArtifactKind.parseOrNull(command.kind()),
                command.fileType(),
                command.storageKey(),
                command.sha256(),
                command.sizeBytes() == null ? 0L : command.sizeBytes(),
                buildOci(command),
                command.sourceRunId(),
                command.description(),
                settings.maxSizeBytes(tenantId),
                now);

        // ── ③④ 文件类：键是我们签发的 + 字节到齐了（顺序见类注释）
        if (artifact.kind().isFile()) {
            gateway.requireIssuedKey(tenantId, artifact.storageKey());
            gateway.requireBytesReady(tenantId, artifact.storageKey());
        }

        // ── ⑤ 来源构建的归属（⚠️ 只校验归属，不校验状态；M14 缺失 → 跳过 + WARN）
        if (!gateway.sourceRunAcceptable(tenantId, artifact.sourceRunId())) {
            throw new NexoraException(
                    ArtifactErrorCode.ARTIFACT_SOURCE_RUN_NOT_FOUND,
                    "来源构建不存在（sourceRunId=" + artifact.sourceRunId() + "）");
        }

        Artifact persisted = artifactStore.insert(artifact);
        writeSupport.audit(
                persisted.id(),
                ArtifactWriteSupport.ACTION_REGISTER,
                false,
                "登记制品「" + persisted.version().value() + "」到仓库「"
                        + repository.name().value() + "」（" + persisted.kind()
                        + (persisted.kind().isFile()
                                ? "，类型 " + persisted.fileType() + "，" + persisted.sizeBytes() + " 字节"
                                : "，坐标 " + persisted.oci().pullReference())
                        + "）");
        return ArtifactView.of(persisted, repository, now);
    }

    /**
     * 删除制品（软删记录）。
     *
     * <p>⚠️ <b>不删字节</b> —— 类注释给了三条理由。
     *
     * @param tenantId  租户
     * @param id        标识
     * @param confirmed 二次确认（缺 → 428）
     * @param now       时间
     * @return 删除后的视图（{@code status = DELETED}）
     * @throws NexoraException 缺确认（428）/ 不存在（404）/ 已删除（409）
     */
    @Transactional
    public ArtifactView delete(long tenantId, long id, Boolean confirmed, Instant now) {
        CommandSupport.requireConfirmed(confirmed, "删除制品");
        Artifact current = queryService.requireActive(tenantId, id);
        ArtifactRepository repository = repositoryStore
                .findById(tenantId, current.repositoryId())
                .orElse(null);
        // ⚠️ 条件更新：命中 0 行 = 已被别人删掉 → 409（不是 404 —— 记录确实存在过）
        if (!artifactStore.markDeleted(tenantId, id, now)) {
            throw new NexoraException(
                    ArtifactErrorCode.ARTIFACT_ALREADY_DELETED, "该制品已被删除");
        }
        writeSupport.audit(
                id,
                ArtifactWriteSupport.ACTION_DELETE,
                true,
                "删除制品「" + current.version().value() + "」"
                        + (repository == null ? "" : "（仓库「" + repository.name().value() + "」）")
                        + "；⚠️ 仅删登记记录，字节仍在对象存储里");
        return ArtifactView.of(current.softDelete(now), repository, now);
    }

    /**
     * 批量清理过期制品（⚠️ 不可逆）。
     *
     * <h2>⚠️ 本方法<b>刻意不加 {@code @Transactional}</b></h2>
     * <p>它要逐条提交：一条失败不该让已删的 9 条回滚
     * （{@code MEMORY.md} 2.24④：逐条提交的循环方法不加 {@code @Transactional}）。
     * 因此这里没有类级/方法级事务注解 —— 每条 {@code markDeleted} 是独立提交。
     *
     * @param tenantId     租户
     * @param repositoryId 仓库（可空 = 全部仓库）
     * @param confirmed    二次确认（缺 → 428）
     * @param now          时间
     * @return 结果（成功 / 失败条数）
     * @throws NexoraException 缺确认（428）/ 指定的仓库不存在（404）
     */
    public PurgeResultView purge(long tenantId, Long repositoryId, Boolean confirmed, Instant now) {
        CommandSupport.requireConfirmed(confirmed, "批量清理过期制品");
        List<ArtifactRepository> repositories = repositoryStore.findAll(tenantId);
        if (repositoryId != null) {
            ArtifactRepository target = repositories.stream()
                    .filter(repository -> repository.id().equals(repositoryId))
                    .findFirst()
                    .orElseThrow(() -> new NexoraException(
                            ArtifactErrorCode.ARTIFACT_REPOSITORY_NOT_FOUND, "制品仓库不存在"));
            repositories = List.of(target);
        }
        List<ArtifactStore.ExpiryWindow> windows = repositories.stream()
                .map(repository -> new ArtifactStore.ExpiryWindow(
                        repository.id(), repository.expiredBefore(now)))
                .toList();
        List<Artifact> candidates =
                artifactStore.findExpired(tenantId, repositoryId, windows, PURGE_BATCH_LIMIT);

        int purged = 0;
        List<Long> failed = new ArrayList<>();
        for (Artifact candidate : candidates) {
            try {
                if (artifactStore.markDeleted(tenantId, candidate.id(), now)) {
                    purged++;
                } else {
                    // 被并发删掉了 —— 不是失败（目标已达成），但也不计入 purged
                    log.debug("制品 {} 在清理过程中已被别处删除", candidate.id());
                }
            } catch (DataAccessException error) {
                // ⚠️ 只吞**数据访问**这一类（checkstyle 禁 catch RuntimeException，也是刻意收窄）：
                //    其余异常（空指针 / 编码错误）应当让整批失败并冒泡 —— 那是缺陷，
                //    不是「某一条删不掉」这种可容忍的部分失败。
                failed.add(candidate.id());
                log.warn("清理制品 {} 失败（继续处理其余）：{}", candidate.id(), error.getMessage());
            }
        }
        if (purged > 0 || !failed.isEmpty()) {
            writeSupport.audit(
                    repositoryId == null ? 0L : repositoryId,
                    ArtifactWriteSupport.ACTION_PURGE,
                    true,
                    "批量清理过期制品：成功 " + purged + " 条，失败 " + failed.size() + " 条"
                            + (failed.isEmpty() ? "" : "，失败 id " + failed)
                            + (repositoryId == null ? "（全部仓库）" : "（仓库 " + repositoryId + "）")
                            + "；⚠️ 仅删登记记录，字节仍在对象存储里");
        }
        return PurgeResultView.of(purged, failed.size());
    }

    /**
     * 拼 OCI 坐标（四段<b>全空</b>时返回 {@code null} —— 那是文件类制品）。
     *
     * <p>⚠️ 只要有一段非空就必须拼：让「少填一段」在 {@code OciCoordinate} 的构造器里
     * 报 400，而不是被悄悄当成「文件类制品没有坐标」。
     *
     * @param command 命令
     * @return 坐标或 {@code null}
     */
    private static OciCoordinate buildOci(RegisterArtifactCommand command) {
        boolean anyPresent = command.ociRegistry() != null
                || command.ociProject() != null
                || command.ociRepository() != null
                || command.ociTag() != null;
        if (!anyPresent) {
            return null;
        }
        return new OciCoordinate(
                command.ociRegistry(),
                command.ociProject(),
                command.ociRepository(),
                command.ociTag());
    }
}

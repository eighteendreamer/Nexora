package com.nexora.artifact.application;

import com.nexora.artifact.domain.ArtifactErrorCode;
import com.nexora.artifact.domain.model.Artifact;
import com.nexora.artifact.domain.model.ArtifactRepository;
import com.nexora.artifact.domain.repository.ArtifactRepositoryStore;
import com.nexora.artifact.domain.repository.ArtifactStore;
import com.nexora.artifact.infrastructure.ArtifactSettings;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.common.response.PageResult;
import com.nexora.storage.api.StorageObjectSnapshot;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 制品 / 仓库读操作（{@code 04} §2.1 端点 1、§2.2 端点 4 / 6 / 8 / 9 / 10、§2.4 端点 12）。
 *
 * <h2>⚠️⚠️ 过期窗口必须覆盖该租户的<b>全部</b>仓库</h2>
 * <p>{@link #windows} 由 {@code findAll} 生成，而<b>不是</b>由过滤条件里的
 * {@code repositoryId} 生成 —— 因为 {@code expired=false} 的过滤是
 * 「命中任意一个窗口」，漏掉一个仓库会把它的制品<b>全部排除</b>
 * （见 {@code ArtifactStoreImpl} 的类注释）。
 *
 * <h2>⚠️ 默认只看在用制品</h2>
 * <p>{@code status} 不传 → 只查 {@code AVAILABLE}（列表页不显示已删的）。
 * 这个默认值放在<b>服务层</b>而不是仓储：仓储只执行「给什么查什么」，
 * 否则「不传等于过滤」这条策略会藏进 SQL 层，读代码时看不见。
 */
@Component("artifactQueryService")
public class ArtifactQueryService {

    private final ArtifactStore artifactStore;

    private final ArtifactRepositoryStore repositoryStore;

    private final ArtifactSettings settings;

    private final ArtifactDependencyGateway gateway;

    private final ArtifactWriteSupport writeSupport;

    /**
     * 构造。
     *
     * @param artifactStore   制品仓储
     * @param repositoryStore 仓库仓储
     * @param settings        配置读取（分页上限）
     * @param gateway         M19 依赖（下载与核对）
     * @param writeSupport    写支持（下载审计 —— 它是读端点里<b>唯一</b>写审计的那个）
     */
    public ArtifactQueryService(
            ArtifactStore artifactStore,
            ArtifactRepositoryStore repositoryStore,
            ArtifactSettings settings,
            ArtifactDependencyGateway gateway,
            ArtifactWriteSupport writeSupport) {
        this.artifactStore = artifactStore;
        this.repositoryStore = repositoryStore;
        this.settings = settings;
        this.gateway = gateway;
        this.writeSupport = writeSupport;
    }

    /**
     * 仓库列表（端点 1 —— <b>不分页</b>，个位数）。
     *
     * @param tenantId 租户
     * @param now      当前时间（过期计数要现算）
     * @return 仓库列表（按名称排序）
     */
    @Transactional(readOnly = true)
    public List<RepositoryView> listRepositories(long tenantId, Instant now) {
        return repositoryStore.findAll(tenantId).stream()
                .map(repository -> RepositoryView.of(
                        repository,
                        artifactStore.countActive(tenantId, repository.id()),
                        artifactStore.countExpired(
                                tenantId, repository.id(), repository.expiredBefore(now))))
                .toList();
    }

    /**
     * 制品分页（端点 4）。
     *
     * @param tenantId 租户
     * @param filter   过滤（{@code status} 为空时由本方法补 {@code AVAILABLE}）
     * @param page     页码（从 1 开始）
     * @param pageSize 每页条数（⚠️ 超过配置上限 → <b>夹取</b>，不是 400）
     * @param now      当前时间
     * @return 分页结果
     */
    @Transactional(readOnly = true)
    public PageResult<ArtifactView> pageArtifacts(
            long tenantId,
            ArtifactStore.ArtifactFilter filter,
            int page,
            int pageSize,
            Instant now) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(1, pageSize), settings.pageMaxSize(tenantId));
        ArtifactStore.ArtifactFilter effective = filter.status() == null
                ? new ArtifactStore.ArtifactFilter(
                        filter.repositoryId(),
                        filter.kind(),
                        com.nexora.artifact.domain.model.ArtifactStatus.AVAILABLE,
                        filter.expired(),
                        filter.sourceRunId(),
                        filter.keyword())
                : filter;

        List<ArtifactStore.ExpiryWindow> windows = windows(tenantId, now);
        PageSlice<Artifact> slice = artifactStore.search(
                tenantId, effective, windows, (safePage - 1) * safeSize, safeSize);
        if (slice.items().isEmpty()) {
            return PageResult.of(List.of(), safePage, safeSize, slice.total());
        }
        List<ArtifactRepository> repositories = repositoryStore.findAll(tenantId);
        List<ArtifactView> records = slice.items().stream()
                .map(artifact -> ArtifactView.of(artifact, find(repositories, artifact.repositoryId()), now))
                .toList();
        return PageResult.of(records, safePage, safeSize, slice.total());
    }

    /**
     * 制品详情（端点 6）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @param now      当前时间
     * @return 视图
     * @throws NexoraException 不存在 / 已软删 / 跨租户（404）
     */
    @Transactional(readOnly = true)
    public ArtifactView detail(long tenantId, long id, Instant now) {
        Artifact artifact = requireActive(tenantId, id);
        return ArtifactView.of(artifact, repositoryOf(tenantId, artifact), now);
    }

    /**
     * 规范引用（端点 9 —— 只读拼装）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 视图
     * @throws NexoraException 不存在（404）
     */
    @Transactional(readOnly = true)
    public ReferenceView reference(long tenantId, long id) {
        Artifact artifact = requireActive(tenantId, id);
        return ReferenceView.of(id, ArtifactView.artifactRef(artifact));
    }

    /**
     * 签发下载跳转（端点 8）。
     *
     * <p>⚠️ 这是<b>读端点里唯一写审计的</b>：「谁要了哪个制品」是合规材料
     * （{@code 01} D210）。它不改任何状态，所以不需要二次确认
     * （{@code 04} §一：确认位放在「删除 / 清理」这类不可逆动作上）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @param now      当前时间
     * @return 视图
     * @throws NexoraException 不存在（404）/ M19 缺失（502，文件类制品）
     */
    @Transactional(readOnly = true)
    public DownloadView download(long tenantId, long id, Instant now) {
        Artifact artifact = requireActive(tenantId, id);
        if (!artifact.kind().isFile()) {
            writeSupport.audit(
                    id,
                    ArtifactWriteSupport.ACTION_DOWNLOAD_ISSUED,
                    false,
                    "签发下载跳转（OCI 坐标 " + artifact.oci().pullReference() + "）");
            return DownloadView.oci(artifact.oci().pullReference());
        }
        if (!gateway.storageAvailable()) {
            throw new NexoraException(
                    ArtifactErrorCode.ARTIFACT_STORAGE_UNAVAILABLE,
                    "取文件类制品的字节需要对象存储模块（平台缺少 Nexora_Storage，请联系平台管理员）");
        }
        writeSupport.audit(
                id,
                ArtifactWriteSupport.ACTION_DOWNLOAD_ISSUED,
                false,
                "签发下载跳转（文件类，键 " + artifact.storageKey() + "）");
        return DownloadView.file(artifact.storageKey());
    }

    /**
     * 重新核对字节是否还在（端点 10）。
     *
     * <p>⚠️ 存在的理由：对象可能被别处删掉（M19 的删除端点、运维手工清理），
     * 而本模块的记录<b>不会自动知道</b>。
     *
     * @param tenantId 租户
     * @param id       标识
     * @param now      当前时间
     * @return 视图
     * @throws NexoraException 不存在（404）/ M19 缺失（502，文件类制品）
     */
    @Transactional(readOnly = true)
    public VerifyView verify(long tenantId, long id, Instant now) {
        Artifact artifact = requireActive(tenantId, id);
        if (!artifact.kind().isFile()) {
            return VerifyView.ociUncheckable(id, now);
        }
        Optional<StorageObjectSnapshot> snapshot = gateway.snapshot(tenantId, artifact.storageKey());
        return VerifyView.file(
                id,
                artifact.storageKey(),
                snapshot.map(StorageObjectSnapshot::status).orElse(null),
                snapshot.map(StorageObjectSnapshot::isReady).orElse(false),
                now);
    }

    /**
     * 限额（端点 12）。
     *
     * @param tenantId 租户
     * @return 视图
     */
    public LimitsView limits(long tenantId) {
        return LimitsView.of(
                settings.maxSizeBytes(tenantId),
                settings.maxRetentionDays(tenantId),
                settings.pageMaxSize(tenantId));
    }

    /**
     * 该租户全部仓库的过期窗口（<b>必须全量</b> —— 见类注释）。
     *
     * @param tenantId 租户
     * @param now      当前时间
     * @return 窗口列表
     */
    @Transactional(readOnly = true)
    public List<ArtifactStore.ExpiryWindow> windows(long tenantId, Instant now) {
        return repositoryStore.findAll(tenantId).stream()
                .map(repository -> new ArtifactStore.ExpiryWindow(
                        repository.id(), repository.expiredBefore(now)))
                .toList();
    }

    /**
     * 取未删除的制品或 404。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 聚合
     * @throws NexoraException 不存在 / 已软删 / 跨租户（404）
     */
    @Transactional(readOnly = true)
    public Artifact requireActive(long tenantId, long id) {
        return artifactStore
                .findActiveById(tenantId, id)
                .orElseThrow(() -> new NexoraException(
                        ArtifactErrorCode.ARTIFACT_NOT_FOUND, "制品不存在"));
    }

    private ArtifactRepository repositoryOf(long tenantId, Artifact artifact) {
        return repositoryStore.findById(tenantId, artifact.repositoryId()).orElse(null);
    }

    private static ArtifactRepository find(List<ArtifactRepository> repositories, long id) {
        return repositories.stream()
                .filter(repository -> repository.id() == id)
                .findFirst()
                .orElse(null);
    }
}

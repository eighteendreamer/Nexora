package com.nexora.artifact;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.AbstractIntegrationTest;
import com.nexora.artifact.domain.ArtifactErrorCode;
import com.nexora.artifact.domain.model.Artifact;
import com.nexora.artifact.domain.model.ArtifactKind;
import com.nexora.artifact.domain.model.ArtifactRepository;
import com.nexora.artifact.domain.repository.ArtifactRepositoryStore;
import com.nexora.artifact.domain.repository.ArtifactStore;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/**
 * M16 持久化集成测试（{@code 09} §六 —— 真库往返）。
 *
 * <h2>⚠️ 这组用例验的是「库层 / SQL 真的挡住了 / 真的算对了」</h2>
 * <p>领域层已测过形状与过期派生；这里验<b>只有真库才暴露</b>的四件事：
 * <ol>
 *   <li><b>部分唯一索引</b>：软删后同版本可重发（H2 / 普通唯一索引做不到）；</li>
 *   <li><b>条件更新</b>：{@code markDeleted} 第二次命中 0 行（不是抛异常）；</li>
 *   <li><b>过期过滤的 SQL</b>：{@code (repository_id=X AND created_at < cutoff) OR …}
 *       真的按仓库各自的保留期算（这是本模块最复杂的一段查询）；</li>
 *   <li><b>乐观锁</b>：仓库 PATCH 的版本不匹配 → 0 行（不是 404）。</li>
 * </ol>
 */
@Transactional
class ArtifactRepositoryIntegrationTest extends AbstractIntegrationTest {

    private static final long TENANT = 9_160_001L;

    private static final Instant NOW = Instant.parse("2026-10-20T02:00:00Z");

    private static final String SHA256 =
            "9f2c4d1e8b7a6350f1e2d3c4b5a69788796a5b4c3d2e1f001122334455667788";

    @Autowired
    private ArtifactRepositoryStore repositoryStore;

    @Autowired
    private ArtifactStore artifactStore;

    @Test
    @DisplayName("仓库往返 + 重名 409（库层唯一索引，不是「先查再插」）")
    void 仓库往返与重名() {
        ArtifactRepository created = repositoryStore.insert(ArtifactRepository.create(
                TENANT, "releases-" + System.nanoTime(), ArtifactKind.FILE, 30, "主仓库", 3650, NOW));
        assertThat(created.id()).isNotNull();
        assertThat(created.version()).isZero();
        assertThat(created.enabled()).isTrue();

        ArtifactRepository loaded = repositoryStore.findById(TENANT, created.id()).orElseThrow();
        assertThat(loaded.name().value()).isEqualTo(created.name().value());
        assertThat(loaded.retentionDays()).isEqualTo(30);
        assertThat(loaded.kind()).isEqualTo(ArtifactKind.FILE);

        // ⚠️ 跨租户同名**先**测（唯一索引是 (tenant_id, name)）。
        //    顺序很重要：下面那条重名断言会让事务进入 aborted 状态（PG 25P02），
        //    之后同一事务里的任何语句都会失败（MEMORY 2.24⑥：一个用例最多一次数据库级失败）。
        ArtifactRepository other = repositoryStore.insert(ArtifactRepository.create(
                TENANT + 1, created.name().value(), ArtifactKind.FILE, 0, null, 3650, NOW));
        assertThat(other.id()).isNotNull();

        assertThatThrownBy(() -> repositoryStore.insert(ArtifactRepository.create(
                        TENANT, created.name().value(), ArtifactKind.FILE, 0, null, 3650, NOW)))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(ArtifactErrorCode.ARTIFACT_REPOSITORY_NAME_DUPLICATE));
    }

    @Test
    @DisplayName("⚠️ 仓库乐观锁：版本不匹配 → 0 行（空 Optional），不是 404")
    void 仓库乐观锁() {
        ArtifactRepository created = repositoryStore.insert(ArtifactRepository.create(
                TENANT, "lock-" + System.nanoTime(), ArtifactKind.FILE, 30, null, 3650, NOW));

        // 第一次：版本 0 → 1
        ArtifactRepository renamed = created.rename(created.name().value() + "-v2", NOW);
        ArtifactRepository updated = repositoryStore.updateWithVersion(renamed).orElseThrow();
        assertThat(updated.version()).isEqualTo(1L);

        // 第二次：仍用旧版本 0 → 必须落空（⚠️ 若实现只判「非空」，这里会返回成功）
        assertThat(repositoryStore.updateWithVersion(renamed)).isEmpty();
    }

    @Test
    @DisplayName("⚠️ 同仓库同版本重复 → 409（版本不可覆盖）")
    void 版本唯一() {
        ArtifactRepository repository = repositoryStore.insert(ArtifactRepository.create(
                TENANT, "ver-" + System.nanoTime(), ArtifactKind.FILE, 0, null, 3650, NOW));
        Artifact first = artifactStore.insert(fileArtifact(repository, "1.0.0", NOW));
        assertThat(first.id()).isNotNull();
        assertThat(first.status().name()).isEqualTo("AVAILABLE");

        // ⚠️ 本用例的**唯一**一次数据库级失败：之后事务已 aborted，不能再查库
        //    （MEMORY 2.24⑥ —— 所以「软删后重发」拆到下一个用例）
        assertThatThrownBy(() -> artifactStore.insert(fileArtifact(repository, "1.0.0", NOW)))
                .as("版本不可覆盖（01 D205）")
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(ArtifactErrorCode.ARTIFACT_VERSION_EXISTS));
    }

    @Test
    @DisplayName("⚠️⚠️ 软删后同版本<b>可以重发</b>（部分唯一索引的谓词 deleted_at IS NULL）")
    void 软删后版本号释放() {
        ArtifactRepository repository = repositoryStore.insert(ArtifactRepository.create(
                TENANT, "ver2-" + System.nanoTime(), ArtifactKind.FILE, 0, null, 3650, NOW));
        Artifact first = artifactStore.insert(fileArtifact(repository, "1.0.0", NOW));

        assertThat(artifactStore.markDeleted(TENANT, first.id(), NOW.plusSeconds(60))).isTrue();
        Artifact again = artifactStore.insert(fileArtifact(repository, "1.0.0", NOW.plusSeconds(120)));
        assertThat(again.id())
                .as("普通唯一索引会让软删的那行永久占住版本号 —— 用户会得到「版本已存在」却看不到它")
                .isNotEqualTo(first.id());
        assertThat(again.status().name()).isEqualTo("AVAILABLE");
    }

    @Test
    @DisplayName("⚠️ 条件更新：第二次删除命中 0 行（false，不是异常）")
    void 软删只生效一次() {
        ArtifactRepository repository = repositoryStore.insert(ArtifactRepository.create(
                TENANT, "del-" + System.nanoTime(), ArtifactKind.FILE, 0, null, 3650, NOW));
        Artifact artifact = artifactStore.insert(fileArtifact(repository, "2.0.0", NOW));

        assertThat(artifactStore.markDeleted(TENANT, artifact.id(), NOW.plusSeconds(1))).isTrue();
        assertThat(artifactStore.markDeleted(TENANT, artifact.id(), NOW.plusSeconds(2))).isFalse();

        // 已软删的制品在「未删除」查询里看不到（→ 调用方翻 404）
        assertThat(artifactStore.findActiveById(TENANT, artifact.id())).isEmpty();
        // 但仍按 status 查得到（列表页可以看已删除的）
        assertThat(artifactStore.search(
                        TENANT,
                        new ArtifactStore.ArtifactFilter(
                                repository.id(),
                                null,
                                com.nexora.artifact.domain.model.ArtifactStatus.DELETED,
                                null,
                                null,
                                null),
                        List.of(),
                        0,
                        10)
                .items())
                .extracting(Artifact::id)
                .containsExactly(artifact.id());
    }

    @Test
    @DisplayName("⚠️⚠️ 过期过滤按<b>各仓库自己的保留期</b>算（OR 条件，不是 JOIN）")
    void 过期过滤按仓库保留期() {
        ArtifactRepository shortLived = repositoryStore.insert(ArtifactRepository.create(
                TENANT, "short-" + System.nanoTime(), ArtifactKind.FILE, 10, null, 3650, NOW));
        ArtifactRepository forever = repositoryStore.insert(ArtifactRepository.create(
                TENANT, "forever-" + System.nanoTime(), ArtifactKind.FILE, 0, null, 3650, NOW));

        // 50 天前登记的：短保留（10 天）仓库里已过期；永久仓库里永不过期
        Instant old = NOW.minusSeconds(50 * 86400L);
        Artifact expiredOne = artifactStore.insert(fileArtifact(shortLived, "1.0.0", old));
        Artifact freshOne = artifactStore.insert(fileArtifact(shortLived, "1.0.1", NOW));
        Artifact permanentOne = artifactStore.insert(fileArtifact(forever, "1.0.0", old));

        List<ArtifactStore.ExpiryWindow> windows = List.of(
                new ArtifactStore.ExpiryWindow(shortLived.id(), shortLived.expiredBefore(NOW)),
                new ArtifactStore.ExpiryWindow(forever.id(), forever.expiredBefore(NOW)));

        // expired = true → 只有 shortLived 里那条老的
        assertThat(artifactStore.search(TENANT, filterExpired(shortLived.id(), Boolean.TRUE), windows, 0, 20)
                .items())
                .extracting(Artifact::id)
                .containsExactly(expiredOne.id());

        // expired = false → 短保留仓库里新的那条 + 永久仓库里那条
        assertThat(artifactStore.search(TENANT, filterExpired(shortLived.id(), Boolean.FALSE), windows, 0, 20)
                .items())
                .extracting(Artifact::id)
                .containsExactly(freshOne.id());

        // ⚠️ 关键：永久仓库（cutoff = null）在 expired=false 时**必须**被包含
        assertThat(artifactStore.search(TENANT, filterExpired(forever.id(), Boolean.FALSE), windows, 0, 20)
                .items())
                .extracting(Artifact::id)
                .containsExactly(permanentOne.id());
        assertThat(artifactStore.search(TENANT, filterExpired(forever.id(), Boolean.TRUE), windows, 0, 20)
                .items())
                .as("永久保留的仓库里不存在「过期」")
                .isEmpty();

        // 计数与候选（purge）
        assertThat(artifactStore.countExpired(TENANT, shortLived.id(), shortLived.expiredBefore(NOW)))
                .isEqualTo(1L);
        assertThat(artifactStore.countExpired(TENANT, forever.id(), forever.expiredBefore(NOW)))
                .as("⚠️ cutoff 为 null → 构造上恒为 0，不查库")
                .isZero();
        assertThat(artifactStore.findExpired(TENANT, shortLived.id(), windows, 10))
                .extracting(Artifact::id)
                .containsExactly(expiredOne.id());
        assertThat(artifactStore.findExpired(TENANT, null, windows, 10))
                .as("全部仓库的候选：只有那条老的")
                .extracting(Artifact::id)
                .containsExactly(expiredOne.id());
    }

    @Test
    @DisplayName("⚠️ 版本号模糊搜索大小写不敏感；不搜 storageKey")
    void 版本搜索() {
        ArtifactRepository repository = repositoryStore.insert(ArtifactRepository.create(
                TENANT, "q-" + System.nanoTime(), ArtifactKind.FILE, 0, null, 3650, NOW));
        artifactStore.insert(fileArtifact(repository, "1.2.3-BETA", NOW));

        assertThat(artifactStore.search(TENANT, filterKeyword(repository.id(), "beta"), List.of(), 0, 10)
                .items())
                .as("lower() 两边归一 —— 搜小写也要命中")
                .hasSize(1);
        assertThat(artifactStore.search(TENANT, filterKeyword(repository.id(), "BETA"), List.of(), 0, 10)
                .items())
                .hasSize(1);
        assertThat(artifactStore.search(TENANT, filterKeyword(repository.id(), "9.9"), List.of(), 0, 10)
                .items())
                .isEmpty();
    }

    @Test
    @DisplayName("⚠️ 制品往返：FILE 的载荷完整读回（含 sha256 / 大小 / 来源 run）")
    void 制品往返() {
        ArtifactRepository repository = repositoryStore.insert(ArtifactRepository.create(
                TENANT, "rt-" + System.nanoTime(), ArtifactKind.FILE, 0, null, 3650, NOW));
        Artifact created = artifactStore.insert(fileArtifact(repository, "3.0.0", NOW));

        Artifact loaded = artifactStore.findActiveById(TENANT, created.id()).orElseThrow();
        assertThat(loaded.version().value()).isEqualTo("3.0.0");
        assertThat(loaded.sha256().value()).isEqualTo(SHA256);
        assertThat(loaded.sizeBytes()).isEqualTo(1024L);
        assertThat(loaded.fileType().name()).isEqualTo("JAR");
        assertThat(loaded.storageKey()).isEqualTo("tenant-9/artifact/a.jar");
        assertThat(loaded.oci()).isNull();
        assertThat(loaded.sourceRunId()).isEqualTo(4242L);
    }

    private static Artifact fileArtifact(ArtifactRepository repository, String version, Instant createdAt) {
        return Artifact.register(
                repository,
                version,
                ArtifactKind.FILE,
                "JAR",
                "tenant-9/artifact/a.jar",
                SHA256,
                1024L,
                null,
                4242L,
                "集成测试",
                2_147_483_648L,
                createdAt);
    }

    private static ArtifactStore.ArtifactFilter filterExpired(Long repositoryId, Boolean expired) {
        return new ArtifactStore.ArtifactFilter(
                repositoryId,
                null,
                com.nexora.artifact.domain.model.ArtifactStatus.AVAILABLE,
                expired,
                null,
                null);
    }

    private static ArtifactStore.ArtifactFilter filterKeyword(Long repositoryId, String keyword) {
        return new ArtifactStore.ArtifactFilter(
                repositoryId,
                null,
                com.nexora.artifact.domain.model.ArtifactStatus.AVAILABLE,
                null,
                null,
                keyword);
    }
}

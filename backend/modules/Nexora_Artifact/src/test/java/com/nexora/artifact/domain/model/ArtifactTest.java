package com.nexora.artifact.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.artifact.domain.ArtifactErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@code Artifact} 聚合的六条不变式（{@code 02} §3.3）。
 *
 * <p>⚠️ 重点在<b>双向</b>的载荷一致性：只测「FILE 必须有 storageKey」会漏掉
 * 「OCI 不能有 storageKey」—— 后者才是留下「永远清不掉的孤立键」的那一半。
 */
@DisplayName("Artifact 聚合：载荷双向 / 版本 / 校验和 / 大小")
class ArtifactTest {

    @Test
    @DisplayName("FILE：合法载荷 → AVAILABLE，id 为空")
    void 文件类合法() {
        Artifact artifact = Artifact.register(
                ArtifactFixtures.fileRepository(30),
                "1.2.3",
                ArtifactKind.FILE,
                "JAR",
                "tenant-1/artifact/a.jar",
                ArtifactFixtures.SHA256,
                1024L,
                null,
                null,
                "订单服务",
                2_147_483_648L,
                ArtifactFixtures.NOW);

        assertThat(artifact.id()).isNull();
        assertThat(artifact.status()).isEqualTo(ArtifactStatus.AVAILABLE);
        assertThat(artifact.fileType()).isEqualTo(FileType.JAR);
        assertThat(artifact.storageKey()).isEqualTo("tenant-1/artifact/a.jar");
        assertThat(artifact.oci()).isNull();
        assertThat(artifact.tenantId()).isEqualTo(1L);
        assertThat(artifact.repositoryId()).isEqualTo(7L);
    }

    @Test
    @DisplayName("OCI：合法坐标 → fileType / storageKey 都为空")
    void 镜像类合法() {
        Artifact artifact = Artifact.register(
                ArtifactFixtures.ociRepository(),
                "1.2.3",
                ArtifactKind.OCI,
                null,
                null,
                ArtifactFixtures.SHA256,
                0L,
                ArtifactFixtures.coordinate(),
                null,
                null,
                2_147_483_648L,
                ArtifactFixtures.NOW);

        assertThat(artifact.fileType()).isNull();
        assertThat(artifact.storageKey()).isNull();
        assertThat(artifact.oci().pullReference()).isEqualTo("harbor.example.com/app/web:1.2.3");
    }

    @Test
    @DisplayName("⚠️⚠️ 类型必须与仓库一致 → 400 KIND_MISMATCH")
    void 类型与仓库不一致() {
        assertThatThrownBy(() -> Artifact.register(
                        ArtifactFixtures.fileRepository(30),
                        "1.0.0",
                        ArtifactKind.OCI,
                        null,
                        null,
                        ArtifactFixtures.SHA256,
                        0L,
                        ArtifactFixtures.coordinate(),
                        null,
                        null,
                        2_147_483_648L,
                        ArtifactFixtures.NOW))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(ArtifactErrorCode.ARTIFACT_KIND_MISMATCH));
    }

    @Test
    @DisplayName("⚠️ FILE 缺 storageKey → 400 STORAGE_KEY_REQUIRED")
    void 文件类缺存储键() {
        assertThatThrownBy(() -> Artifact.register(
                        ArtifactFixtures.fileRepository(30),
                        "1.0.0",
                        ArtifactKind.FILE,
                        "JAR",
                        "  ",
                        ArtifactFixtures.SHA256,
                        1L,
                        null,
                        null,
                        null,
                        2_147_483_648L,
                        ArtifactFixtures.NOW))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(ArtifactErrorCode.ARTIFACT_STORAGE_KEY_REQUIRED));
    }

    @Test
    @DisplayName("⚠️⚠️ 反向：FILE 带 OCI 坐标 → 400（否则留下永远清不掉的孤立字段）")
    void 文件类不得带坐标() {
        assertThatThrownBy(() -> Artifact.register(
                        ArtifactFixtures.fileRepository(30),
                        "1.0.0",
                        ArtifactKind.FILE,
                        "JAR",
                        "tenant-1/a.jar",
                        ArtifactFixtures.SHA256,
                        1L,
                        ArtifactFixtures.coordinate(),
                        null,
                        null,
                        2_147_483_648L,
                        ArtifactFixtures.NOW))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(ArtifactErrorCode.ARTIFACT_KIND_MISMATCH));
    }

    @Test
    @DisplayName("⚠️⚠️ 反向：OCI 带 storageKey → 400（那个键永远不会被清理）")
    void 镜像类不得带存储键() {
        assertThatThrownBy(() -> Artifact.register(
                        ArtifactFixtures.ociRepository(),
                        "1.0.0",
                        ArtifactKind.OCI,
                        null,
                        "tenant-1/a.jar",
                        ArtifactFixtures.SHA256,
                        0L,
                        ArtifactFixtures.coordinate(),
                        null,
                        null,
                        2_147_483_648L,
                        ArtifactFixtures.NOW))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(ArtifactErrorCode.ARTIFACT_KIND_MISMATCH));
    }

    @Test
    @DisplayName("OCI 缺坐标 → 400 OCI_COORDINATE_INVALID")
    void 镜像类缺坐标() {
        assertThatThrownBy(() -> Artifact.register(
                        ArtifactFixtures.ociRepository(),
                        "1.0.0",
                        ArtifactKind.OCI,
                        null,
                        null,
                        ArtifactFixtures.SHA256,
                        0L,
                        null,
                        null,
                        null,
                        2_147_483_648L,
                        ArtifactFixtures.NOW))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(ArtifactErrorCode.ARTIFACT_OCI_COORDINATE_INVALID));
    }

    @Test
    @DisplayName("版本号形状：空格 / 斜杠 / 超长 → 400 VERSION_INVALID")
    void 版本号形状() {
        for (String bad : new String[] {"1.0 0", "1/0", "v".repeat(65), ""}) {
            assertThatThrownBy(() -> Artifact.register(
                            ArtifactFixtures.fileRepository(30),
                            bad,
                            ArtifactKind.FILE,
                            "JAR",
                            "tenant-1/a.jar",
                            ArtifactFixtures.SHA256,
                            1L,
                            null,
                            null,
                            null,
                            2_147_483_648L,
                            ArtifactFixtures.NOW))
                    .as("版本号 %s 应被拒", bad)
                    .isInstanceOf(NexoraException.class)
                    .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                            .isEqualTo(ArtifactErrorCode.ARTIFACT_VERSION_INVALID));
        }
    }

    @Test
    @DisplayName("⚠️ 校验和：大写被<b>归一化</b>为小写（不是拒绝）")
    void 校验和大写归一化() {
        Artifact artifact = Artifact.register(
                ArtifactFixtures.fileRepository(30),
                "1.0.0",
                ArtifactKind.FILE,
                "JAR",
                "tenant-1/a.jar",
                ArtifactFixtures.SHA256.toUpperCase(java.util.Locale.ROOT),
                1L,
                null,
                null,
                null,
                2_147_483_648L,
                ArtifactFixtures.NOW);
        assertThat(artifact.sha256().value()).isEqualTo(ArtifactFixtures.SHA256);
    }

    @Test
    @DisplayName("校验和形状：63 位 / 非 hex → 400 CHECKSUM_INVALID")
    void 校验和形状() {
        for (String bad : new String[] {ArtifactFixtures.SHA256.substring(1), "z".repeat(64)}) {
            assertThatThrownBy(() -> Artifact.register(
                            ArtifactFixtures.fileRepository(30),
                            "1.0.0",
                            ArtifactKind.FILE,
                            "JAR",
                            "tenant-1/a.jar",
                            bad,
                            1L,
                            null,
                            null,
                            null,
                            2_147_483_648L,
                            ArtifactFixtures.NOW))
                    .isInstanceOf(NexoraException.class)
                    .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                            .isEqualTo(ArtifactErrorCode.ARTIFACT_CHECKSUM_INVALID));
        }
    }

    @Test
    @DisplayName("大小越界（配置上限 1 MiB）→ 400 SIZE_INVALID")
    void 大小越界() {
        assertThatThrownBy(() -> Artifact.register(
                        ArtifactFixtures.fileRepository(30),
                        "1.0.0",
                        ArtifactKind.FILE,
                        "JAR",
                        "tenant-1/a.jar",
                        ArtifactFixtures.SHA256,
                        1_048_577L,
                        null,
                        null,
                        null,
                        1_048_576L,
                        ArtifactFixtures.NOW))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(ArtifactErrorCode.ARTIFACT_SIZE_INVALID));
    }

    @Test
    @DisplayName("⚠️ 软删：AVAILABLE → DELETED，记 deletedAt；再删 → 409")
    void 软删只做一次() {
        Artifact artifact = Artifact.register(
                ArtifactFixtures.fileRepository(30),
                "1.0.0",
                ArtifactKind.FILE,
                "JAR",
                "tenant-1/a.jar",
                ArtifactFixtures.SHA256,
                1L,
                null,
                null,
                null,
                2_147_483_648L,
                ArtifactFixtures.NOW);

        Artifact deleted = artifact.softDelete(Instant.parse("2026-10-21T00:00:00Z"));
        assertThat(deleted.status()).isEqualTo(ArtifactStatus.DELETED);
        assertThat(deleted.deletedAt()).isEqualTo(Instant.parse("2026-10-21T00:00:00Z"));

        assertThatThrownBy(() -> deleted.softDelete(Instant.parse("2026-10-22T00:00:00Z")))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(ArtifactErrorCode.ARTIFACT_ALREADY_DELETED));
    }

    @Test
    @DisplayName("⚠️ 过期是<b>派生值</b>：保留 30 天 → 第 31 天过期，但状态仍是 AVAILABLE")
    void 过期不影响状态() {
        Artifact artifact = Artifact.register(
                ArtifactFixtures.fileRepository(30),
                "1.0.0",
                ArtifactKind.FILE,
                "JAR",
                "tenant-1/a.jar",
                ArtifactFixtures.SHA256,
                1L,
                null,
                null,
                null,
                2_147_483_648L,
                ArtifactFixtures.NOW);
        ArtifactRepository repository = ArtifactFixtures.fileRepository(30);

        assertThat(artifact.expired(repository, ArtifactFixtures.NOW.plusSeconds(29 * 86400L)))
                .isFalse();
        assertThat(artifact.expired(repository, ArtifactFixtures.NOW.plusSeconds(31 * 86400L)))
                .isTrue();
        assertThat(artifact.status()).isEqualTo(ArtifactStatus.AVAILABLE);
    }
}

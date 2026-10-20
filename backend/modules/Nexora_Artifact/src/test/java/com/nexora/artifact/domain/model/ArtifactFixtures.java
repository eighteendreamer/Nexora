package com.nexora.artifact.domain.model;

import java.time.Instant;

/**
 * 测试夹具（{@code 09} 的用例共用）。
 *
 * <p>⚠️ 集中在一处：形状（sha256 的 64 位、版本号、坐标）在多处断言里重复出现，
 * 各写一份会让「改一个样例值就要改 10 个测试」。
 */
public final class ArtifactFixtures {

    /** 固定时间（不依赖 {@code Instant.now()} —— 否则「过期」的断言会随运行时刻漂移）。 */
    public static final Instant NOW = Instant.parse("2026-10-20T00:00:00Z");

    /** 一个合法的 sha256（64 位小写 hex）。 */
    public static final String SHA256 = "9f2c4d1e8b7a6350f1e2d3c4b5a69788796a5b4c3d2e1f001122334455667788";

    private ArtifactFixtures() {
    }

    /**
     * 一个 FILE 仓库。
     *
     * @param retentionDays 保留天数
     * @return 仓库（id = 7）
     */
    public static ArtifactRepository fileRepository(int retentionDays) {
        return ArtifactRepository.restore(
                7L, 1L, "releases", ArtifactKind.FILE, retentionDays, "主仓库", true, 3L, NOW, NOW);
    }

    /**
     * 一个 OCI 仓库。
     *
     * @return 仓库（id = 8）
     */
    public static ArtifactRepository ociRepository() {
        return ArtifactRepository.restore(
                8L, 1L, "images", ArtifactKind.OCI, 30, null, true, 0L, NOW, NOW);
    }

    /**
     * 合法的 OCI 坐标。
     *
     * @return 坐标
     */
    public static OciCoordinate coordinate() {
        return new OciCoordinate("harbor.example.com", "app", "web", "1.2.3");
    }
}

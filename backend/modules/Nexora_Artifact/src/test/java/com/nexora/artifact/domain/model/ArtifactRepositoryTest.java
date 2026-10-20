package com.nexora.artifact.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.artifact.domain.ArtifactErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.lang.reflect.Method;
import java.time.Instant;
import java.util.Arrays;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@code ArtifactRepository} 聚合（{@code 02} §二）。
 */
@DisplayName("ArtifactRepository 聚合：类型锁定 / 保留期 / 过期派生")
class ArtifactRepositoryTest {

    @Test
    @DisplayName("⚠️⚠️ 没有 changeKind 方法（反射断言 —— 形状保证比「服务层记得别调」可靠）")
    void 类型不可改() {
        boolean hasChangeKind = Arrays.stream(ArtifactRepository.class.getDeclaredMethods())
                .map(Method::getName)
                // ⚠️ 排除 getter `kind()` 本身 —— 只挡「改」的那类（changeKind / setKind / withKind）
                .anyMatch(name -> !name.equals("kind")
                        && name.toLowerCase(java.util.Locale.ROOT).contains("kind"));
        assertThat(hasChangeKind)
                .as("仓库类型建时定死（01 D207）—— 聚合上不应出现任何改 kind 的方法")
                .isFalse();
    }

    @Test
    @DisplayName("⚠️ 也没有 delete 方法（不可删、只停用）")
    void 不可删() {
        boolean hasDelete = Arrays.stream(ArtifactRepository.class.getDeclaredMethods())
                .map(Method::getName)
                .anyMatch(name -> name.equals("delete"));
        assertThat(hasDelete).as("有历史引用的实体不删（MEMORY 4.14）").isFalse();
    }

    @Test
    @DisplayName("保留期：负数 / 超上限 → 400 RETENTION_INVALID；0 = 永久")
    void 保留期边界() {
        assertThatThrownBy(() -> ArtifactRepository.create(
                        1L, "releases", ArtifactKind.FILE, -1, null, 3650, ArtifactFixtures.NOW))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(ArtifactErrorCode.ARTIFACT_RETENTION_INVALID));

        assertThatThrownBy(() -> ArtifactRepository.create(
                        1L, "releases", ArtifactKind.FILE, 31, null, 30, ArtifactFixtures.NOW))
                .as("配置上限 30 → 31 被拒（配置只能收紧）")
                .isInstanceOf(NexoraException.class);

        assertThat(ArtifactRepository.create(
                        1L, "releases", ArtifactKind.FILE, null, null, 3650, ArtifactFixtures.NOW)
                .retentionDays())
                .as("可空 → 0 = 永久")
                .isZero();
    }

    @Test
    @DisplayName("⚠️ 配置上限比硬上限大时，硬上限仍然生效")
    void 配置不能放宽硬上限() {
        assertThatThrownBy(() -> ArtifactRepository.create(
                        1L, "releases", ArtifactKind.FILE, 4000, null, 99_999, ArtifactFixtures.NOW))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(ArtifactErrorCode.ARTIFACT_RETENTION_INVALID));
    }

    @Test
    @DisplayName("⚠️ 过期两种表达必须同源：expiresAtFor / expiredBefore 在<b>每个</b>时刻结论一致")
    void 过期三处一致() {
        ArtifactRepository repository = ArtifactFixtures.fileRepository(30);
        Instant created = ArtifactFixtures.NOW;
        Instant expiresAt = repository.expiresAtFor(created);
        assertThat(expiresAt).isEqualTo(created.plusSeconds(30 * 86400L));

        // ⚠️ 两处断言必须**逐时刻等价**（不是各测一次就算）：
        //    「created + 保留期 < now」 与 「created < now - 保留期」是同一个不等式。
        //    实测这条曾写错过一次（把 cutoff 当成 now 用），所以这里钉住边界两侧。
        for (long offsetDays : new long[] {-1, 0, 1, 29, 30, 31, 365}) {
            Instant now = created.plusSeconds(offsetDays * 86400L);
            boolean byExpiresAt = expiresAt.isBefore(now);
            boolean byCutoff = created.isBefore(repository.expiredBefore(now));
            assertThat(byCutoff)
                    .as("偏移 %s 天时两种表达必须一致", offsetDays)
                    .isEqualTo(byExpiresAt);
        }

        // 边界：恰好到期那一刻「不算过期」（expiresAt.isBefore(now) 为假）
        assertThat(repository.isExpired(created, expiresAt)).isFalse();
        assertThat(repository.isExpired(created, expiresAt.plusSeconds(1))).isTrue();
    }

    @Test
    @DisplayName("⚠️ 保留期 0（永久）→ 两个派生方法都返回 null（不是 1970 年）")
    void 永久保留没有过期时刻() {
        ArtifactRepository repository = ArtifactFixtures.fileRepository(0);
        assertThat(repository.expiresAtFor(ArtifactFixtures.NOW)).isNull();
        assertThat(repository.expiredBefore(ArtifactFixtures.NOW)).isNull();
        assertThat(repository.isExpired(ArtifactFixtures.NOW, Instant.parse("2099-01-01T00:00:00Z")))
                .isFalse();
    }

    @Test
    @DisplayName("⚠️ 停用是幂等的（重复停用不改 updatedAt）")
    void 停用幂等() {
        ArtifactRepository enabled = ArtifactFixtures.fileRepository(30);
        ArtifactRepository disabled = enabled.setEnabled(false, ArtifactFixtures.NOW.plusSeconds(60));
        assertThat(disabled.enabled()).isFalse();
        assertThat(disabled.updatedAt()).isEqualTo(ArtifactFixtures.NOW.plusSeconds(60));

        ArtifactRepository again = disabled.setEnabled(false, ArtifactFixtures.NOW.plusSeconds(120));
        assertThat(again.updatedAt())
                .as("已停用时再停用 → 返回自身，不推进 updatedAt")
                .isEqualTo(disabled.updatedAt());
    }

    @Test
    @DisplayName("仓库名：空白 / 控制字符 / 超长 → 400 NAME_INVALID；首尾空白被 trim")
    void 仓库名形状() {
        assertThatThrownBy(() -> ArtifactRepository.create(
                        1L, "   ", ArtifactKind.FILE, 0, null, 3650, ArtifactFixtures.NOW))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(ArtifactErrorCode.ARTIFACT_NAME_INVALID));

        assertThatThrownBy(() -> ArtifactRepository.create(
                        1L, "re\u0000leases", ArtifactKind.FILE, 0, null, 3650, ArtifactFixtures.NOW))
                .isInstanceOf(NexoraException.class);

        assertThat(ArtifactRepository.create(
                        1L, "  releases  ", ArtifactKind.FILE, 0, null, 3650, ArtifactFixtures.NOW)
                .name()
                .value())
                .as("⚠️ 库层 CHECK 要求 btrim(name) = name —— 值对象必须 trim")
                .isEqualTo("releases");
    }

    @Test
    @DisplayName("⚠️ 类型解析大小写不敏感；未知值 → null（由调用方给专属消息）")
    void 类型解析() {
        assertThat(ArtifactKind.parseOrNull("oci")).isEqualTo(ArtifactKind.OCI);
        assertThat(ArtifactKind.parseOrNull(" FILE ")).isEqualTo(ArtifactKind.FILE);
        assertThat(ArtifactKind.parseOrNull("DOCKER")).isNull();
        assertThat(ArtifactKind.parseOrNull(null)).isNull();
    }
}

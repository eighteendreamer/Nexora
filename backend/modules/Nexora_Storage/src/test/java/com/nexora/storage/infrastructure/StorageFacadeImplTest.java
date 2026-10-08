package com.nexora.storage.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.storage.api.StorageObjectSnapshot;
import com.nexora.storage.domain.StorageErrorCode;
import com.nexora.storage.domain.model.ObjectEtag;
import com.nexora.storage.domain.model.ObjectKey;
import com.nexora.storage.domain.model.ObjectSize;
import com.nexora.storage.domain.model.StorageObject;
import com.nexora.storage.domain.model.StorageStatus;
import com.nexora.storage.domain.repository.StorageObjectRepository;
import com.nexora.storage.domain.service.ObjectKeyPolicy;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * 门面的单元测试（{@code 09-test-plan.md} §4.2 用例 68–70）。
 *
 * <p>⚠️ <strong>本门面存在的全部理由是「把认可权也收回来」</strong>
 * （{@code 01-module-design} D3）—— 因此本测试的重点是
 * <strong>四种失败各自给出哪一个错误码</strong>：
 * 它们是 M07/M08/M09 唯一能依靠的东西。
 */
@ExtendWith(MockitoExtension.class)
class StorageFacadeImplTest {

    private static final long TENANT = 9_920_001L;
    private static final Instant AT = Instant.parse("2026-10-08T05:00:00Z");

    @Mock
    private StorageObjectRepository repository;

    @InjectMocks
    private StorageFacadeImpl facade;

    private static ObjectKey keyOf(long tenantId) {
        return ObjectKeyPolicy.issue(tenantId, AT);
    }

    private static StorageObject objectOf(long tenantId, StorageStatus status) {
        return StorageObject.restore(
                1L, tenantId, keyOf(tenantId), status,
                new ObjectSize(1024L),
                status == StorageStatus.READY ? new ObjectSize(2048L) : null,
                null,
                status == StorageStatus.READY ? new ObjectEtag("\"abc123\"") : null,
                null, "it", AT,
                status == StorageStatus.READY ? AT.plusSeconds(5) : null,
                status == StorageStatus.DELETED ? AT.plusSeconds(60) : null,
                null, 0L);
    }

    @Nested
    @DisplayName("requireIssued（把认可权收回来的那一半）")
    class RequireIssued {

        @Test
        @DisplayName("① 本租户找到且未删除 → 通过")
        void 通过() {
            ObjectKey key = keyOf(TENANT);
            when(repository.findByKey(TENANT, key))
                    .thenReturn(Optional.of(objectOf(TENANT, StorageStatus.PENDING)));

            facade.requireIssued(key.value(), TENANT);
        }

        @Test
        @DisplayName("② ⚠️ 已删除 → 抛 STORAGE_OBJECT_DELETED（不是「通过」）")
        void 已删除被拒() {
            ObjectKey key = keyOf(TENANT);
            when(repository.findByKey(TENANT, key))
                    .thenReturn(Optional.of(objectOf(TENANT, StorageStatus.DELETED)));

            assertThatThrownBy(() -> facade.requireIssued(key.value(), TENANT))
                    .isInstanceOf(NexoraException.class)
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(StorageErrorCode.STORAGE_OBJECT_DELETED);
        }

        @Test
        @DisplayName("③ ⚠️⚠️ 存在但属于【别的租户】→ 抛 404（**不是 403** —— 403 会外泄「键存在」）")
        void 跨租户返回404() {
            ObjectKey otherTenantKey = keyOf(9_920_002L);
            when(repository.findByKey(TENANT, otherTenantKey)).thenReturn(Optional.empty());
            when(repository.existsByKey(otherTenantKey)).thenReturn(true);

            assertThatThrownBy(() -> facade.requireIssued(otherTenantKey.value(), TENANT))
                    .isInstanceOf(NexoraException.class)
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(StorageErrorCode.STORAGE_OBJECT_NOT_FOUND);

            // ⚠️ 且必须是 404 —— 断言 HTTP 状态，而不只是错误码
            assertThat(StorageErrorCode.STORAGE_OBJECT_NOT_FOUND.httpStatus().value()).isEqualTo(404);
        }

        @Test
        @DisplayName("④ 压根没签发过 → 抛 400 STORAGE_KEY_NOT_ISSUED")
        void 未签发返回400() {
            ObjectKey never = keyOf(TENANT);
            when(repository.findByKey(TENANT, never)).thenReturn(Optional.empty());
            when(repository.existsByKey(never)).thenReturn(false);

            assertThatThrownBy(() -> facade.requireIssued(never.value(), TENANT))
                    .isInstanceOf(NexoraException.class)
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(StorageErrorCode.STORAGE_KEY_NOT_ISSUED);

            assertThat(StorageErrorCode.STORAGE_KEY_NOT_ISSUED.httpStatus().value()).isEqualTo(400);
        }

        @Test
        @DisplayName("⑤ ⚠️ 键形状非法 → 抛 STORAGE_KEY_INVALID，且**不查库**")
        void 形状非法不查库() {
            assertThatThrownBy(() -> facade.requireIssued("not-a-valid-key", TENANT))
                    .isInstanceOf(NexoraException.class)
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(StorageErrorCode.STORAGE_KEY_INVALID);

            // 形状不过关时不该白查一次库
            org.mockito.Mockito.verify(repository, org.mockito.Mockito.never())
                    .findByKey(anyLong(), any());
        }
    }

    @Nested
    @DisplayName("findSnapshot")
    class FindSnapshot {

        @Test
        @DisplayName("存在 → 返回快照，isReady 正确")
        void 存在() {
            ObjectKey key = keyOf(TENANT);
            when(repository.findByKey(TENANT, key))
                    .thenReturn(Optional.of(objectOf(TENANT, StorageStatus.READY)));

            StorageObjectSnapshot snapshot = facade.findSnapshot(TENANT, key.value()).orElseThrow();

            assertThat(snapshot.isReady()).isTrue();
            assertThat(snapshot.size()).isEqualTo(2048L);
            assertThat(snapshot.etag()).isEqualTo("\"abc123\"");
            assertThat(snapshot.status()).isEqualTo("READY");
        }

        @Test
        @DisplayName("未核实 → isReady 为 false")
        void 未核实() {
            ObjectKey key = keyOf(TENANT);
            when(repository.findByKey(TENANT, key))
                    .thenReturn(Optional.of(objectOf(TENANT, StorageStatus.PENDING)));

            assertThat(facade.findSnapshot(TENANT, key.value()).orElseThrow().isReady()).isFalse();
        }

        @Test
        @DisplayName("不存在 → 空")
        void 不存在() {
            ObjectKey key = keyOf(TENANT);
            when(repository.findByKey(TENANT, key)).thenReturn(Optional.empty());

            assertThat(facade.findSnapshot(TENANT, key.value())).isEmpty();
        }

        @Test
        @DisplayName("⚠️ 快照的分量【恰好】是那 7 个 —— 不得含预签名 URL")
        void 快照分量恰好七个() {
            List<String> components =
                    Arrays.stream(StorageObjectSnapshot.class.getRecordComponents())
                            .map(java.lang.reflect.RecordComponent::getName)
                            .sorted()
                            .toList();

            assertThat(components)
                    .as("⚠️ 加一个 url 字段就是把凭据交给所有消费方（01-module-design D8）")
                    .containsExactly(
                            "contentType", "etag", "expiresAt", "key", "size", "status", "verifiedAt");
        }
    }
}

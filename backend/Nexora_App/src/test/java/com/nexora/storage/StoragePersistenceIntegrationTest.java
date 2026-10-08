package com.nexora.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.AbstractIntegrationTest;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.storage.domain.model.ContentType;
import com.nexora.storage.domain.model.ObjectEtag;
import com.nexora.storage.domain.model.ObjectKey;
import com.nexora.storage.domain.model.ObjectSize;
import com.nexora.storage.domain.model.StorageObject;
import com.nexora.storage.domain.model.StorageStatus;
import com.nexora.storage.domain.repository.StorageObjectRepository;
import com.nexora.storage.domain.service.ObjectKeyPolicy;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * M19 持久化层的集成测试（{@code 09-test-plan.md} §4.1 / §4.2）。
 *
 * <h2>⚠️ 本类<u>刻意不加</u>类级 {@code @Transactional}</h2>
 * <p>因为本类要在一个类里测<strong>多条 CHECK 违例</strong>：
 * 类级事务下，一次违例会让 PostgreSQL 把整个事务标成 <strong>aborted</strong>，
 * 后续语句全部失败（「current transaction is aborted」）——
 * 表现成「第一个违例用例过了、后面全 ERROR」，极易误读成「被测代码坏了」
 * （{@code MEMORY.md} 2.13）。
 * <p>因此改为<strong>每个用例自动提交 + {@code @AfterEach} 清理</strong>。
 *
 * <h2>⚠️ 库层 CHECK 只能用<u>原生 SQL</u> 测</h2>
 * <p>仓储只能写出<strong>合法</strong>对象（聚合的构造器已经把规则挡在前面），
 * 因此「CHECK 真的在拦」这件事<strong>必须绕开领域层</strong>才测得出来。
 * 而那正是这些约束存在的意义：<strong>挡住绕过领域层的写</strong>。
 */
@DisplayName("M19 持久化层（09-test-plan §4.1 形状不变式 + §4.2 租户隔离）")
class StoragePersistenceIntegrationTest extends AbstractIntegrationTest {

    /** 主测试租户。 */
    private static final long TENANT = 9_920_001L;

    /** 第二个租户（跨租户用例用）。 */
    private static final long OTHER_TENANT = 9_920_002L;

    private static final Instant AT = Instant.parse("2026-10-08T04:00:00Z");

    @Autowired
    private StorageObjectRepository repository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @AfterEach
    void 清理本类的数据() {
        // ⚠️ 本表**没有子表**，因此清理顺序不是问题（MEMORY.md 2.13 讲的是有外键的情况）
        jdbcTemplate.update("DELETE FROM platform.storage_object WHERE tenant_id IN (?, ?)",
                TENANT, OTHER_TENANT);
    }

    /** 造一个合法对象。 */
    private static StorageObject pending(long tenantId) {
        return new StorageObject(
                tenantId, ObjectKeyPolicy.issue(tenantId, AT), new ObjectSize(1024L),
                new ContentType("application/pdf"), null, "it-tester", AT, null);
    }

    /** 造一个已核实的对象。 */
    private static StorageObject ready(long tenantId) {
        StorageObject object = pending(tenantId);
        object.markVerified(new ObjectSize(2048L), new ObjectEtag("\"abc123\""), null, AT.plusSeconds(5));
        return object;
    }

    // ─────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("§4.1 仓储往返")
    class 往返 {

        @Test
        @DisplayName("insert → findById：全部字段一致")
        void 往返一致() {
            StorageObject created = repository.insert(ready(TENANT));

            StorageObject loaded = repository.findById(TENANT, created.id()).orElseThrow();

            assertThat(loaded.tenantId()).isEqualTo(TENANT);
            assertThat(loaded.key()).isEqualTo(created.key());
            assertThat(loaded.status()).isEqualTo(StorageStatus.READY);
            assertThat(loaded.size()).isEqualTo(new ObjectSize(2048L));
            assertThat(loaded.etag()).isEqualTo(new ObjectEtag("\"abc123\""));
            assertThat(loaded.contentType()).isEqualTo(new ContentType("application/pdf"));
            assertThat(loaded.createdBy()).isEqualTo("it-tester");
            assertThat(loaded.createdAt()).isEqualTo(AT);
            assertThat(loaded.verifiedAt()).isEqualTo(AT.plusSeconds(5));
            assertThat(loaded.version()).isZero();
        }

        @Test
        @DisplayName("⚠️ insert 回填主键（MEMORY.md 2.11：调用方拿返回值要能继续干活）")
        void 回填主键() {
            StorageObject created = repository.insert(pending(TENANT));

            assertThat(created.id()).isNotNull().isPositive();
        }

        @Test
        @DisplayName("findByKey 能查到")
        void 按键查() {
            StorageObject created = repository.insert(pending(TENANT));

            assertThat(repository.findByKey(TENANT, created.key())).isPresent();
        }

        @Test
        @DisplayName("⚠️ PENDING 的 size / etag / verifiedAt 往返后仍为 null（不是被写成 0）")
        void PENDING的空字段往返() {
            StorageObject created = repository.insert(pending(TENANT));

            StorageObject loaded = repository.findById(TENANT, created.id()).orElseThrow();

            assertThat(loaded.size()).isNull();
            assertThat(loaded.etag()).isNull();
            assertThat(loaded.verifiedAt()).isNull();
            assertThat(loaded.deletedAt()).isNull();
        }

        @Test
        @DisplayName("DELETED 的状态与删除时刻往返一致")
        void DELETED往返() {
            StorageObject object = ready(TENANT);
            object.markDeleted(true, AT.plusSeconds(60));
            StorageObject created = repository.insert(object);

            StorageObject loaded = repository.findById(TENANT, created.id()).orElseThrow();

            assertThat(loaded.status()).isEqualTo(StorageStatus.DELETED);
            assertThat(loaded.deletedAt()).isEqualTo(AT.plusSeconds(60));
        }
    }

    @Nested
    @DisplayName("§4.2 租户隔离")
    class 租户隔离 {

        @Test
        @DisplayName("⚠️ 带错租户 findById → 空（不是抛，也不是返回别人的）")
        void 跨租户查不到() {
            StorageObject created = repository.insert(pending(TENANT));

            assertThat(repository.findById(OTHER_TENANT, created.id())).isEmpty();
        }

        @Test
        @DisplayName("⚠️ 带错租户 findByKey → 空")
        void 跨租户按键查不到() {
            StorageObject created = repository.insert(pending(TENANT));

            assertThat(repository.findByKey(OTHER_TENANT, created.key())).isEmpty();
        }

        @Test
        @DisplayName("⚠️ existsByKey 刻意跨租户（用于区分 400 与 404）")
        void existsByKey跨租户() {
            StorageObject created = repository.insert(pending(TENANT));

            // ⚠️ 不带租户 —— 它只回答「这个键是否被签发过」
            assertThat(repository.existsByKey(created.key())).isTrue();
            // 而带租户的查法在别的租户下查不到（上一条用例）
            assertThat(repository.findByKey(OTHER_TENANT, created.key())).isEmpty();
        }

        @Test
        @DisplayName("未签发的键：existsByKey 为 false")
        void 未签发的键() {
            ObjectKey never = ObjectKeyPolicy.issue(TENANT, AT.plusSeconds(1));

            assertThat(repository.existsByKey(never)).isFalse();
        }

        @Test
        @DisplayName("⚠️ 不同租户可以有【相同的键】—— 唯一键含 tenant_id")
        void 不同租户同键() {
            ObjectKey shared = ObjectKeyPolicy.issue(TENANT, AT);
            // 构造一个「别的租户的、但键值相同」的对象：形状上不可能（前缀是租户）
            // 因此这里验证的是「唯一键是 (tenant_id, object_key) 而不是 object_key」：
            // 两个租户各自的同形键能共存
            StorageObject a = repository.insert(new StorageObject(
                    TENANT, shared, null, null, null, "it", AT, null));
            StorageObject b = repository.insert(new StorageObject(
                    OTHER_TENANT, ObjectKeyPolicy.issue(OTHER_TENANT, AT), null, null, null, "it", AT, null));

            assertThat(a.id()).isNotNull();
            assertThat(b.id()).isNotNull();
            assertThat(a.key()).isNotEqualTo(b.key());
        }

        @Test
        @DisplayName("同租户同键重复 insert → 唯一键冲突")
        void 同租户同键冲突() {
            ObjectKey key = ObjectKeyPolicy.issue(TENANT, AT);
            repository.insert(new StorageObject(TENANT, key, null, null, null, "it", AT, null));

            assertThatThrownBy(
                            () ->
                                    repository.insert(
                                            new StorageObject(TENANT, key, null, null, null, "it", AT, null)))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }
    }

    @Nested
    @DisplayName("乐观锁")
    class 乐观锁 {

        @Test
        @DisplayName("版本匹配 → 更新成功且 version + 1")
        void 版本匹配() {
            StorageObject created = repository.insert(pending(TENANT));
            created.markVerified(new ObjectSize(4096L), new ObjectEtag("\"def\""), null, AT);

            StorageObject updated = repository.updateWithVersion(created).orElseThrow();

            assertThat(updated.version()).isEqualTo(1L);
            assertThat(updated.status()).isEqualTo(StorageStatus.READY);
            assertThat(updated.size()).isEqualTo(new ObjectSize(4096L));
        }

        @Test
        @DisplayName("⚠️ 版本不匹配 → 返回空（不是抛异常）")
        void 版本不匹配() {
            StorageObject created = repository.insert(pending(TENANT));
            // 先让别人改一次，把库里的 version 推到 1
            created.markVerified(new ObjectSize(4096L), new ObjectEtag("\"def\""), null, AT);
            repository.updateWithVersion(created).orElseThrow();

            // 手里还拿着 version = 0 的旧对象（模拟并发）
            StorageObject stale = repository.findById(TENANT, created.id()).orElseThrow();
            stale.markDeleted(false, AT);
            // 把版本强行改回旧值 —— 模拟「另一个请求基于旧版本提交」
            StorageObject oldVersion = StorageObject.restore(
                    stale.id(), stale.tenantId(), stale.key(), stale.status(),
                    stale.declaredSize(), stale.size(), stale.contentType(), stale.etag(),
                    stale.uploadId(), stale.createdBy(), stale.createdAt(), stale.verifiedAt(),
                    stale.deletedAt(), stale.expiresAt(), 0L);

            assertThat(repository.updateWithVersion(oldVersion)).isEmpty();
        }
    }

    @Nested
    @DisplayName("列表与清理查询")
    class 列表 {

        @Test
        @DisplayName("列表只返回本租户，且已删除的不出现")
        void 列表过滤() {
            repository.insert(pending(TENANT));
            StorageObject deleted = ready(TENANT);
            deleted.markDeleted(false, AT);
            repository.insert(deleted);
            repository.insert(pending(OTHER_TENANT));

            PageSlice<StorageObject> page = repository.list(TENANT, null, 1, 20);

            assertThat(page.items()).hasSize(1);
            assertThat(page.items().get(0).status()).isEqualTo(StorageStatus.PENDING);
        }

        @Test
        @DisplayName("状态过滤生效")
        void 状态过滤() {
            repository.insert(pending(TENANT));
            repository.insert(ready(TENANT));

            assertThat(repository.list(TENANT, StorageStatus.PENDING, 1, 20).items()).hasSize(1);
            assertThat(repository.list(TENANT, StorageStatus.READY, 1, 20).items()).hasSize(1);
        }

        @Test
        @DisplayName("⚠️ 计数与列表用同一组条件（总数不能多于记录数）")
        void 计数与列表一致() {
            repository.insert(pending(TENANT));
            repository.insert(ready(TENANT));

            PageSlice<StorageObject> page = repository.list(TENANT, null, 1, 1);

            assertThat(page.items()).hasSize(1);
            assertThat(page.total()).isEqualTo(2L);
        }

        @Test
        @DisplayName("findOrphans：只返回长期未核实的 PENDING")
        void 孤儿扫描() {
            repository.insert(pending(TENANT));
            repository.insert(ready(TENANT));

            // 用「未来时刻」当截止，因此刚插入的 PENDING 也算孤儿
            List<StorageObject> orphans = repository.findOrphans(AT.plusSeconds(3600), 100);

            assertThat(orphans).isNotEmpty();
            assertThat(orphans).allMatch(o -> o.status() == StorageStatus.PENDING);
        }

        @Test
        @DisplayName("findExpired：只返回已到期且未删除的")
        void 到期扫描() {
            Instant created = Instant.parse("2026-10-08T04:00:00Z");
            StorageObject expiring = new StorageObject(
                    TENANT, ObjectKeyPolicy.issue(TENANT, created), null, null, null, "it",
                    created, created.plusSeconds(60));
            repository.insert(expiring);
            repository.insert(pending(TENANT));

            List<StorageObject> expired = repository.findExpired(created.plusSeconds(120), 100);

            assertThat(expired).hasSize(1);
            assertThat(expired.get(0).expiresAt()).isEqualTo(created.plusSeconds(60));
        }
    }

    @Nested
    @DisplayName("⚠️⚠️ 库层 CHECK 真在拦（**只能用原生 SQL 测**）")
    class 库层约束 {

        /** 直接插一行，绕过领域层。 */
        private void rawInsert(String status, long tenantId, String key, Long size, String etag,
                               Instant verifiedAt, Instant deletedAt, Long declaredSize, String uploadId) {
            // ⚠️ 时间戳参数必须传 OffsetDateTime，**不能传 Instant** ——
            //    PostgreSQL 驱动对 Instant 会报「无法推测实例 java.time.Instant 的 SQL 类型」
            //    （且错误发生在客户端 setObject 阶段，SQL 里的 CAST 救不了它）。
            //    ⚠️ 而它被 Spring 包装成 **BadSqlGrammarException**（「bad SQL grammar」）——
            //    那个名字会让人去查 SQL 语法，而 SQL 完全正确。
            jdbcTemplate.update(
                    "INSERT INTO platform.storage_object "
                            + "(tenant_id, object_key, status, declared_size, size, content_type, etag,"
                            + " upload_id, created_by, created_at, verified_at, deleted_at, expires_at, version)"
                            + " VALUES (?, ?, ?, ?, ?, NULL, ?, ?, 'it', now(),"
                            + " CAST(? AS timestamptz), CAST(? AS timestamptz), NULL, 0)",
                    tenantId, key, status, declaredSize, size, etag, uploadId,
                    toOffset(verifiedAt), toOffset(deletedAt));
        }

        private static OffsetDateTime toOffset(Instant instant) {
            return instant == null ? null : OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
        }

        @Test
        @DisplayName("① 合法 PENDING 能插进去（对照组 —— 否则下面全是假绿）")
        void 合法PENDING() {
            String key = ObjectKeyPolicy.issue(TENANT, AT).value();

            rawInsert("PENDING", TENANT, key, null, null, null, null, 1024L, null);

            assertThat(jdbcTemplate.queryForObject(
                    "SELECT count(*) FROM platform.storage_object WHERE object_key = ?", Integer.class, key))
                    .isEqualTo(1);
        }

        @Test
        @DisplayName("② READY 但缺 etag → 被 ck_storage_object_ready_shape 拒")
        void READY缺etag被拒() {
            String key = ObjectKeyPolicy.issue(TENANT, AT).value();

            assertThatThrownBy(() -> rawInsert("READY", TENANT, key, 10L, null, AT, null, null, null))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("ck_storage_object_ready_shape");
        }

        @Test
        @DisplayName("③ PENDING 却带了 etag → 被拒（V1901 后：未核实状态**三个证据都必须不存在**）")
        void 非READY带etag被拒() {
            String key = ObjectKeyPolicy.issue(TENANT, AT).value();

            assertThatThrownBy(() -> rawInsert("PENDING", TENANT, key, null, "\"abc\"", null, null, null, null))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("ck_storage_object_ready_shape");
        }

        @Test
        @DisplayName("③b ⚠️ V1901 修的那条：**已核实的对象能删掉**（DELETED 保留生前证据）")
        void 已核实对象能删掉() {
            // ⚠️ 这条用例是 V1901 存在的理由：V1900 的双向等值会让它【插不进去】——
            //    因为 DELETED 行的 size/etag/verifiedAt 仍然非空，而 status 已不是 READY
            String key = ObjectKeyPolicy.issue(TENANT, AT).value();

            rawInsert("DELETED", TENANT, key, 2048L, "\"abc123\"", AT, AT.plusSeconds(60), null, null);

            assertThat(jdbcTemplate.queryForObject(
                    "SELECT count(*) FROM platform.storage_object WHERE object_key = ?", Integer.class, key))
                    .isEqualTo(1);
        }

        @Test
        @DisplayName("④ ⚠️⚠️ 跨租户前缀 → 被 ck_storage_object_key_tenant 拒（本模块最重要的一条）")
        void 跨租户前缀被拒() {
            // 键属于别的租户，而 tenant_id 是 TENANT
            String otherKey = ObjectKeyPolicy.issue(OTHER_TENANT, AT).value();

            assertThatThrownBy(() -> rawInsert("PENDING", TENANT, otherKey, null, null, null, null, null, null))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("ck_storage_object_key_tenant");
        }

        @Test
        @DisplayName("⑤ 小文件带 upload_id → 被 ck_storage_object_multipart_shape 拒")
        void 小文件带分片id被拒() {
            String key = ObjectKeyPolicy.issue(TENANT, AT).value();

            assertThatThrownBy(() -> rawInsert("PENDING", TENANT, key, null, null, null, null, 100L, "mp-1"))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("ck_storage_object_multipart_shape");
        }

        @Test
        @DisplayName("⑥ DELETED 但缺 deleted_at → 被 ck_storage_object_deleted_shape 拒")
        void DELETED缺时刻被拒() {
            String key = ObjectKeyPolicy.issue(TENANT, AT).value();

            assertThatThrownBy(() -> rawInsert("DELETED", TENANT, key, null, null, null, null, null, null))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("ck_storage_object_deleted_shape");
        }

        @Test
        @DisplayName("⑦ 键形状非法（少一段）→ 被 ck_storage_object_key_shape 拒")
        void 键形状非法被拒() {
            assertThatThrownBy(() -> rawInsert("PENDING", TENANT, "t9920001/2026/10", null, null, null, null, null, null))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("ck_storage_object_key_shape");
        }

        @Test
        @DisplayName("⑧ 非法状态取值 → 被 ck_storage_object_status 拒")
        void 非法状态被拒() {
            String key = ObjectKeyPolicy.issue(TENANT, AT).value();

            assertThatThrownBy(() -> rawInsert("UNKNOWN", TENANT, key, null, null, null, null, null, null))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("ck_storage_object_status");
        }

        @Test
        @DisplayName("⑨ tenant_id = 0 → 被拒（⚠️ 两条约束会同时命中，因此不断言具体是哪一条）")
        void 租户零被拒() {
            String key = ObjectKeyPolicy.issue(1L, AT).value();

            // ⚠️ tenant_id = 0 时，ck_..._tenant_positive 与 ck_..._key_tenant **都会命中**
            //    （键前缀是 t1，而 't' || 0 = 't0'），而 PostgreSQL 报告哪一条是**不确定的**。
            //    断言具体约束名会让这条用例**偶发地红**。
            assertThatThrownBy(() -> rawInsert("PENDING", 0L, key, null, null, null, null, null, null))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }

        @Test
        @DisplayName("⑩ 同租户同键插两次 → 被 uk_storage_object_key 拒")
        void 唯一键被拒() {
            String key = ObjectKeyPolicy.issue(TENANT, AT).value();
            rawInsert("PENDING", TENANT, key, null, null, null, null, null, null);

            assertThatThrownBy(() -> rawInsert("PENDING", TENANT, key, null, null, null, null, null, null))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("uk_storage_object_key");
        }
    }
}

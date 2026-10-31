package com.nexora.storage.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.storage.domain.service.ObjectKeyPolicy;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 枚举 / 值对象与库层 {@code CHECK} 约束的一致性（M19 的枚举守卫）。
 *
 * <h2>★★★ 本模块最值钱的一条：{@code ck_storage_object_ready_shape} 被 V1901 <u>重写过</u></h2>
 * <p>V1900 写的是<strong>双向等值</strong>：
 * <pre>
 * CHECK ((status = 'READY')
 *        = (size IS NOT NULL AND size &gt; 0 AND etag IS NOT NULL AND verified_at IS NOT NULL))
 * </pre>
 * <p>它的语义是「两个布尔必须相等」。而一个 <strong>已核实的对象被标记 DELETED</strong> 后：
 * 左边 {@code status = 'READY'} 变 {@code false}，右边三个证据<strong>仍然为真</strong>
 * ⇒ {@code false = true} ⇒ <strong>违反约束</strong>。
 * 结果是<strong>任何已核实的对象都删不掉</strong>（DELETE 与 markDeleted 都被库层拒绝）。
 *
 * <p>V1901 改成<strong>三分支形状 + 一个正交分支</strong>：
 * ⓪ 状态取值非法 ⟹ 本条<strong>不表态</strong>（交给 {@code ck_storage_object_status}）；
 * ① READY ⟹ 三证据齐备；② PENDING / FAILED ⟹ 三证据<strong>皆无</strong>；③ DELETED ⟹ 不校验。
 *
 * <p>⚠️ 因此本测试的取块函数<strong>必须取最后一次定义</strong>：
 * 按文件名顺序取第一个（V1900）会拿到旧的双向等值，<strong>结论会完全反过来</strong>。
 * 测试里显式断言「V1900 的旧写法仍在文件里」—— 那是历史事实，不是当前判据。
 *
 * <h2>★ 第二值钱：{@code ck_storage_object_key_tenant} 是租户隔离的<u>库层</u>保证</h2>
 * <p>{@code split_part(object_key, '/', 1) = 't' || tenant_id} ——
 * 没有它，「往别人的前缀里登记附件」是一件<strong>不报错</strong>的事。
 * 领域层那一条在 {@link ObjectKeyPolicy#requireMatches}，<strong>两层都要有且不是重复</strong>：
 * 库层挡「绕过领域层直接写库」，领域层给可读的 400 而不是看不懂的 500。
 *
 * <h2>⚠️ 与 M11 相反：本模块的枚举名<u>就是</u>库层字面量</h2>
 * <p>M11 的 {@code ContainerState} 存的是小写码（{@code running}），必须用 {@code code()}；
 * 本模块的 {@link StorageStatus} 库层存 {@code 'READY'}，<strong>与枚举名同字面量</strong>。
 * 所以这里用 {@code name()} 是对的 —— <strong>同一个写法在不同模块结论相反</strong>，
 * 判据只能是「迁移文件里写的到底是什么」。
 */
class StorageEnumConsistencyTest {

    private static final List<String> MIGRATIONS =
            List.of(
                    "db/migration/storage/V1900__storage_object.sql",
                    "db/migration/storage/V1901__fix_storage_object_ready_shape.sql");

    private static final String V1900 = MIGRATIONS.get(0);
    private static final String V1901 = MIGRATIONS.get(1);

    private static final Pattern IN_LIST = Pattern.compile("IN\\s*\\(([^)]*)\\)");
    private static final Pattern QUOTED = Pattern.compile("'([^']*)'");
    private static final Pattern REGEX_LITERAL = Pattern.compile("~\\*?\\s*'([^']*)'");

    private static final Instant NOW = Instant.parse("2026-10-31T00:00:00Z");

    /** 库层 {@code ck_storage_object_*_range} 的上界：5 GiB（S3 单对象上限）。 */
    private static final long LIBRARY_MAX_BYTES = 5368709120L;

    /** 库层 {@code ck_storage_object_multipart_shape} 的阈值：8 MiB。 */
    private static final long LIBRARY_MULTIPART_THRESHOLD = 8388608L;

    private static final long TENANT = 7L;

    // ──────────────────────────────────────────────── 状态

    @Test
    @DisplayName("★ 对象状态四态：本模块枚举名就是库层字面量（与 M11 的小写码相反）")
    void 对象状态与库层一致() {
        Set<String> library = inList("ck_storage_object_status");
        Set<String> names =
                Arrays.stream(StorageStatus.values())
                        .map(StorageStatus::name)
                        .collect(Collectors.toCollection(LinkedHashSet::new));

        assertThat(names).isEqualTo(library);
        assertThat(library)
                .as("M11 的 ContainerState 存小写码、要用 code()；本模块存大写、用 name() —— "
                        + "判据只能是迁移文件里写的到底是什么")
                .containsExactlyInAnyOrder("PENDING", "READY", "FAILED", "DELETED");

        assertThat(StorageStatus.DELETED.isTerminal()).isTrue();
        assertThat(StorageStatus.PENDING.isTerminal()).isFalse();
        assertThat(StorageStatus.READY.isTerminal())
                .as("READY 之后还能转 DELETED（V1901 就是为了让它能转）")
                .isFalse();
        assertThat(StorageStatus.FAILED.isTerminal()).isFalse();
    }

    @Test
    @DisplayName("★ 租户标识必须为正：库层 tenant_id > 0 == issue() 的前置校验")
    void 租户为正与库层一致() {
        assertThat(latestBlock("ck_storage_object_tenant_positive"))
                .contains("tenant_id > 0");

        assertThatCode(() -> ObjectKeyPolicy.issue(1L, NOW)).doesNotThrowAnyException();
        assertThatThrownBy(() -> ObjectKeyPolicy.issue(0L, NOW))
                .as("t0/... 会被 ck_storage_object_key_shape 的 [1-9] 与 tenant_positive 双重拒绝")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> ObjectKeyPolicy.issue(-1L, NOW))
                .isInstanceOf(NexoraException.class);
    }

    // ──────────────────────────────────────────────── 键

    @Test
    @DisplayName("★★ 键形状：正则逐字一致，且 ULID 的字符集不含 I / L / O / U")
    void 键形状与库层一致() {
        String literal = regexLiteral("ck_storage_object_key_shape");
        assertThat(literal).isEqualTo("^t[1-9][0-9]*/[0-9]{4}/[0-9]{2}/[0-9A-HJKMNP-TV-Z]{26}$");
        Pattern library = Pattern.compile(literal);

        // 探针等价：领域层接受 == 库层正则接受（逐样本比对，不抄正则字面量）
        List<String> samples =
                List.of(
                        "t7/2026/10/01JQ8Z3K5M7N9P2R4T6V8X0Y2A",
                        "t9920001/2026/10/01JQ8Z3K5M7N9P2R4T6V8X0Y2A",
                        "t0/2026/10/01JQ8Z3K5M7N9P2R4T6V8X0Y2A",
                        "t7/2026/1/01JQ8Z3K5M7N9P2R4T6V8X0Y2A",
                        "t7/2026/10/01jq8z3k5m7n9p2r4t6v8x0y2a",
                        "t7/2026/10/01JQ8Z3K5M7N9P2R4T6V8X0Y2",
                        "t7/2026/10/01JQ8Z3K5M7N9P2R4T6V8X0Y2AB",
                        "t7/2026/10/01JQ8Z3K5M7N9P2R4T6V8X0Y2I",
                        "t7/2026/10/01JQ8Z3K5M7N9P2R4T6V8X0Y2L",
                        "t7/2026/10/01JQ8Z3K5M7N9P2R4T6V8X0Y2O",
                        "t7/2026/10/01JQ8Z3K5M7N9P2R4T6V8X0Y2U",
                        "t7/2026/10/01JQ8Z3K5M7N9P2R4T6V8X0Y2/",
                        "t7/2026/10/01JQ8Z3K5M7N9P2R4T6V8X0Y2A/x",
                        "x7/2026/10/01JQ8Z3K5M7N9P2R4T6V8X0Y2A");
        for (String sample : samples) {
            assertThat(acceptsKey(sample))
                    .as("领域层与库层对 %s 的判定必须一致", sample)
                    .isEqualTo(library.matcher(sample).matches());
        }

        assertThat(acceptsKey("t7/2026/10/01JQ8Z3K5M7N9P2R4T6V8X0Y2I"))
                .as("Crockford Base32 不含 I / L / O / U —— 那是「易混淆字符」被剔除后的字母表")
                .isFalse();

        assertThat(ObjectKeyPolicy.issue(TENANT, NOW).value()).matches(literal);
    }

    @Test
    @DisplayName("★★ 键的租户前缀：库层 split_part == 领域层 requireMatches（两层都要有）")
    void 键的租户前缀与库层一致() {
        assertThat(latestBlock("ck_storage_object_key_tenant"))
                .as("库层用 split_part 取前缀 —— 它是 immutable，可以进 CHECK（已实测）")
                .contains("split_part(object_key, '/', 1) = 't' || tenant_id");

        ObjectKey key = ObjectKeyPolicy.issue(TENANT, NOW);
        assertThatCode(() -> ObjectKeyPolicy.requireMatches(key, TENANT))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> ObjectKeyPolicy.requireMatches(key, TENANT + 1))
                .as("不校验它，「往别人的前缀里登记附件」是一件不报错的事")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> ObjectKeyPolicy.requireMatches(null, TENANT))
                .isInstanceOf(NexoraException.class);

        // 库层对同一组合的求值：前缀必须逐字等于 "t" || tenantId
        assertThat(key.value().startsWith("t" + (TENANT + 1) + "/"))
                .as("库层会拒：split_part 得到 t7，而 't' || 8 = t8")
                .isFalse();
        assertThat(key.value().startsWith("t" + TENANT + "/")).isTrue();

        assertThatThrownBy(() -> 对象(key, TENANT + 1))
                .as("构造器委托 ObjectKeyPolicy.requireMatches —— 同一规则只有一处实现")
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★ 键里不许 `..`：形状正则已排除，库层仍留第二道")
    void 键不含点点与库层一致() {
        assertThat(latestBlock("ck_storage_object_key_no_dotdot"))
                .as("第二道防的是「正则被改坏」—— 两道独立才叫纵深")
                .contains("object_key !~ '\\.\\.'");
        assertThatThrownBy(() -> new ObjectKey("t7/2026/10/../../etc/passwd"))
                .isInstanceOf(NexoraException.class);
    }

    // ──────────────────────────────────────────────── 形状不变式

    @Test
    @DisplayName("★★★ READY 形状：必须取 V1901 的三分支，不能取 V1900 的双向等值")
    void READY形状取最后一次定义() {
        String block = latestBlock("ck_storage_object_ready_shape");

        assertThat(block)
                .as("⓪ 正交分支：状态取值非法时本条不表态，否则两条约束会同时命中、"
                        + "而 PostgreSQL 报哪一条是不确定的")
                .contains("status NOT IN ('READY', 'PENDING', 'FAILED', 'DELETED')");
        assertThat(block)
                .as("① READY ⟹ 三个证据齐备")
                .contains("OR (status = 'READY'")
                .contains("AND etag IS NOT NULL")
                .contains("AND verified_at IS NOT NULL");
        assertThat(block)
                .as("② PENDING / FAILED ⟹ 三个证据皆无（比 V1900 更严）")
                .contains("OR (status IN ('PENDING', 'FAILED')")
                .contains("AND size IS NULL")
                .contains("AND etag IS NULL")
                .contains("AND verified_at IS NULL");
        assertThat(block)
                .as("③ DELETED ⟹ 不校验：终态的行仍携带它生前的证据，那是历史事实")
                .contains("OR status = 'DELETED'");

        assertThat(block)
                .as("⚠️ 双向等值必须已经不在**当前生效的定义**里 —— "
                        + "它是「已核实对象删不掉」的根因")
                .doesNotContain("= (size IS NOT NULL");

        assertThat(read(V1900))
                .as("旧写法仍留在 V1900 里：迁移只能新增，不许改已应用的文件。"
                        + "取块若按文件名顺序取第一个，会拿到它，结论完全反过来")
                .contains("= (size IS NOT NULL AND size > 0");
    }

    @Test
    @DisplayName("★★★ READY → DELETED 的行：新约束接受，旧的双向等值拒绝（V1901 修的就是这条）")
    void 已核实对象可删除() {
        StorageObject ready = 已核实对象();
        assertThat(ready.status()).isEqualTo(StorageStatus.READY);
        assertThat(ready.size()).isNotNull();
        assertThat(ready.etag()).isNotNull();
        assertThat(ready.verifiedAt()).isNotNull();

        ready.markDeleted(false, NOW.plusSeconds(60));
        assertThat(ready.status()).isEqualTo(StorageStatus.DELETED);
        assertThat(ready.deletedAt()).isNotNull();

        boolean hasEvidence =
                ready.size() != null && ready.etag() != null && ready.verifiedAt() != null;
        assertThat(hasEvidence)
                .as("删除**不清空**生前的证据 —— 清空了才是错的（那是审计线索）")
                .isTrue();

        assertThat(readyShapeAccepts(ready.status().name(), hasEvidence))
                .as("V1901 的 ③ 分支：DELETED 不校验 ⇒ 这一行能落库")
                .isTrue();
        assertThat(oldReadyShapeAccepts(ready.status().name(), hasEvidence))
                .as("V1900 的双向等值：(false) = (true) ⇒ 违反。"
                        + "这就是「任何已核实的对象都删不掉」的机制")
                .isFalse();

        // PENDING → DELETED 的行同样必须被接受（此时三证据皆无）
        StorageObject pending = 对象(ObjectKeyPolicy.issue(TENANT, NOW), TENANT);
        pending.markDeleted(true, NOW.plusSeconds(60));
        boolean pendingEvidence =
                pending.size() != null || pending.etag() != null || pending.verifiedAt() != null;
        assertThat(pendingEvidence).isFalse();
        assertThat(readyShapeAccepts(pending.status().name(), pendingEvidence)).isTrue();
        assertThat(oldReadyShapeAccepts(pending.status().name(), pendingEvidence)).isTrue();
    }

    @Test
    @DisplayName("★★ 三分支真值表：PENDING/FAILED 只放行「三证据皆无」，READY 只放行「齐备」")
    void 三分支真值表与领域层一致() {
        // 领域层能产出的每一行，库层都必须接受（否则是 500）
        assertThat(readyShapeAccepts(StorageStatus.PENDING.name(), false)).isTrue();
        assertThat(readyShapeAccepts(StorageStatus.READY.name(), true)).isTrue();
        assertThat(readyShapeAccepts(StorageStatus.FAILED.name(), false)).isTrue();

        // 库层更严的方向：PENDING/FAILED 带证据一律拒
        for (String status : List.of(StorageStatus.PENDING.name(), StorageStatus.FAILED.name())) {
            assertThat(readyShapeAccepts(status, true))
                    .as("%s 带证据会被库层拒（V1901 比 V1900 更严）", status)
                    .isFalse();
        }
        // READY 缺任何一个证据都拒
        assertThat(readyShapeAccepts(StorageStatus.READY.name(), false)).isFalse();

        // ⓪ 正交：状态取值非法时本条不表态（交给 ck_storage_object_status）
        assertThat(readyShapeAccepts("UNKNOWN", true))
                .as("没有这一分支，status='UNKNOWN' 会让两条约束同时命中，报错指向错误的维度")
                .isTrue();
        assertThat(readyShapeAccepts("UNKNOWN", false)).isTrue();

        // 领域层造不出「PENDING 却带证据」的行：markAbsent 不改证据，markVerified 直接转 READY
        StorageObject pending = 对象(ObjectKeyPolicy.issue(TENANT, NOW), TENANT);
        assertThat(pending.size()).isNull();
        assertThat(pending.etag()).isNull();
        assertThat(pending.verifiedAt()).isNull();
        pending.markAbsent();
        assertThat(pending.status()).isEqualTo(StorageStatus.FAILED);
        assertThat(pending.size()).isNull();
        assertThat(pending.etag()).isNull();
        assertThat(pending.verifiedAt()).isNull();
    }

    @Test
    @DisplayName("⚠️ restore 不做业务校验 —— 探针必须走领域方法（M22 的教训）")
    void restore绕过形状校验() {
        StorageObject 历史行 =
                StorageObject.restore(
                        1L,
                        TENANT,
                        ObjectKeyPolicy.issue(TENANT, NOW),
                        StorageStatus.PENDING,
                        null,
                        new ObjectSize(1024L),
                        null,
                        new ObjectEtag("\"abc\""),
                        null,
                        "alice",
                        NOW,
                        NOW,
                        null,
                        null,
                        0L);

        assertThat(历史行.status()).isEqualTo(StorageStatus.PENDING);
        assertThat(历史行.size()).isNotNull();
        assertThat(readyShapeAccepts(历史行.status().name(), true))
                .as("这一行**库层会拒** —— 但 restore 放行了，因为库里的行是「已经发生过的事实」，"
                        + "用它校验只会让历史数据把启动搞挂")
                .isFalse();
    }

    @Test
    @DisplayName("★★ DELETED 形状：双向等值 (status = 'DELETED') = (deleted_at IS NOT NULL)")
    void 删除形状与库层一致() {
        assertThat(latestBlock("ck_storage_object_deleted_shape"))
                .as("双向等值在这里是**对的**：删除时刻只由 markDeleted 写，没有「生前证据」问题")
                .contains("(status = 'DELETED') = (deleted_at IS NOT NULL)");

        StorageObject fresh = 对象(ObjectKeyPolicy.issue(TENANT, NOW), TENANT);
        assertThat(fresh.isDeleted()).isFalse();
        assertThat(fresh.deletedAt()).isNull();

        fresh.markDeleted(false, NOW);
        assertThat(fresh.isDeleted()).isTrue();
        assertThat(fresh.deletedAt()).isNotNull();
        assertThat(fresh.isDeleted() == (fresh.deletedAt() != null))
                .as("库层双条件在领域侧必须镜像成立")
                .isTrue();

        fresh.markDeleted(true, NOW.plusSeconds(1));
        assertThat(fresh.deletedAt())
                .as("markDeleted 幂等（清理任务会重跑），且重跑会刷新删除时刻")
                .isEqualTo(NOW.plusSeconds(1));
    }

    // ──────────────────────────────────────────────── 大小与分片

    @Test
    @DisplayName("★★ 分片形状是【单向】的：小文件不许有 upload_id，大文件可有可无")
    void 分片形状与库层一致() {
        assertThat(latestBlock("ck_storage_object_multipart_shape"))
                .contains(
                        "declared_size IS NULL OR declared_size > " + LIBRARY_MULTIPART_THRESHOLD
                                + " OR upload_id IS NULL");
        assertThat(LIBRARY_MULTIPART_THRESHOLD)
                .as("库层写死的 8388608 必须等于 ObjectSize.MULTIPART_THRESHOLD（8 MiB）")
                .isEqualTo(ObjectSize.MULTIPART_THRESHOLD);

        long justUnder = LIBRARY_MULTIPART_THRESHOLD;
        long justOver = LIBRARY_MULTIPART_THRESHOLD + 1;

        assertThatThrownBy(
                        () ->
                                对象(
                                        ObjectKeyPolicy.issue(TENANT, NOW),
                                        TENANT,
                                        new ObjectSize(justUnder),
                                        "upload-1"))
                .as("恰好 8 MiB 仍然「不需要分片」（阈值是严格大于）⇒ 带 upload_id 会被库层拒")
                .isInstanceOf(NexoraException.class);
        assertThatCode(
                        () ->
                                对象(
                                        ObjectKeyPolicy.issue(TENANT, NOW),
                                        TENANT,
                                        new ObjectSize(justOver),
                                        "upload-1"))
                .doesNotThrowAnyException();
        assertThatCode(
                        () ->
                                对象(
                                        ObjectKeyPolicy.issue(TENANT, NOW),
                                        TENANT,
                                        new ObjectSize(justOver),
                                        null))
                .as("单向约束：大文件**可以**不分片（客户端选了单次 PUT）")
                .doesNotThrowAnyException();
        assertThatCode(
                        () -> 对象(ObjectKeyPolicy.issue(TENANT, NOW), TENANT, null, "upload-1"))
                .as("declared_size 为 NULL 时库层第一个分支就放行（申报大小可缺省）")
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("★ 大小范围：库层 5368709120 == ObjectSize.MAX_BYTES（5 GiB，S3 单对象上限）")
    void 大小范围与库层一致() {
        assertThat(latestBlock("ck_storage_object_size_range"))
                .contains("size IS NULL OR (size > 0 AND size <= " + LIBRARY_MAX_BYTES + ")");
        assertThat(latestBlock("ck_storage_object_declared_range"))
                .contains(
                        "declared_size IS NULL OR (declared_size > 0 AND declared_size <= "
                                + LIBRARY_MAX_BYTES + ")");

        assertThat(ObjectSize.MAX_BYTES)
                .as("它是协议约束（S3 的上限），不是业务参数 ⇒ 写死，不做配置项")
                .isEqualTo(LIBRARY_MAX_BYTES);

        assertThatCode(() -> new ObjectSize(1L)).doesNotThrowAnyException();
        assertThatCode(() -> new ObjectSize(LIBRARY_MAX_BYTES)).doesNotThrowAnyException();
        assertThatThrownBy(() -> new ObjectSize(0L)).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new ObjectSize(-1L)).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new ObjectSize(LIBRARY_MAX_BYTES + 1))
                .as("超出 1 字节就必须在 400 拦下，否则是看不懂的 500")
                .isInstanceOf(NexoraException.class);
    }

    // ──────────────────────────────────────────────── 其余

    @Test
    @DisplayName("★ ETag 形状：只做「字符集 + 长度」宽校验，不解析内部结构")
    void ETag形状与库层一致() {
        String literal = regexLiteral("ck_storage_object_etag_shape");
        assertThat(literal).isEqualTo("^[A-Za-z0-9\"-]{1,64}$");
        Pattern library = Pattern.compile(literal);

        List<String> samples =
                List.of(
                        "\"d41d8cd98f00b204e9800998ecf8427e\"",
                        "\"abc-13\"",
                        "d41d8cd98f00b204e9800998ecf8427e",
                        "a".repeat(64),
                        "a".repeat(65),
                        "",
                        "\"abc/def\"",
                        "\"abc def\"");
        for (String sample : samples) {
            assertThat(acceptsEtag(sample))
                    .as("领域层与库层对 %s 的判定必须一致", sample)
                    .isEqualTo(library.matcher(sample).matches());
        }

        assertThat(ObjectEtag.MAX_LENGTH)
                .as("与 etag varchar(64) 一致")
                .isEqualTo(64);
        assertThat(new ObjectEtag("\"abc-13\"").unquoted())
                .as("分片 ETag 带 -N 后缀；去引号只在展示时用，存库与比较用原文")
                .isEqualTo("abc-13");
    }

    @Test
    @DisplayName("★ 到期时刻必须【严格】晚于创建时刻")
    void 到期时刻与库层一致() {
        assertThat(latestBlock("ck_storage_object_expires_after_created"))
                .as("严格大于，不是 >= —— 同一时刻到期等于「签发即过期」")
                .contains("expires_at IS NULL OR expires_at > created_at");

        ObjectKey key = ObjectKeyPolicy.issue(TENANT, NOW);
        assertThatCode(() -> 带到期(key, NOW.plusSeconds(1))).doesNotThrowAnyException();
        assertThatThrownBy(() -> 带到期(key, NOW))
                .as("等于创建时刻必须拒 —— 库层的 > 会拒，领域层不能放行")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> 带到期(key, NOW.minusSeconds(1)))
                .isInstanceOf(NexoraException.class);
        assertThatCode(() -> 带到期(key, null)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("★ 结构：租户内键唯一、复合外键目标预留、三条部分索引")
    void 结构与迁移纪律() {
        String sql = read(V1900);

        assertThat(latestBlock("uk_storage_object_key"))
                .as("同一租户不会签发出两个相同的键")
                .contains("UNIQUE (tenant_id, object_key)");
        assertThat(latestBlock("uk_storage_object_tenant_id"))
                .as("本模块暂无子表，但必须留着 —— 它是将来加子表的唯一途径"
                        + "（没有它，加子表时要改已应用的迁移，那是禁止的）")
                .contains("UNIQUE (tenant_id, id)");

        assertThat(sql)
                .as("三条索引都必须是**部分索引**：全量索引会为绝大多数 NULL / 已删行白付代价。"
                        + "⚠️ 断言必须带**行尾分号**：只断言 `WHERE status = 'PENDING'` 时，"
                        + "把谓词改成 `... OR TRUE`（退化成全量索引）子串仍然在 ⇒ 假绿（本轮实测）")
                .contains("WHERE deleted_at IS NULL;")
                .contains("WHERE expires_at IS NOT NULL AND deleted_at IS NULL;")
                .contains("WHERE status = 'PENDING';");

        for (String migration : MIGRATIONS) {
            assertThat(read(migration))
                    .as("%s 里出现了「美元符紧跟左花括号」—— Flyway 会当占位符，应用起不来",
                            migration)
                    .doesNotContain("${");
        }

        assertThat(read(V1901))
                .as("修正必须走「先 DROP 再 ADD」：迁移只能新增，不许改已应用的 V1900")
                .contains("DROP CONSTRAINT IF EXISTS ck_storage_object_ready_shape");
    }

    // ──────────────────────────────────────────────── 夹具

    private static StorageObject 对象(ObjectKey key, long tenantId) {
        return new StorageObject(tenantId, key, null, null, null, "alice", NOW, null);
    }

    private static StorageObject 对象(
            ObjectKey key, long tenantId, ObjectSize declaredSize, String uploadId) {
        return new StorageObject(
                tenantId, key, declaredSize, null, uploadId, "alice", NOW, null);
    }

    private static StorageObject 带到期(ObjectKey key, Instant expiresAt) {
        return new StorageObject(TENANT, key, null, null, null, "alice", NOW, expiresAt);
    }

    private static StorageObject 已核实对象() {
        StorageObject object =
                new StorageObject(
                        TENANT,
                        ObjectKeyPolicy.issue(TENANT, NOW),
                        new ObjectSize(LIBRARY_MULTIPART_THRESHOLD + 1),
                        new ContentType("application/pdf"),
                        "upload-1",
                        "alice",
                        NOW,
                        null);
        object.markVerified(
                new ObjectSize(1024L), new ObjectEtag("\"abc-1\""), null, NOW.plusSeconds(10));
        return object;
    }

    private static boolean acceptsKey(String value) {
        try {
            new ObjectKey(value);
            return true;
        } catch (NexoraException expected) {
            return false;
        }
    }

    private static boolean acceptsEtag(String value) {
        try {
            new ObjectEtag(value);
            return true;
        } catch (NexoraException expected) {
            return false;
        }
    }

    /**
     * V1901 三分支的<strong>库层镜像</strong>。
     *
     * @param status      状态名
     * @param hasEvidence 三个证据（size / etag / verified_at）是否齐备
     * @return 库层是否放行
     */
    private static boolean readyShapeAccepts(String status, boolean hasEvidence) {
        if (!List.of("READY", "PENDING", "FAILED", "DELETED").contains(status)) {
            // ⓪ 正交分支：状态取值非法时本条不表态
            return true;
        }
        if (StorageStatus.READY.name().equals(status)) {
            return hasEvidence;
        }
        if (StorageStatus.PENDING.name().equals(status)
                || StorageStatus.FAILED.name().equals(status)) {
            return !hasEvidence;
        }
        // ③ DELETED：不校验，保留生前证据
        return true;
    }

    /**
     * V1900 双向等值的<strong>库层镜像</strong>（仅用于证明它为什么错）。
     *
     * @param status      状态名
     * @param hasEvidence 三个证据是否齐备
     * @return 旧约束是否放行
     */
    private static boolean oldReadyShapeAccepts(String status, boolean hasEvidence) {
        return StorageStatus.READY.name().equals(status) == hasEvidence;
    }

    // ──────────────────────────────────────────────── 解析

    private static Set<String> inList(String constraintName) {
        Matcher list = IN_LIST.matcher(latestBlock(constraintName));
        assertThat(list.find()).as("%s 不是 IN (...) 形态", constraintName).isTrue();
        return quoted(list.group(1));
    }

    private static Set<String> quoted(String text) {
        Matcher quoted = QUOTED.matcher(text);
        Set<String> values = new LinkedHashSet<>();
        while (quoted.find()) {
            values.add(quoted.group(1));
        }
        assertThat(values).as("没有解析出任何单引号字面量：%s", text).isNotEmpty();
        return values;
    }

    private static String regexLiteral(String constraintName) {
        Matcher literal = REGEX_LITERAL.matcher(latestBlock(constraintName));
        assertThat(literal.find())
                .as("%s 不是「列 ~ '正则'」形态", constraintName)
                .isTrue();
        return literal.group(1);
    }

    /**
     * 截取某个约束<strong>最后一次定义</strong>的语句块。
     *
     * <p>⚠️ 本模块<strong>必须</strong>取最后一次：{@code ck_storage_object_ready_shape}
     * 在 V1900 与 V1901 各定义一次，取第一个会拿到已被证伪的双向等值。
     *
     * @param constraintName 约束名
     * @return 约束片段
     */
    private static String latestBlock(String constraintName) {
        List<String> blocks = blocks(constraintName);
        assertThat(blocks).as("所有迁移里都找不到约束 %s", constraintName).isNotEmpty();
        return blocks.get(blocks.size() - 1);
    }

    /**
     * 取某个约束名的<strong>全部</strong>定义块。
     *
     * @param constraintName 约束名
     * @return 按出现顺序的块列表
     */
    private static List<String> blocks(String constraintName) {
        Pattern marker =
                Pattern.compile(
                        "(?<!ON\\s)(?<!DROP\\s)CONSTRAINT\\s+"
                                + Pattern.quote(constraintName) + "\\b");
        List<String> found = new ArrayList<>();
        for (String migration : MIGRATIONS) {
            String sql = read(migration);
            Matcher matcher = marker.matcher(sql);
            while (matcher.find()) {
                int start = matcher.start();
                // ⚠️ 块必须在**语句边界**截断：只截到下一个 CONSTRAINT 会把紧随其后的
                //    COMMENT ON ...（含中文单引号文本）吞进来（M20 踩过）。
                found.add(sql.substring(start, statementEnd(sql, start)));
            }
        }
        return found;
    }

    /**
     * 找出一条约束语句的结束位置（{@code ;} 与下一个 {@code CONSTRAINT} 取近者）。
     *
     * @param sql   迁移全文
     * @param start 约束起点
     * @return 结束下标（不含）
     */
    private static int statementEnd(String sql, int start) {
        int semicolon = sql.indexOf(';', start);
        int nextConstraint = sql.indexOf("CONSTRAINT ", start + 1);
        int end = sql.length();
        if (semicolon >= 0) {
            end = semicolon;
        }
        if (nextConstraint >= 0 && nextConstraint < end) {
            end = nextConstraint;
        }
        return end;
    }

    private static String read(String resource) {
        try (InputStream in =
                StorageEnumConsistencyTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertThat(in).as("测试类路径上找不到 %s", resource).isNotNull();
            return stripComments(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    /**
     * 剥掉 {@code --} 行注释。
     *
     * <p>⚠️ 必须剥（M15 的教训）：注释常写在两个 {@code CONSTRAINT} 之间，截块会把它吞进来。
     * 不剥的话，断言「某段文字存在」会被<strong>注释里的同段文字</strong>满足 ⇒ 假绿。
     * <p>⚠️ 本模块尤其危险：V1901 的文件头注释里<strong>完整抄了一遍 V1900 的旧写法</strong>，
     * 不剥注释的话 {@code doesNotContain("= (size IS NOT NULL")} 在整文件级别会假红，
     * 而「断言旧写法还在」会假绿。
     *
     * @param sql 迁移全文
     * @return 去注释后的文本
     */
    private static String stripComments(String sql) {
        StringBuilder out = new StringBuilder(sql.length());
        for (String line : sql.split("\n", -1)) {
            if (line.trim().startsWith("--")) {
                out.append('\n');
            } else {
                out.append(line).append('\n');
            }
        }
        return out.toString();
    }
}

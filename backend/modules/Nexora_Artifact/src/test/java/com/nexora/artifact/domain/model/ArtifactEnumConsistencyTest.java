package com.nexora.artifact.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 枚举 / 值对象与库层 {@code CHECK} 约束的一致性（M16 的枚举守卫）。
 *
 * <h2>★★★ 本模块最值钱的一条：{@code ck_artifact_payload_shape} 是「类型 × 六个可空列」</h2>
 * <p>{@code FILE} 要求「有文件类型 + 有存储键 + 四个 OCI 列全空」，
 * {@code OCI} 恰好相反。写成<strong>单向</strong>只会挡住一半：
 * 「FILE 记录带一个孤立 {@code oci_registry}」能落库，而那个字段<strong>永远不会被清理</strong>
 * （{@code 02} §3.3 不变式 4）。
 *
 * <p>因此本测试<strong>不手抄矩阵</strong>：把 SQL 的两个分支解析成
 * {@code Clause(kind, required, forbidden)}，再在 <strong>2 种类型 × 2⁶ = 128 格</strong>上
 * 与「领域层可产出的行」逐格比对。<strong>镜像必须从被测文本解析出来</strong>（M18 的教训）。
 *
 * <h2>★ 第二值钱：两处「双向」都不是 `=` 而是 `OR` 对偶</h2>
 * <p>{@code ck_artifact_deleted_shape} 与 {@code ck_artifact_payload_shape} 都写成
 * 「(A 且 …) OR (B 且 …)」。这比 `=` 更适合**多列**的不变式：
 * 每列都要么必须非空、要么必须为空，而 `=` 只能表达「两个布尔相等」。
 *
 * <h2>⚠️ 与 M11 相反：本模块的校验和是「归一」的</h2>
 * <p>{@link Checksum} 先 {@code trim + toLowerCase} 再校验 ⇒ 大写输入领域层接受、
 * 库层正则（只认小写）拒的是**原始值**，落库的是归一后的值。这是归一，不是不对称。
 */
class ArtifactEnumConsistencyTest {

    private static final String MIGRATION = "db/migration/artifact/V1600__artifact_core.sql";

    private static final Pattern IN_LIST = Pattern.compile("IN\\s*\\(([^)]*)\\)");
    private static final Pattern QUOTED = Pattern.compile("'([^']*)'");
    private static final Pattern REGEX_LITERAL = Pattern.compile("~\\*?\\s*'([^']*)'");

    /** 分支里的类型：`kind = 'FILE'`。 */
    private static final Pattern KIND_EQ = Pattern.compile("kind\\s*=\\s*'([A-Z_]+)'");

    /** 分支里的必填 / 必空列：`col IS NOT NULL` / `col IS NULL`。 */
    private static final Pattern NOT_NULL = Pattern.compile("(\\w+)\\s+IS NOT NULL");
    private static final Pattern IS_NULL = Pattern.compile("(\\w+)\\s+IS NULL");

    private static final Instant NOW = Instant.parse("2026-10-31T00:00:00Z");

    private static final long TENANT = 7L;

    /** 六个载荷列（与库层同名的顺序）。 */
    private static final List<String> PAYLOAD_COLUMNS =
            List.of(
                    "file_type",
                    "storage_key",
                    "oci_registry",
                    "oci_project",
                    "oci_repository",
                    "oci_tag");

    private static final String SHA256 = "a".repeat(64);

    // ──────────────────────────────────────────────── 仓库

    @Test
    @DisplayName("★ 仓库名形状：btrim 三件套 + 领域层 trim 归一")
    void 仓库名形状与库层一致() {
        String block = latestBlock("ck_artifact_repo_name_shape");
        assertThat(block)
                .contains("btrim(name) <> ''")
                .contains("btrim(name) = name")
                .contains("name !~ '[[:cntrl:]]'");

        assertThat(RepositoryName.of("  制品库  ").value())
                .as("归一：落库的是 trim 后的值（库层的 btrim(name) = name 放行）")
                .isEqualTo("制品库");
        assertThatCode(() -> RepositoryName.of("a".repeat(64))).doesNotThrowAnyException();
        assertThatThrownBy(() -> RepositoryName.of("a".repeat(65)))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> RepositoryName.of("  ")).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> RepositoryName.of("a\u0001b"))
                .as("控制字符：库层用 POSIX [[:cntrl:]]，领域层逐字符判")
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★ 仓库类型：两处 IN 都是 OCI / FILE，且与 ArtifactKind 同源")
    void 类型与库层一致() {
        assertThat(inList("ck_artifact_repo_kind")).containsExactlyInAnyOrder("OCI", "FILE");
        assertThat(inList("ck_artifact_kind")).containsExactlyInAnyOrder("OCI", "FILE");
        assertThat(names(ArtifactKind.values())).isEqualTo(inList("ck_artifact_repo_kind"));

        assertThat(ArtifactKind.FILE.isFile()).isTrue();
        assertThat(ArtifactKind.OCI.isFile()).isFalse();
    }

    @Test
    @DisplayName("★ 保留期：0–3650，配置只能收紧（不能放宽）")
    void 保留期与库层一致() {
        assertThat(latestBlock("ck_artifact_repo_retention"))
                .contains("retention_days >= 0")
                .contains("retention_days <= 3650");
        assertThat(ArtifactRepository.MAX_RETENTION_DAYS)
                .as("硬上限与库层同值 —— 它是常量，配置只能往下调")
                .isEqualTo(3650);

        assertThatCode(() -> 仓库(0, 0)).doesNotThrowAnyException();
        assertThatCode(() -> 仓库(3650, 0)).doesNotThrowAnyException();
        assertThatThrownBy(() -> 仓库(-1, 0)).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> 仓库(3651, 0))
                .as("库层的 3650 是硬上限，领域层必须先拦")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> 仓库(101, 100))
                .as("配置上限 100 ⇒ 101 必须拒（收紧方向），否则库层会放行 101 而界面说上限 100")
                .isInstanceOf(NexoraException.class);
        assertThat(仓库(100, 100).retentionDays()).isEqualTo(100);
        assertThat(仓库(null, 0).retentionDays())
                .as("null = 永久（0）")
                .isZero();
    }

    // ──────────────────────────────────────────────── 制品

    @Test
    @DisplayName("★ 版本号：正则逐字一致 + 探针等价（不 trim，带空格就拒）")
    void 版本号与库层一致() {
        String literal = regexLiteral("ck_artifact_version_shape");
        assertThat(literal).isEqualTo("^[A-Za-z0-9._+-]{1,64}$");
        Pattern library = Pattern.compile(literal);

        List<String> samples =
                List.of(
                        "1.0.0",
                        "v1.2.3-rc.1+build.5",
                        "20261031.1",
                        "a".repeat(64),
                        "a".repeat(65),
                        "",
                        "v 1.0",
                        "v1.0.0/",
                        "版本1");
        for (String sample : samples) {
            assertThat(acceptsVersion(sample))
                    .as("领域层与库层对 %s 的判定必须一致", sample)
                    .isEqualTo(library.matcher(sample).matches());
        }
        assertThat(acceptsVersion(" v1.0"))
                .as("⚠️ 版本号**不做 trim**：带前导空格必须拒（悄悄修好会让两个版本看起来一样）")
                .isFalse();
    }

    @Test
    @DisplayName("★★ 校验和：64 位小写 hex；大写是【归一】不是拒绝")
    void 校验和与库层一致() {
        String literal = regexLiteral("ck_artifact_sha256");
        assertThat(literal).isEqualTo("^[0-9a-f]{64}$");
        Pattern library = Pattern.compile(literal);

        assertThatCode(() -> new Checksum(SHA256)).doesNotThrowAnyException();
        assertThat(library.matcher(SHA256).matches()).isTrue();

        String upper = SHA256.toUpperCase(Locale.ROOT);
        assertThat(library.matcher(upper).matches())
                .as("库层正则只认小写 ⇒ 原始大写形态插不进去")
                .isFalse();
        assertThat(new Checksum(upper).value())
                .as("领域层先 toLowerCase 再校验 ⇒ 落库的是小写（这是归一，不是不对称）")
                .isEqualTo(SHA256);
        assertThat(library.matcher(new Checksum("  " + upper + "  ").value()).matches()).isTrue();

        assertThatThrownBy(() -> new Checksum("a".repeat(63)))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new Checksum("g".repeat(64)))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new Checksum(null)).isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★ 大小：0–2147483648（2 GiB），配置只能收紧")
    void 大小与库层一致() {
        assertThat(latestBlock("ck_artifact_size"))
                .contains("size_bytes >= 0")
                .contains("size_bytes <= 2147483648");
        assertThat(SizeBytes.HARD_MAX).isEqualTo(2147483648L);

        assertThatCode(() -> new SizeBytes(0)).doesNotThrowAnyException();
        assertThatCode(() -> new SizeBytes(SizeBytes.HARD_MAX)).doesNotThrowAnyException();
        assertThatThrownBy(() -> new SizeBytes(-1)).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new SizeBytes(SizeBytes.HARD_MAX + 1))
                .isInstanceOf(NexoraException.class);

        SizeBytes configured = SizeBytes.of(1024L);
        assertThatCode(() -> configured.requireWithin(1024L)).doesNotThrowAnyException();
        assertThatThrownBy(() -> configured.requireWithin(1023L))
                .as("配置上限只能收紧 —— 它是租户级配额，不是库层那条硬上限")
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★ 状态两态：AVAILABLE / DELETED；EXPIRED 不是状态（派生值）")
    void 状态与库层一致() {
        Set<String> library = inList("ck_artifact_status");
        assertThat(names(ArtifactStatus.values())).isEqualTo(library);
        assertThat(library)
                .as("⚠️ 过期不是状态：它是 created_at + 保留期算出来的派生值")
                .containsExactlyInAnyOrder("AVAILABLE", "DELETED");
        assertThat(ArtifactStatus.DELETED.isTerminal()).isTrue();
        assertThat(ArtifactStatus.AVAILABLE.isTerminal()).isFalse();
        assertThat(read(MIGRATION))
                .as("库里不许出现 EXPIRED 这个取值 —— 它是派生值，落库就会与保留期打架")
                .doesNotContain("'EXPIRED'");
    }

    @Test
    @DisplayName("★ 文件类型：7 种，且与 FileType 同源（parse 大小写不敏感）")
    void 文件类型与库层一致() {
        Set<String> library = inList("ck_artifact_file_type");
        assertThat(names(FileType.values())).isEqualTo(library);
        assertThat(library)
                .containsExactlyInAnyOrder("JAR", "ZIP", "TAR", "BINARY", "APK", "DEB", "RPM");
        assertThat(latestBlock("ck_artifact_file_type"))
                .as("可空：OCI 制品没有文件类型")
                .contains("file_type IS NULL");

        assertThat(FileType.parseOrNull("jar")).isEqualTo(FileType.JAR);
        assertThat(FileType.parseOrNull("  Apk ")).isEqualTo(FileType.APK);
        assertThat(FileType.parseOrNull(null)).isNull();
        assertThat(FileType.parseOrNull("  ")).isNull();
        assertThatThrownBy(() -> FileType.parseOrNull("EXE"))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★ 存储键形状：无空白 / 无控制字符 / 非空白串")
    void 存储键形状与库层一致() {
        assertThat(latestBlock("ck_artifact_storage_key_shape"))
                .contains("storage_key IS NULL")
                .contains("storage_key !~ '[[:space:][:cntrl:]]'")
                .contains("btrim(storage_key) <> ''");
    }

    // ──────────────────────────────────────────────── 双向不变式

    @Test
    @DisplayName("★★★ 载荷矩阵：128 格穷举（2 类型 × 2⁶ 列组合），库层解析结果 == 领域层可产出")
    void 载荷矩阵与库层一致() {
        List<Clause> clauses = clauses("ck_artifact_payload_shape");
        assertThat(clauses)
                .as("必须是两个分支：FILE 与 OCI")
                .hasSize(2);

        int checked = 0;
        for (String kind : List.of("FILE", "OCI")) {
            for (int mask = 0; mask < 64; mask++) {
                Map<String, Boolean> present = new LinkedHashMap<>();
                for (int index = 0; index < PAYLOAD_COLUMNS.size(); index++) {
                    present.put(PAYLOAD_COLUMNS.get(index), (mask & (1 << index)) != 0);
                }
                boolean libraryAccepts = clauses.stream().anyMatch(c -> c.accepts(kind, present));
                boolean domainProducible = domainProducible(kind, present);
                assertThat(domainProducible)
                        .as(
                                "⚠️ %s / %s：库层%s，领域层%s —— 两边必须同判据",
                                kind,
                                present,
                                libraryAccepts ? "放行" : "拒绝",
                                domainProducible ? "可产出" : "造不出")
                        .isEqualTo(libraryAccepts);
                checked++;
            }
        }
        assertThat(checked).isEqualTo(2 * 64);

        // 领域层真正跑一遍四条路径（矩阵是「理论上可产出」，这里是「实际跑得通」）
        ArtifactRepository fileRepo = 已落库仓库(ArtifactKind.FILE);
        ArtifactRepository ociRepo = 已落库仓库(ArtifactKind.OCI);

        Artifact file =
                Artifact.register(
                        fileRepo, "1.0.0", ArtifactKind.FILE, "JAR", "t7/2026/10/x.jar", SHA256,
                        1024L, null, null, null, SizeBytes.HARD_MAX, NOW);
        assertThat(file.kind()).isEqualTo(ArtifactKind.FILE);
        assertThat(file.fileType()).isEqualTo(FileType.JAR);
        assertThat(file.oci()).isNull();
        assertThat(file.status()).isEqualTo(ArtifactStatus.AVAILABLE);

        Artifact oci =
                Artifact.register(
                        ociRepo, "1.0.0", ArtifactKind.OCI, null, null, SHA256, 1024L,
                        new OciCoordinate("harbor.example.com", "team", "api", "1.0.0"),
                        null, null, SizeBytes.HARD_MAX, NOW);
        assertThat(oci.fileType()).isNull();
        assertThat(oci.storageKey()).isNull();
        assertThat(oci.oci().tag()).isEqualTo("1.0.0");

        assertThatThrownBy(
                        () ->
                                Artifact.register(
                                        fileRepo, "1.0.0", ArtifactKind.FILE, null, "k", SHA256,
                                        1L, null, null, null, SizeBytes.HARD_MAX, NOW))
                .as("FILE 缺文件类型 ⇒ 库层会拒")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(
                        () ->
                                Artifact.register(
                                        fileRepo, "1.0.0", ArtifactKind.FILE, "JAR", null, SHA256,
                                        1L, null, null, null, SizeBytes.HARD_MAX, NOW))
                .as("FILE 缺存储键 ⇒ 库层会拒")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(
                        () ->
                                Artifact.register(
                                        fileRepo, "1.0.0", ArtifactKind.FILE, "JAR", "k", SHA256,
                                        1L,
                                        new OciCoordinate("h", "p", "r", "t"),
                                        null, null, SizeBytes.HARD_MAX, NOW))
                .as("FILE 带 OCI 坐标 ⇒ 库层会拒，且那个孤立字段永远不会被清理")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(
                        () ->
                                Artifact.register(
                                        ociRepo, "1.0.0", ArtifactKind.OCI, "JAR", "k", SHA256,
                                        1L, new OciCoordinate("h", "p", "r", "t"),
                                        null, null, SizeBytes.HARD_MAX, NOW))
                .as("OCI 带文件类型 / 存储键 ⇒ 库层会拒（字节在 Harbor 里，本模块不该有键）")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(
                        () ->
                                Artifact.register(
                                        fileRepo, "1.0.0", ArtifactKind.OCI, null, null, SHA256,
                                        1L, new OciCoordinate("h", "p", "r", "t"),
                                        null, null, SizeBytes.HARD_MAX, NOW))
                .as("类型必须与仓库一致（不变式 5）")
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★★ 删除形状：status 与 deleted_at 双向（OR 对偶，四格穷举）")
    void 删除形状与库层一致() {
        String block = latestBlock("ck_artifact_deleted_shape");
        assertThat(block)
                .contains("(status = 'DELETED' AND deleted_at IS NOT NULL)")
                .contains("(status = 'AVAILABLE' AND deleted_at IS NULL)");

        for (String status : List.of("AVAILABLE", "DELETED")) {
            for (boolean hasDeletedAt : List.of(Boolean.TRUE, Boolean.FALSE)) {
                boolean libraryAccepts =
                        ("DELETED".equals(status) && hasDeletedAt)
                                || ("AVAILABLE".equals(status) && !hasDeletedAt);
                assertThat(libraryAccepts)
                        .as("%s / deletedAt=%s", status, hasDeletedAt)
                        .isEqualTo(("DELETED".equals(status)) == hasDeletedAt);
            }
        }

        Artifact available =
                Artifact.register(
                        已落库仓库(ArtifactKind.FILE), "1.0.0", ArtifactKind.FILE, "JAR", "k",
                        SHA256, 1L, null, null, null, SizeBytes.HARD_MAX, NOW);
        assertThat(available.status()).isEqualTo(ArtifactStatus.AVAILABLE);
        assertThat(available.deletedAt()).isNull();

        Artifact deleted = available.softDelete(NOW.plusSeconds(60));
        assertThat(deleted.status()).isEqualTo(ArtifactStatus.DELETED);
        assertThat(deleted.deletedAt()).isNotNull();
        assertThat(deleted.status().isTerminal() == (deleted.deletedAt() != null))
                .as("库层双条件在领域侧必须镜像成立")
                .isTrue();
        assertThatThrownBy(() -> deleted.softDelete(NOW))
                .as("终态不能再删一次（409）")
                .isInstanceOf(NexoraException.class);
    }

    // ──────────────────────────────────────────────── 结构

    @Test
    @DisplayName("★ 结构：仓库不可删→普通唯一索引；制品软删→部分唯一索引；来源 run 无外键")
    void 结构与迁移纪律() {
        String sql = read(MIGRATION);

        assertThat(sql)
                .as("仓库**不可删**（只停用）⇒ 唯一索引不需要谓词")
                .containsPattern(
                        "CREATE UNIQUE INDEX uk_artifact_repo_name\\s+"
                                + "ON devops\\.artifact_repository \\(tenant_id, name\\);");
        assertThat(sql)
                .as("制品软删后释放版本号 ⇒ 必须带 WHERE deleted_at IS NULL")
                .containsPattern(
                        "CREATE UNIQUE INDEX uk_artifact_version[\\s\\S]*?WHERE deleted_at IS NULL;");
        assertThat(sql)
                .as("⚠️ source_run_id 指向 M14，**跨模块不建外键**（悬空引用由登记时的归属校验兜底）")
                .doesNotContainPattern("source_run_id\\s+BIGINT\\s+REFERENCES");
        assertThat(sql).doesNotContain("${");
    }

    // ──────────────────────────────────────────────── 夹具

    private static ArtifactRepository 仓库(Integer retentionDays, int maxRetentionDays) {
        return ArtifactRepository.create(
                TENANT, "仓库", ArtifactKind.FILE, retentionDays, null, maxRetentionDays, NOW);
    }

    private static ArtifactRepository 已落库仓库(ArtifactKind kind) {
        return ArtifactRepository.restore(
                1L, TENANT, "仓库", kind, 0, null, true, 0L, NOW, NOW);
    }

    /**
     * 「领域层能不能造出这一行」。
     *
     * @param kind    制品类型
     * @param present 六个载荷列是否非空
     * @return 能否产出
     */
    private static boolean domainProducible(String kind, Map<String, Boolean> present) {
        boolean fileType = present.get("file_type");
        boolean storageKey = present.get("storage_key");
        boolean ociAll =
                present.get("oci_registry")
                        && present.get("oci_project")
                        && present.get("oci_repository")
                        && present.get("oci_tag");
        boolean ociAny =
                present.get("oci_registry")
                        || present.get("oci_project")
                        || present.get("oci_repository")
                        || present.get("oci_tag");
        if ("FILE".equals(kind)) {
            return fileType && storageKey && !ociAny;
        }
        if ("OCI".equals(kind)) {
            return !fileType && !storageKey && ociAll;
        }
        return false;
    }

    private static boolean acceptsVersion(String value) {
        try {
            ArtifactVersion.of(value);
            return true;
        } catch (NexoraException expected) {
            return false;
        }
    }

    // ──────────────────────────────────────────────── 解析

    /** 一个 OR 分支：类型 + 必须非空的列 + 必须为空的列。 */
    private record Clause(String kind, Set<String> required, Set<String> forbidden) {

        boolean accepts(String candidateKind, Map<String, Boolean> present) {
            if (!kind.equals(candidateKind)) {
                return false;
            }
            for (String column : required) {
                if (!present.getOrDefault(column, false)) {
                    return false;
                }
            }
            for (String column : forbidden) {
                if (present.getOrDefault(column, false)) {
                    return false;
                }
            }
            return true;
        }
    }

    /**
     * 把载荷约束解析成两个分支。
     *
     * <p>⚠️ <strong>必须从 SQL 解析，不能手抄</strong>（M18 的教训）：手抄的镜像与库层各改各的，
     * 变异打在库层上时镜像不会跟着变 ⇒ 测出来是全绿。
     *
     * @param constraintName 约束名
     * @return 分支列表
     */
    private static List<Clause> clauses(String constraintName) {
        String expression = checkExpression(constraintName);
        String inner = expression.substring(1, expression.length() - 1);
        List<Clause> parsed = new ArrayList<>();
        for (String group : topLevelGroups(inner)) {
            assertThat(group)
                    .as("⚠️ 分支必须是**纯合取**：出现 ` OR ` 时，本解析器只认得 `IS NULL` / "
                            + "`IS NOT NULL` 两种子句，会把 `AND oci_tag IS NULL OR TRUE` "
                            + "读成「oci_tag 必须为空」—— 而库层实际放行一切。"
                            + "解析成功 ≠ 语义正确，所以这里显式禁止")
                    .doesNotContain(" OR ");
            Matcher kind = KIND_EQ.matcher(group);
            assertThat(kind.find()).as("分支里没有 kind 条件：%s", group).isTrue();
            Set<String> required = new LinkedHashSet<>();
            Matcher notNull = NOT_NULL.matcher(group);
            while (notNull.find()) {
                required.add(notNull.group(1));
            }
            Set<String> forbidden = new LinkedHashSet<>();
            Matcher isNull = IS_NULL.matcher(group);
            while (isNull.find()) {
                forbidden.add(isNull.group(1));
            }
            assertThat(required).as("分支 %s 没有必填列", group).isNotEmpty();
            assertThat(forbidden).as("分支 %s 没有必空列", group).isNotEmpty();
            parsed.add(new Clause(kind.group(1), required, forbidden));
        }
        return parsed;
    }

    private static String checkExpression(String constraintName) {
        String block = latestBlock(constraintName);
        int index = block.indexOf("CHECK");
        assertThat(index).as("%s 不是 CHECK 形态", constraintName).isGreaterThanOrEqualTo(0);
        String rest = block.substring(index + "CHECK".length()).trim();
        assertThat(rest).as("%s 的 CHECK 后面不是括号", constraintName).startsWith("(");
        int depth = 0;
        for (int position = 0; position < rest.length(); position++) {
            char ch = rest.charAt(position);
            if (ch == '(') {
                depth++;
            } else if (ch == ')') {
                depth--;
                if (depth == 0) {
                    return rest.substring(0, position + 1);
                }
            }
        }
        throw new AssertionError("括号不配对：" + rest);
    }

    private static List<String> topLevelGroups(String text) {
        List<String> groups = new ArrayList<>();
        int depth = 0;
        int start = -1;
        for (int position = 0; position < text.length(); position++) {
            char ch = text.charAt(position);
            if (ch == '(') {
                if (depth == 0) {
                    start = position;
                }
                depth++;
            } else if (ch == ')') {
                depth--;
                if (depth == 0 && start >= 0) {
                    groups.add(text.substring(start + 1, position));
                    start = -1;
                }
            }
        }
        return groups;
    }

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
        assertThat(literal.find()).as("%s 不是「列 ~ '正则'」形态", constraintName).isTrue();
        return literal.group(1);
    }

    private static Set<String> names(Enum<?>[] values) {
        return Arrays.stream(values)
                .map(Enum::name)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static String latestBlock(String constraintName) {
        Pattern marker =
                Pattern.compile(
                        "(?<!ON\\s)(?<!DROP\\s)CONSTRAINT\\s+"
                                + Pattern.quote(constraintName) + "\\b");
        String sql = read(MIGRATION);
        Matcher matcher = marker.matcher(sql);
        String found = null;
        while (matcher.find()) {
            int start = matcher.start();
            int end = sql.indexOf(';', start);
            int next = sql.indexOf("CONSTRAINT ", start + 1);
            if (next >= 0 && (end < 0 || next < end)) {
                end = next;
            }
            found = sql.substring(start, end < 0 ? sql.length() : end);
        }
        assertThat(found).as("所有迁移里都找不到约束 %s", constraintName).isNotNull();
        return found;
    }

    private static String read(String resource) {
        try (InputStream in =
                ArtifactEnumConsistencyTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertThat(in).as("测试类路径上找不到 %s", resource).isNotNull();
            return stripComments(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    /**
     * 剥掉 {@code --} 行注释（M15 的教训）。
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

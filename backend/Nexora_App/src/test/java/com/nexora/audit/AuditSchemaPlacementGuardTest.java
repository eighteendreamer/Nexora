package com.nexora.audit;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 守卫测试：审计表的 schema 归属必须始终是 {@code audit}（O-14）。
 *
 * <p><strong>为什么需要这个测试</strong>：O-14 的成因是
 * {@code V1__init_schemas.sql} 里同一件事写了两遍且互相矛盾——
 * {@code core} 的注释声称包含「审计（M01-M05）」，而 {@code audit} 的注释写「审计日志归档与检索（M05）」。
 * 项目方拍板归 {@code audit} 之后，风险并没有消失：<strong>下一次有人「顺手统一」
 * 或照抄 M01–M04 的 {@code schema = "core"} 写新实体时，会静默漂回去</strong>，
 * 而单元测试与编译都不会报错。
 *
 * <p>本类<strong>不依赖数据库</strong>，直接扫源码与迁移脚本，是最快的一道闸。
 * 「真实库里对象到底在哪个 schema」由 {@link AuditSchemaPlacementIntegrationTest} 覆盖——
 * 两者互补：本类拦住「写错代码」，集成类拦住「迁移没跑」。
 */
class AuditSchemaPlacementGuardTest {

    /** 仓库根目录：从测试工作目录（backend/Nexora_App）上溯两级。 */
    private static final Path BACKEND_ROOT = Path.of("").toAbsolutePath();
    private static final Path REPO_ROOT = BACKEND_ROOT.getParent().getParent();

    private static final Path AUDIT_MODULE_MAIN =
            REPO_ROOT.resolve("backend/modules/Nexora_Audit/src/main/java");
    private static final Path AUDIT_MIGRATION_DIR =
            REPO_ROOT.resolve("backend/modules/Nexora_Audit/src/main/resources/db/migration/audit");
    private static final Path APP_MIGRATION_DIR =
            REPO_ROOT.resolve("backend/Nexora_App/src/main/resources/db/migration");

    /** 匹配 {@code @Table(value = "audit_xxx", schema = "yyy")}，只取其中两段引号内容。 */
    private static final Pattern TABLE_ANNOTATION =
            Pattern.compile("@Table\\s*\\(([^)]*)\\)", Pattern.DOTALL);

    @Test
    @DisplayName("审计模块的实体：@Table 的 schema 必须是 audit，且表名以 audit 开头")
    void 实体映射的schema必须是audit() throws IOException {
        List<Path> entityFiles;
        try (Stream<Path> walk = Files.walk(AUDIT_MODULE_MAIN)) {
            entityFiles = walk
                    .filter(p -> p.toString().endsWith("Entity.java"))
                    .toList();
        }

        assertThat(entityFiles)
                .as("应能找到审计模块的持久化实体（若为 0，说明目录布局变了，本守卫已失效）")
                .isNotEmpty();

        for (Path file : entityFiles) {
            String source = Files.readString(file, StandardCharsets.UTF_8);
            // 只处理本模块自己的表（audit_ 前缀）；引用其它模块表的实体不在此范围
            if (!source.contains("\"audit_")) {
                continue;
            }
            Matcher matcher = TABLE_ANNOTATION.matcher(source);
            assertThat(matcher.find())
                    .as("%s 应有 @Table 注解", file.getFileName())
                    .isTrue();

            String annotation = matcher.group(1);
            assertThat(annotation)
                    .as("%s 的 @Table 必须指向 audit schema（O-14）。"
                            + "若这张表确实不属于 M05，请先更新本守卫的假设。", file.getFileName())
                    .contains("schema = \"audit\"");
            assertThat(annotation)
                    .as("%s 不应再出现 schema = \"core\"（O-14 迁移后 core 已不含审计表）", file.getFileName())
                    .doesNotContain("schema = \"core\"");
        }
    }

    @Test
    @DisplayName("审计模块源码里不得残留 core.audit_log / core.audit_archive_batch 的字面量")
    void 源码里不得残留core前缀的审计表名() throws IOException {
        List<String> offenders;
        try (Stream<Path> walk = Files.walk(AUDIT_MODULE_MAIN)) {
            offenders = walk
                    .filter(p -> p.toString().endsWith(".java"))
                    .filter(AuditSchemaPlacementGuardTest::mentionsCoreAuditTable)
                    .map(p -> AUDIT_MODULE_MAIN.relativize(p).toString())
                    .toList();
        }

        assertThat(offenders)
                .as("这些文件仍写着 core.audit_* 的表名。"
                        + "注意：`com.nexora.core.audit` 是 Nexora_Core 的 Java 包名，不在此列")
                .isEmpty();
    }

    /**
     * 判断文件里是否出现「core 前缀的审计表名」。
     *
     * <p>刻意锚定 {@code core.audit_log} / {@code core.audit_archive_batch} 这两个具体表名，
     * 而不是宽泛地搜 {@code core.audit}：后者会把 Java 包名
     * {@code com.nexora.core.audit.AuditEvent} 也算成违规，制造大量误报。
     */
    private static boolean mentionsCoreAuditTable(Path file) {
        try {
            String source = Files.readString(file, StandardCharsets.UTF_8);
            return source.contains("core.audit_log") || source.contains("core.audit_archive_batch");
        } catch (IOException e) {
            throw new IllegalStateException("读取失败：" + file, e);
        }
    }

    @Test
    @DisplayName("V503 迁移必须把 schema 注释的矛盾一并修掉（O-14 的根因）")
    void V503必须修正schema注释矛盾() throws IOException {
        Path v503 = AUDIT_MIGRATION_DIR.resolve(
                "V503__move_audit_tables_to_audit_schema.sql");
        assertThat(v503)
                .as("O-14 的迁移脚本应存在")
                .exists();

        String sql = Files.readString(v503, StandardCharsets.UTF_8);

        // core 的注释必须被重发，且不再声称包含审计
        Pattern coreComment = Pattern.compile(
                "COMMENT ON SCHEMA core IS\\s*'([^']*)'\\s*'([^']*)'", Pattern.DOTALL);
        Matcher cm = coreComment.matcher(sql);
        assertThat(cm.find())
                .as("V503 应重发 core schema 的注释——"
                        + "V1 里的原文声称 core 含「审计（M01-M05）」，那正是 O-14 的矛盾源头。"
                        + "V1 已应用不能改（会破坏 Flyway 校验和），只能在新迁移里覆盖")
                .isTrue();
        assertThat(cm.group(1) + cm.group(2))
                .as("V503 重发的 core 注释里不得再声称包含「审计」")
                .doesNotContain("系统、审计");

        // audit 的注释必须点明 M05 与 O-14
        Pattern auditComment = Pattern.compile(
                "COMMENT ON SCHEMA audit IS\\s*'([^']*)'", Pattern.DOTALL);
        Matcher am = auditComment.matcher(sql);
        assertThat(am.find())
                .as("V503 应重发 audit schema 的注释，明确它是 M05 的唯一归属")
                .isTrue();
        assertThat(am.group(1))
                .as("audit 注释应写明 M05")
                .contains("M05");
    }

    @Test
    @DisplayName("V1 必须保持未被改动（改了会破坏 Flyway 校验和，让已迁移环境起不来）")
    void V1不得被改动() throws IOException {
        Path v1 = APP_MIGRATION_DIR.resolve("V1__init_schemas.sql");
        String sql = Files.readString(v1, StandardCharsets.UTF_8);

        // V1 的原始文本必须原样保留——包括那句「自相矛盾」的 core 注释。
        // 这不是「遗漏修正」，而是刻意的：V1 已应用，修改它会破坏校验和。
        // 修正只能通过后续迁移（V503）覆盖。
        assertThat(sql)
                .as("V1 的 core 注释被改动了。V1 已应用于所有既有环境，"
                        + "任何修改都会导致 Flyway 校验和不匹配、应用启动失败。"
                        + "schema 归属的修正应通过新迁移（V503）以 COMMENT ON SCHEMA 覆盖实现")
                .contains("'租户、组织人员、IAM、系统、审计（M01-M05）'");
    }
}

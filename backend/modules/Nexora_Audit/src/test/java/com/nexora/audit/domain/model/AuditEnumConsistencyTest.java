package com.nexora.audit.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.audit.domain.service.SensitiveValueRedactor;
import com.nexora.core.common.exception.NexoraException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 枚举 / 值对象与库层 {@code CHECK} 约束的一致性（M05 的枚举守卫）。
 *
 * <h2>⚠️ 本模块也有「同一约束定义两次」</h2>
 * <p>{@code ck_audit_log_detail_no_secret} 在 {@code V500} 定义过，{@code V502} 又
 * {@code DROP} 后重建（加了「放行已脱敏掩码」的负向先行断言）。
 * 按文件名取会拿到 {@code V500} 的旧版，从而<strong>测不出</strong>
 * 「掩码字面量与 Java 常量是否还一致」——而 V502 存在的全部意义就是这个。
 * 因此本测试按版本顺序扫全部迁移、取最后一次定义。
 *
 * <h2>★★ 最值钱的一条：脱敏掩码在 Java 与 SQL 里各写一遍</h2>
 * <p>{@code SensitiveValueRedactor.MASK}（{@code ***REDACTED***}）被嵌进 {@code V502}
 * 的正则负向先行断言里。两者一旦漂移：应用层把 {@code password=Abc123!} 脱敏成
 * 新的掩码，而库层只认旧掩码 → <strong>每一条已正确脱敏的记录都被拒绝</strong> →
 * 插入失败 → 降级 → 审计记录被丢弃。表现为「脱敏越有效，审计丢得越多」，
 * 且只有真实数据库能发现（这正是 V502 当初的由来）。
 *
 * <h2>★ 三条「哪些状态豁免」的集合守卫</h2>
 * <p>归档批次的三条约束都是「豁免式」写法：
 * <ul>
 *   <li>{@code ck_audit_archive_batch_verified_has_checksum}：{@code status NOT IN (...)} ⇒ 必须有校验和；</li>
 *   <li>{@code ck_audit_archive_batch_detached_has_target}：{@code status NOT IN (...)} ⇒ 必须有导出目标；</li>
 *   <li>{@code ck_audit_log_operator_required}：{@code operator_id IS NOT NULL OR actor_type IN (...)}。</li>
 * </ul>
 * 豁免集合多一个 = 那个状态可以跳过闸门（「删了但没导出目标」= 数据既不在库里也不在任何地方）。
 *
 * <h2>★ 一条「刻意不对称」的守卫</h2>
 * <p>{@code ck_audit_archive_batch_partition_format} 放行 {@code audit_log} 与
 * {@code audit_log_default}，而 {@link ArchivePartitionName} 刻意只接受
 * {@code audit_log_YYYY_MM}。这是<strong>设计决定</strong>（库层要允许运维记录的搬运过程，
 * 应用层归档流程不接受 DEFAULT 分区），不是漂移。用例把这个不对称钉住——
 * 若有人「顺手」放宽值对象，就等于允许归档 DEFAULT 分区。
 */
class AuditEnumConsistencyTest {

    /** 审计日志（分区表，含动作形态与敏感值约束）。 */
    private static final String V500 = "db/migration/audit/V500__audit_log_partitioned.sql";

    /** 归档批次（含三条豁免式约束）。 */
    private static final String V501 = "db/migration/audit/V501__audit_archive_batch.sql";

    /** 重建 {@code ck_audit_log_detail_no_secret}：放行已脱敏掩码。 */
    private static final String V502 = "db/migration/audit/V502__audit_log_detail_secret_allow_mask.sql";

    /** 按版本升序——顺序即语义，后出现的定义覆盖先出现的。 */
    private static final List<String> MIGRATIONS = List.of(V500, V501, V502);

    /** 匹配 {@code IN ( ... )}（含 {@code NOT IN}），跨行也匹配。 */
    private static final Pattern IN_LIST = Pattern.compile("IN\\s*\\(([^)]*)\\)");

    /** 匹配 {@code 'XXX'}。 */
    private static final Pattern QUOTED = Pattern.compile("'([^']*)'");

    /** 匹配 {@code ~ '正则'} / {@code ~* '正则'}。 */
    private static final Pattern REGEX_LITERAL = Pattern.compile("~\\*?\\s*'([^']*)'");

    /** 匹配 {@code = 'XXX'}。 */
    private static final Pattern EQUALS_LITERAL = Pattern.compile("=\\s*'([^']*)'");

    private static final Instant OCCURRED = Instant.parse("2026-10-30T00:00:00Z");

    // ------------------------------------------------------------ 枚举

    @Test
    @DisplayName("AuditResult 的取值集合 == ck_audit_log_result 的 IN 列表（三态）")
    void 审计结果与库层一致() {
        assertThat(names(AuditResult.values()))
                .isEqualTo(inList("ck_audit_log_result"));
        // 三态而不是布尔：DENIED（有人在敲门）与 FAILED（门锁坏了）是不同信号
        assertThat(inList("ck_audit_log_result"))
                .containsExactlyInAnyOrder("SUCCEEDED", "FAILED", "DENIED");
    }

    @Test
    @DisplayName("ActorType 的取值集合 == ck_audit_log_actor_type 的 IN 列表（4 个）")
    void 操作主体类型与库层一致() {
        assertThat(names(ActorType.values()))
                .isEqualTo(inList("ck_audit_log_actor_type"));
    }

    @Test
    @DisplayName("ArchiveBatchStatus 的取值集合 == ck_audit_archive_batch_status 的 IN 列表")
    void 归档批次状态与库层一致() {
        assertThat(names(ArchiveBatchStatus.values()))
                .isEqualTo(inList("ck_audit_archive_batch_status"));
    }

    // ------------------------------------------------------------ 动作形态

    @Test
    @DisplayName("★ AuditAction 正则与 ck_audit_log_action_format 逐串一致")
    void 动作形态与库层一致() {
        assertProbesAgree(
                "ck_audit_log_action_format",
                regexOf("ck_audit_log_action_format"),
                value -> accepts(() -> new AuditAction(value)),
                List.of(
                        // 至少两段
                        "a.b",
                        "iam.user.disable",
                        "a",
                        // 最多五段（1 + 4）
                        "a.b.c.d.e",
                        "a.b.c.d.e.f",
                        // 每段小写字母开头
                        "A.b",
                        "a.B",
                        "a.1b",
                        // 空段与多余点
                        "a.",
                        ".a",
                        "a..b",
                        // 允许段内短横线与数字
                        "ai-agent.model-v2.publish",
                        // 不允许下划线与斜杠
                        "a_b.c",
                        "a/b.c"));
    }

    @Test
    @DisplayName("★ AuditAction.INVALID_VALUE == ck_audit_log_action_format 里显式放行的字面量")
    void 非法动作归一名与库层一致() {
        // 库层写的是 action = '<归一名>' OR action ~ '形态'。
        // 归一名在 Java 与 SQL 各写一遍：常量改了而 SQL 没改 → 归一生效的那一刻
        // 库层就不放行它，于是「越归一越写不进去」。
        Set<String> dbExempt = equalsLiterals("ck_audit_log_action_format");
        assertThat(dbExempt)
                .as("库层显式放行的动作字面量必须恰好是 INVALID_VALUE")
                .containsExactly(AuditAction.INVALID_VALUE);
        assertThat(AuditAction.INVALID.value()).isEqualTo(AuditAction.INVALID_VALUE);
    }

    // ------------------------------------------------------------ 脱敏掩码

    @Test
    @DisplayName("★★ 脱敏掩码 ***REDACTED*** 在 Java 与 V502 的负向先行断言里必须一致")
    void 脱敏掩码与库层一致() {
        String sqlRegex = rawRegex("ck_audit_log_detail_no_secret");

        // 先证明取到的是 V502 的版本（V500 的旧版没有这段负向先行断言）
        assertThat(sqlRegex)
                .as("必须取 V502 重建后的定义（含放行掩码的负向先行断言），不是 V500 的旧版")
                .contains("REDACTED");

        // 正则里 * 被转义成 \*，Java 常量是裸的 ***REDACTED***，逐字符对上才算一致
        String escapedMask = SensitiveValueRedactor.MASK.replace("*", "\\*");
        assertThat(sqlRegex)
                .as(
                        "库层负向先行断言里的掩码必须等于 SensitiveValueRedactor.MASK（%s）。"
                                + "漂移的后果是：应用层脱敏成新掩码，库层只认旧掩码 → "
                                + "每条已脱敏记录都被拒绝 → 审计静默丢失",
                        SensitiveValueRedactor.MASK)
                .contains(escapedMask);

        // 再钉住「掩码后面还挂着明文仍然被拦」这个设计：负向断言后必须紧跟 (?:\s|$)，
        // 否则 password=***REDACTED***abc 会整条放行，成为新的漏网点。
        assertThat(sqlRegex).contains("(?:");

        // 应用层侧：MASK 必须真的是脱敏后的产物（而不是别的常量）
        SensitiveValueRedactor.Result redacted =
                SensitiveValueRedactor.redact("password=Abc123!");
        assertThat(redacted.redacted()).as("这条样例必须真的触发脱敏").isTrue();
        assertThat(redacted.value())
                .as("脱敏结果里必须出现 MASK，否则库层那条断言与本模块的脱敏逻辑无关")
                .contains(SensitiveValueRedactor.MASK);
    }

    // ------------------------------------------------------------ 豁免集合

    @Test
    @DisplayName("★ 操作人豁免集合 == ck_audit_log_operator_required 的 IN 列表")
    void 操作人豁免与库层一致() {
        Set<String> dbExempt = inList("ck_audit_log_operator_required");
        assertThat(dbExempt)
                .as("库层允许「没有操作人」的主体类型")
                .containsExactlyInAnyOrder("SYSTEM", "ANONYMOUS");

        // 领域层：逐一验证「豁免的可以不填、不豁免的必须填」——两侧判定必须同向
        for (ActorType type : ActorType.values()) {
            boolean dbAllows = dbExempt.contains(type.name());
            if (dbAllows) {
                assertThatCode(() -> 记录(type, null))
                        .as("%s 在库层豁免操作人，领域层也必须允许为空", type)
                        .doesNotThrowAnyException();
            } else {
                assertThatThrownBy(() -> 记录(type, null))
                        .as("%s 不在库层豁免列表里，领域层必须拒绝空操作人", type)
                        .isInstanceOf(NexoraException.class);
                assertThatCode(() -> 记录(type, "op-1")).doesNotThrowAnyException();
            }
        }
    }

    @Test
    @DisplayName("★ 校验和豁免集合 == ck_audit_archive_batch_verified_has_checksum 的 IN 列表")
    void 校验和豁免与库层一致() {
        Set<String> dbExempt = inList("ck_audit_archive_batch_verified_has_checksum");
        assertThat(dbExempt)
                .as("「先校验再删」：从 VERIFIED 起必须有校验和与行数")
                .containsExactlyInAnyOrder("PENDING", "FAILED", "EXPORTED");
        assertThat(dbExempt)
                .as("VERIFIED / DETACHED / PURGED 不得豁免——豁免就等于允许删了不知道删了什么")
                .doesNotContain("VERIFIED", "DETACHED", "PURGED");
    }

    @Test
    @DisplayName("★ 导出目标豁免集合 == ck_audit_archive_batch_detached_has_target 的 IN 列表")
    void 导出目标豁免与库层一致() {
        Set<String> dbExempt = inList("ck_audit_archive_batch_detached_has_target");
        assertThat(dbExempt)
                .as("DETACHED 及之后必须有导出目标：「删了但没目标」= 数据既不在库里也不在任何地方")
                .containsExactlyInAnyOrder("PENDING", "FAILED", "EXPORTED", "VERIFIED");
        assertThat(dbExempt).doesNotContain("DETACHED", "PURGED");
    }

    @Test
    @DisplayName("★ 两条豁免集合恰好差一个 VERIFIED —— 闸门是一道一道开的")
    void 两道闸门只差一个状态() {
        Set<String> checksumExempt = inList("ck_audit_archive_batch_verified_has_checksum");
        Set<String> targetExempt = inList("ck_audit_archive_batch_detached_has_target");

        Set<String> onlyInTarget = new LinkedHashSet<>(targetExempt);
        onlyInTarget.removeAll(checksumExempt);
        assertThat(onlyInTarget)
                .as(
                        "导出目标的豁免比校验和只多 VERIFIED 一个："
                                + "校验和是 VERIFIED 的准入条件，导出目标是 DETACHED 的准入条件，"
                                + "两道闸门不能合并也不能乱序")
                .containsExactly("VERIFIED");
    }

    // ------------------------------------------------------------ 分区名

    @Test
    @DisplayName("★ 分区名的刻意不对称：库层放行 DEFAULT，值对象拒绝它")
    void 分区名的不对称是设计决定() {
        String sql = block("ck_audit_archive_batch_partition_format");
        assertThat(sql)
                .as("库层必须放行 audit_log 与 audit_log_default（运维记录的搬运过程）")
                .contains("audit_log(_default)?");

        // 值对象刻意只接受带月份的那一种。放宽它 = 允许归档 DEFAULT 分区，
        // 而 DEFAULT 分区是「忘记预建分区」的兜底容器，语义上不是一个时间段。
        assertThatThrownBy(() -> ArchivePartitionName.of("audit_log_default"))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> ArchivePartitionName.of("audit_log"))
                .isInstanceOf(NexoraException.class);
        assertThat(ArchivePartitionName.of("audit_log_2026_03").value())
                .isEqualTo("audit_log_2026_03");
        // 分区名是动态 SQL 标识符（DETACH / DROP 不能参数化），值对象是唯一注入防线
        assertThatThrownBy(() -> ArchivePartitionName.of("audit_log_2026_03; DROP TABLE core.audit_log"))
                .isInstanceOf(NexoraException.class);
    }

    // ------------------------------------------------------------ 长度

    @Test
    @DisplayName("User-Agent 长度上限 == ck_audit_log_user_agent_length 的 512")
    void 用户代理长度与库层一致() {
        int sqlLimit = lessEqualInt("ck_audit_log_user_agent_length");
        assertThat(AuditLog.MAX_USER_AGENT_LENGTH)
                .as("领域层上限必须等于库层 CHECK 的上界")
                .isEqualTo(sqlLimit);
        assertThat(sqlLimit).isEqualTo(512);
    }

    // ------------------------------------------------------------ 夹具

    private static AuditLog 记录(ActorType type, String operatorId) {
        return AuditLog.append(
                OCCURRED,
                AuditTenant.PLATFORM,
                type,
                operatorId,
                new AuditAction("iam.user.disable"),
                "user",
                "1",
                AuditResult.SUCCEEDED,
                false,
                AuditDetail.EMPTY,
                null,
                null,
                null);
    }

    // ------------------------------------------------------------ 解析

    /**
     * 逐个探针断言「领域层判定 == 库层正则判定」。
     *
     * @param constraintName 约束名
     * @param db             库层正则
     * @param domain         领域层判定
     * @param probes         探针
     */
    private static void assertProbesAgree(
            String constraintName,
            Pattern db,
            Function<String, Boolean> domain,
            List<String> probes) {
        for (String probe : probes) {
            boolean dbAccepts = db.matcher(probe).matches();
            assertThat(domain.apply(probe))
                    .as(
                            "%s：\"%s\" 领域层与库层判定不一致（库层正则 %s）。"
                                    + "领域层放行而库层拒绝 = 用户看到 500；反之 = 合法输入被 400",
                            constraintName, probe, db.pattern())
                    .isEqualTo(dbAccepts);
        }
    }

    /**
     * 执行一次构造，返回是否被接受。
     *
     * @param construction 构造动作
     * @return 构造成功返回 {@code true}
     */
    private static boolean accepts(Runnable construction) {
        try {
            construction.run();
            return true;
        } catch (NexoraException e) {
            return false;
        }
    }

    /**
     * 取 {@code IN (...)} 列表。
     *
     * @param constraintName 约束名
     * @return 字符串值集合
     */
    private static Set<String> inList(String constraintName) {
        Matcher list = IN_LIST.matcher(latestBlock(constraintName));
        assertThat(list.find())
                .as("%s 不是 IN (...) 形态，解析器需要更新", constraintName)
                .isTrue();
        Matcher quoted = QUOTED.matcher(list.group(1));
        Set<String> values = new LinkedHashSet<>();
        while (quoted.find()) {
            values.add(quoted.group(1));
        }
        assertThat(values).as("%s 的 IN 列表解析为空", constraintName).isNotEmpty();
        return values;
    }

    /**
     * 取全部 {@code = 'XXX'} 字面量。
     *
     * @param constraintName 约束名
     * @return 字面量集合
     */
    private static Set<String> equalsLiterals(String constraintName) {
        Matcher matcher = EQUALS_LITERAL.matcher(latestBlock(constraintName));
        Set<String> values = new LinkedHashSet<>();
        while (matcher.find()) {
            values.add(matcher.group(1));
        }
        assertThat(values).as("%s 里没有 = 'XXX' 形态", constraintName).isNotEmpty();
        return values;
    }

    /**
     * 取 {@code ~ '正则'} 的原始字面量（不要求锚点，且处理跨行字符串拼接）。
     *
     * <p>两处特殊之处：
     * <ul>
     *   <li>{@code ck_audit_log_detail_no_secret} 用的是「包含匹配 + 负向先行断言」，
     *       本来就不该有 {@code ^...$}，不能套 {@link #regexOf} 的锚点断言；</li>
     *   <li>它的正则被<strong>拆成两段相邻字符串字面量</strong>写在不同行上，
     *       PostgreSQL 会把它们拼起来。只取第一段会得到半条正则，
     *       于是「掩码字面量是否一致」这条根本比不到。</li>
     * </ul>
     *
     * @param constraintName 约束名
     * @return 拼接后的正则字面量
     */
    private static String rawRegex(String constraintName) {
        String block = latestBlock(constraintName);
        Matcher operator = Pattern.compile("~\\*?\\s*'").matcher(block);
        assertThat(operator.find())
                .as("%s 不是「列 ~ '正则'」形态，解析器需要更新", constraintName)
                .isTrue();

        Matcher quoted = QUOTED.matcher(block.substring(operator.start()));
        StringBuilder concatenated = new StringBuilder();
        while (quoted.find()) {
            concatenated.append(quoted.group(1));
        }
        assertThat(concatenated.length())
                .as("%s 的正则字面量解析为空", constraintName)
                .isPositive();
        return concatenated.toString();
    }

    /**
     * 取 {@code ~ '正则'} 并编译。
     *
     * @param constraintName 约束名
     * @return 库层正则
     */
    private static Pattern regexOf(String constraintName) {
        Matcher literal = REGEX_LITERAL.matcher(latestBlock(constraintName));
        assertThat(literal.find())
                .as("%s 不是「列 ~ '正则'」形态，解析器需要更新", constraintName)
                .isTrue();
        String regex = literal.group(1);
        assertThat(regex)
                .as("%s 的正则必须自带锚点，否则 ~ 会变成包含匹配", constraintName)
                .startsWith("^")
                .endsWith("$");
        return Pattern.compile(regex);
    }

    /**
     * 取 {@code <= N} 的整数。
     *
     * @param constraintName 约束名
     * @return 上界
     */
    private static int lessEqualInt(String constraintName) {
        Matcher matcher =
                Pattern.compile("<=\\s*(\\d+)").matcher(latestBlock(constraintName));
        assertThat(matcher.find())
                .as("%s 里没有 <= N 形态", constraintName)
                .isTrue();
        return Integer.parseInt(matcher.group(1));
    }

    /**
     * 截取某个约束<strong>最后一次</strong>定义的语句块。
     *
     * @param constraintName 约束名
     * @return 约束片段
     */
    private static String latestBlock(String constraintName) {
        String marker = "CONSTRAINT " + constraintName;
        String block = null;
        for (String migration : MIGRATIONS) {
            String sql = read(migration);
            int start = sql.lastIndexOf(marker);
            if (start < 0) {
                continue;
            }
            int next = sql.indexOf("CONSTRAINT ", start + marker.length());
            block = next < 0 ? sql.substring(start) : sql.substring(start, next);
        }
        assertThat(block)
                .as("所有迁移里都找不到约束 %s，检查 MIGRATIONS 清单是否漏了文件", constraintName)
                .isNotNull();
        return block;
    }

    /**
     * 截取某个约束的语句块（单文件版本）。
     *
     * @param constraintName 约束名
     * @return 约束片段
     */
    private static String block(String constraintName) {
        return latestBlock(constraintName);
    }

    /**
     * 读测试类路径上的迁移文件。
     *
     * @param resource 相对类路径的位置
     * @return 文件内容
     */
    private static String read(String resource) {
        try (InputStream in =
                AuditEnumConsistencyTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertThat(in).as("测试类路径上找不到 %s", resource).isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * 枚举常量的 {@code name()} 集合。
     *
     * @param values 枚举常量
     * @return 名称集合
     */
    private static <E extends Enum<E>> Set<String> names(E[] values) {
        return Arrays.stream(values)
                .map(Enum::name)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }
}

package com.nexora.deployment.domain.model;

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
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 枚举 / 值对象与库层 {@code CHECK} 约束的一致性（M15 的枚举守卫）。
 *
 * <h2>★★ 最值钱的一条：{@code ck_deploy_release_failed_stage} 里那句 {@code IS NOT NULL} 不能省</h2>
 * <p>约束原本写成 {@code status IN ('FAILED','ROLLED_BACK') AND failed_stage IN (...)}。
 * {@code CHECK} <strong>只在表达式为 FALSE 时判违反</strong>；而 {@code failed_stage} 为
 * {@code NULL} 时 {@code failed_stage IN (...)} 求值是 <strong>NULL</strong>（不是 FALSE），
 * 于是 {@code NULL OR false} = {@code NULL} ⇒ <strong>整条约束通过</strong>。
 * 也就是说「FAILED 但没写失败阶段」这种矛盾行会被库层接受，界面照常渲染成
 * 「失败了，但不知道在哪一步」。迁移里因此显式补了 {@code failed_stage IS NOT NULL}。
 *
 * <p>本测试把这一句当成<strong>必测项</strong>：删掉它，{@link #失败阶段形状与库层一致()} 立刻红。
 *
 * <h2>★ 第二值钱：{@code ck_deploy_release_approval_shape} 的 {@code CANCELLED} 分支刻意不约束</h2>
 * <p>取消可能来自 {@code PENDING_APPROVAL}（没批过，两个审批列都空）也可能来自
 * {@code APPROVED}（NORMAL 环境免审批后取消，两个审批列都有值）。两个方向都合法，
 * 所以这一支<strong>一个列都不约束</strong> —— 解析出来的子句是空集对空集，
 * 放行组合数是 {@code 2^2 = 4}。写成「必须为空」会误拒 NORMAL 环境的取消。
 *
 * <h2>★ 第三值钱：并发闸门谓词必须 == {@code ReleaseStatus.isActive()}</h2>
 * <p>{@code uk_deployment_release_active} 的 {@code WHERE status IN (...)} 是「同一目标同时至多一条
 * 活跃发布」的唯一执行者。谓词比 {@code isActive()} <strong>宽</strong> ⇒ 合法发布被误拒（409）；
 * <strong>窄</strong> ⇒ 两条发布同时跑在同一台机器上。
 *
 * <h2>⚠️ 两处「库层单侧」，如实登记</h2>
 * <p>① {@code markFailed(null)} / {@code markRolledBack(null)} 领域层不拦，库层会拒 —— 三个调用点
 * （{@code DeployExecutionService}）都保证非 {@code null}，因此<strong>不可达</strong>，库层是兜底。
 * <p>② {@code operator}（{@code requested_by} / {@code approved_by}）<strong>两侧都不校验非空白</strong>：
 * 库层只有 {@code IS NOT NULL}。没有可比对象，不编假守卫。
 */
class DeploymentEnumConsistencyTest {

    private static final String V1500 = "db/migration/deployment/V1500__deployment_core.sql";

    /** 按版本升序——顺序即语义，后出现的定义覆盖先出现的。 */
    private static final List<String> MIGRATIONS = List.of(V1500);

    /** 发布单的五条形状约束（每条都按状态分支）。 */
    private static final List<String> RELEASE_SHAPES =
            List.of(
                    "ck_deploy_release_approval_shape",
                    "ck_deploy_release_reject_shape",
                    "ck_deploy_release_start_shape",
                    "ck_deploy_release_finish_shape",
                    "ck_deploy_release_failed_stage");

    private static final Pattern IN_LIST = Pattern.compile("IN\\s*\\(([^)]*)\\)");
    private static final Pattern QUOTED = Pattern.compile("'([^']*)'");
    private static final Pattern REGEX_LITERAL = Pattern.compile("~\\*?\\s*'([^']*)'");
    private static final Pattern BETWEEN_INT = Pattern.compile("BETWEEN\\s+(\\d+)\\s+AND\\s+(\\d+)");
    private static final Pattern NOT_NULL_COLUMN = Pattern.compile("(\\w+)\\s+IS NOT NULL");
    private static final Pattern NULL_COLUMN = Pattern.compile("(\\w+)\\s+IS NULL");

    /** 分支的状态锚点：{@code status = 'X'} / {@code status <> 'X'} / {@code status [NOT] IN (...)}。 */
    private static final Pattern STATUS_EQUALS = Pattern.compile("status = '([A-Z][A-Z_]*)'");

    private static final Pattern STATUS_NOT_EQUALS = Pattern.compile("status <> '([A-Z][A-Z_]*)'");
    private static final Pattern STATUS_IN = Pattern.compile("status IN \\(([^)]*)\\)");
    private static final Pattern STATUS_NOT_IN = Pattern.compile("status NOT IN \\(([^)]*)\\)");

    private static final Instant NOW = DeployFixtures.NOW;

    // ──────────────────────────────────────────────── 环境 / 目标

    @Test
    @DisplayName("★ 环境名与目标名共用同一条形状规则（trim 后非空、无首尾空白、无控制字符）")
    void 名称形状与库层一致() {
        String rule = "btrim(name) <> '' AND btrim(name) = name AND name !~ '[[:cntrl:]]'";
        assertThat(latestBlock("ck_deploy_env_name_shape")).contains(rule);
        assertThat(latestBlock("ck_deploy_target_name_shape"))
                .as("两张表的名称规则必须逐字相同 —— 否则「环境能建、目标建不了」")
                .contains(rule);

        assertThatCode(() -> EnvironmentName.of("a".repeat(64))).doesNotThrowAnyException();
        assertThatThrownBy(() -> EnvironmentName.of("a".repeat(65)))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> EnvironmentName.of("   ")).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> EnvironmentName.of("a\u0001b"))
                .as("控制字符会进日志与审计 —— 库层 [[:cntrl:]] 与领域层同集合")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> EnvironmentName.of("a\u007Fb")).isInstanceOf(NexoraException.class);

        assertThat(EnvironmentName.of("  prod  ").value())
                .as("领域层 trim 之后才是库层看到的值 ⇒ btrim(name) = name 恒成立")
                .isEqualTo("prod");
        assertThat(TargetName.of(" web ").value()).isEqualTo("web");
    }

    @Test
    @DisplayName("★ 保护级别：环境列与发布快照两处同源，默认 NORMAL")
    void 保护级别与库层一致() {
        assertThat(inList("ck_deploy_env_protection")).isEqualTo(names(ProtectionLevel.values()));
        assertThat(inList("ck_deploy_release_protection"))
                .as("发布上的 protection_snapshot 是同一套值 —— 快照列若少了 PROTECTED，"
                        + "「这条发布当初需要审批」就记不下来")
                .isEqualTo(names(ProtectionLevel.values()));
        assertThat(names(ProtectionLevel.values())).containsExactlyInAnyOrder("NORMAL", "PROTECTED");

        assertThat(read(V1500))
                .containsPattern("protection_level\\s+VARCHAR\\(16\\)\\s+NOT NULL DEFAULT 'NORMAL'");
        assertThat(DeployEnvironment.create(1L, "prod", null, null, NOW).protectionLevel())
                .as("不传级别 = NORMAL（与库层列默认值一致）")
                .isEqualTo(ProtectionLevel.NORMAL);

        assertThat(ProtectionLevel.PROTECTED.requiresApproval()).isTrue();
        assertThat(ProtectionLevel.NORMAL.requiresApproval()).isFalse();
        assertThat(ProtectionLevel.parseOrNull(" PROTECTED ")).isEqualTo(ProtectionLevel.PROTECTED);
        assertThatThrownBy(() -> ProtectionLevel.parseOrNull("STRICT"))
                .as("未知级别必须在 400 拦下，不能落到库层变 500")
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★ 部署目录：绝对路径 / 禁 .. / 禁换行 / 限长 512（两侧边界都测）")
    void 部署目录形状与库层一致() {
        assertThat(latestBlock("ck_deploy_target_path_shape"))
                .contains("deploy_path ~ '^/'")
                .contains("deploy_path !~ '\\.\\.'")
                .contains("position(chr(10) in deploy_path) = 0")
                .contains("position(chr(13) in deploy_path) = 0")
                .contains("length(deploy_path) <= 512");

        String 满 = "/" + "a".repeat(511);
        assertThat(满).hasSize(512);
        assertThatCode(() -> new TargetPath(满))
                .as("恰好 512 字符必须被接受（库层放行它）")
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> new TargetPath(满 + "a")).isInstanceOf(NexoraException.class);

        assertThatThrownBy(() -> new TargetPath("srv/app"))
                .as("相对路径会被拼进 shell 命令")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new TargetPath("/srv/../etc"))
                .as("上跳是部署脚本越权的第一入口")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new TargetPath("/srv/a\nb"))
                .as("换行会把一条命令拆成两条")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new TargetPath("/srv/a\rb")).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new TargetPath("  ")).isInstanceOf(NexoraException.class);

        assertThat(new TargetPath("/srv/app ").value())
                .as("领域层不 trim 路径（库层也不拦末尾空格）—— 如实记录现状")
                .isEqualTo("/srv/app ");
    }

    @Test
    @DisplayName("★ 命令上限 4096 与库层同源；必填非空白、可选空则写 NULL")
    void 命令形状与库层一致() {
        assertThat(latestBlock("ck_deploy_target_deploy_command"))
                .contains("btrim(deploy_command) <> ''")
                .contains("length(deploy_command) <= 4096");
        assertThat(DeployCommand.HARD_MAX_LENGTH).isEqualTo(4096);

        String block = latestBlock("ck_deploy_target_optional_commands");
        for (String column :
                List.of("pre_check_command", "backup_command", "health_check_command", "rollback_command")) {
            assertThat(block).as("%s 必须受同一条规则约束", column).contains(column);
        }
        Matcher 上限 = Pattern.compile("<= 4096").matcher(block);
        int 命中 = 0;
        while (上限.find()) {
            命中++;
        }
        assertThat(命中).as("四个可选命令各一条上限").isEqualTo(4);

        assertThatCode(() -> DeployCommand.required("a".repeat(4096), "部署命令", 4096))
                .as("恰好 4096 字符必须被接受")
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> DeployCommand.required("a".repeat(4097), "部署命令", 4096))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> DeployCommand.required("   ", "部署命令", 4096))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> DeployCommand.required("a".repeat(4097), "部署命令", 99_999))
                .as("配置的上限只能收窄、不能放大 —— 否则写进 4097 字符，库层拒 = 500")
                .isInstanceOf(NexoraException.class);

        assertThat(DeployCommand.optional("   ", "备份命令", 4096))
                .as("空白可选命令写 NULL，不是写空串")
                .isNull();
        assertThat(DeployCommand.optional(null, "备份命令", 4096)).isNull();
        // ⚠️ 刻意不对称：PG 的 btrim 只去空格，"\t" 库层放行；领域层 isBlank 拒它 ⇒ 更严 = 400
        assertThat(DeployCommand.optional("\t", "备份命令", 4096))
                .as("领域层把「只有一个制表符」当空 —— 库层 btrim 不管它（方向安全）")
                .isNull();
    }

    @Test
    @DisplayName("★★ 健康检查参数：库层区间 1–10 / 1–60，领域层还要求总耗时 ≤ 300（更严 = 400）")
    void 健康检查参数与库层一致() {
        Matcher 区间 = BETWEEN_INT.matcher(latestBlock("ck_deploy_target_health_params"));
        assertThat(区间.find()).isTrue();
        assertThat(区间.group(1)).as("重试次数下界").isEqualTo("1");
        assertThat(区间.group(2)).as("重试次数上界").isEqualTo("10");
        assertThat(区间.find()).isTrue();
        assertThat(区间.group(1)).as("间隔下界").isEqualTo("1");
        assertThat(区间.group(2)).as("间隔上界").isEqualTo("60");

        assertThat(TargetLimits.HARD_MAX_RETRIES).isEqualTo(10);
        assertThat(TargetLimits.HARD_MAX_INTERVAL_SECONDS).isEqualTo(60);
        assertThat(DeployTarget.DEFAULT_HEALTH_RETRIES).isEqualTo(3);
        assertThat(DeployTarget.DEFAULT_HEALTH_INTERVAL_SECONDS).isEqualTo(5);
        assertThat(columnDefault("deployment_target", "health_check_retries"))
                .as("库层列默认值必须等于领域默认值 —— 否则「不填」在两侧得到不同的值")
                .isEqualTo(DeployTarget.DEFAULT_HEALTH_RETRIES);
        assertThat(columnDefault("deployment_target", "health_check_interval_seconds"))
                .isEqualTo(DeployTarget.DEFAULT_HEALTH_INTERVAL_SECONDS);

        TargetLimits limits = TargetLimits.defaults();
        for (int retries = 1; retries <= 10; retries++) {
            for (int interval = 1; interval <= 60; interval++) {
                final int 重试 = retries;
                final int 间隔 = interval;
                long total =
                        (long) 重试
                                * (DeployTarget.HEALTH_CHECK_ATTEMPT_TIMEOUT_SECONDS + 间隔);
                boolean expected = total <= limits.maxHealthCheckTotalSeconds();
                assertThat(accepts(() -> 目标(重试, 间隔)))
                        .as(
                                "retries=%d interval=%d 总耗时 %d 秒（上限 %d）：接受性必须由总耗时决定",
                                重试, 间隔, total, limits.maxHealthCheckTotalSeconds())
                        .isEqualTo(expected);
            }
        }

        // 库层放行但领域层拒绝 —— 方向安全（400 而不是 500）
        assertThat(accepts(() -> 目标(10, 60)))
                .as("10 × (30+60) = 900 秒 > 300 秒上限")
                .isFalse();
        assertThat(accepts(() -> 目标(0, 5))).isFalse();
        assertThat(accepts(() -> 目标(11, 5))).isFalse();
        assertThat(accepts(() -> 目标(3, 0))).isFalse();
        assertThat(accepts(() -> 目标(3, 61))).isFalse();

        TargetLimits clamped = new TargetLimits(99_999, 999, 999, 99_999);
        assertThat(clamped.maxCommandLength()).isEqualTo(4096);
        assertThat(clamped.maxHealthCheckRetries()).isEqualTo(10);
        assertThat(clamped.maxHealthCheckIntervalSeconds()).isEqualTo(60);
        assertThat(clamped.maxHealthCheckTotalSeconds()).isEqualTo(300);
    }

    // ──────────────────────────────────────────────── 发布

    @Test
    @DisplayName("★ 发布状态：八态与库层一一对应，三组判据自洽")
    void 发布状态与库层一致() {
        assertThat(names(ReleaseStatus.values())).isEqualTo(inList("ck_deploy_release_status"));
        assertThat(ReleaseStatus.values()).hasSize(8);

        Set<String> active = 状态名(ReleaseStatus::isActive);
        Set<String> terminal = 状态名(ReleaseStatus::isTerminal);
        Set<String> executionTerminal = 状态名(ReleaseStatus::isExecutionTerminal);
        assertThat(active).containsExactlyInAnyOrder("PENDING_APPROVAL", "APPROVED", "RUNNING");
        assertThat(executionTerminal).containsExactlyInAnyOrder("SUCCEEDED", "FAILED", "ROLLED_BACK");
        assertThat(active)
                .as("活跃与终态必须互斥 —— 否则并发闸门会把自己刚放行的行又挡住")
                .doesNotContainAnyElementsOf(terminal);

        Set<String> union = new LinkedHashSet<>(active);
        union.addAll(terminal);
        assertThat(union).as("活跃 ∪ 终态必须覆盖全部八态").isEqualTo(names(ReleaseStatus.values()));

        assertThat(ReleaseStatus.parseOrNull(" RUNNING ")).isEqualTo(ReleaseStatus.RUNNING);
        assertThat(ReleaseStatus.parseOrNull("")).isNull();
        assertThatThrownBy(() -> ReleaseStatus.parseOrNull("ARCHIVED"))
                .as("未知状态过滤值必须在 400 拦下")
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★ 发布类型：DEPLOY / ROLLBACK 与库层一致，主阶段随之切换")
    void 发布类型与库层一致() {
        assertThat(names(ReleaseKind.values())).isEqualTo(inList("ck_deploy_release_kind"));
        assertThat(ReleaseKind.DEPLOY.mainStage()).isEqualTo(DeployStage.DEPLOY);
        assertThat(ReleaseKind.ROLLBACK.mainStage()).isEqualTo(DeployStage.ROLLBACK);
        assertThat(ReleaseKind.ROLLBACK.isRollback()).isTrue();
        assertThat(ReleaseKind.DEPLOY.isRollback()).isFalse();
    }

    @Test
    @DisplayName("★★ 版本号正则与库层逐字同源（探针等价：领域接受 == 库层正则接受）")
    void 版本号形状与库层一致() {
        String literal = regexLiteral("ck_deploy_release_version_label");
        assertThat(literal)
                .as("正则必须逐字相同 —— contains 证明不了（`{1,64}`→`{1,65}` 时仍绿）")
                .isEqualTo("^[A-Za-z0-9._+-]{1,64}$");
        // ⚠️ 用 matches() 而不是 find()：PG 的 `~` + `$` 是「串尾」，没有 Java 那种
        //    「末尾换行之前也算」的宽容 ⇒ matches() 才是忠实的等价物。
        Pattern library = Pattern.compile(literal);

        List<String> samples =
                List.of(
                        "1.2.3",
                        "v1.0.0-rc.1+build.5",
                        "a".repeat(64),
                        "a".repeat(65),
                        "",
                        "1.2 3",
                        "1.2/3",
                        "版本1",
                        "1.2.3\n");
        for (String sample : samples) {
            boolean domain = accepts(() -> new VersionLabel(sample));
            boolean 库层 = library.matcher(sample).matches();
            assertThat(domain)
                    .as(
                            "版本号 \"%s\"：领域层接受=%s，库层正则接受=%s（必须一致）",
                            sample.replace("\n", "\\n"), domain, 库层)
                    .isEqualTo(库层);
        }
    }

    @Test
    @DisplayName("★ 制品引用：可空、非空白、≤512、无 ASCII 空白；全角空格方向安全")
    void 制品引用形状与库层一致() {
        assertThat(latestBlock("ck_deploy_release_artifact_ref"))
                .contains("artifact_ref IS NULL")
                .contains("btrim(artifact_ref) <> ''")
                .contains("length(artifact_ref) <= 512")
                .contains("artifact_ref !~ '\\s'");

        Pattern libraryWhitespace = Pattern.compile("\\s");
        assertThat(libraryWhitespace.matcher("a b").find()).isTrue();
        assertThat(libraryWhitespace.matcher("a\u3000b").find())
                .as("PG 的 \\s 是 [[:space:]]，只有 ASCII 空白 ⇒ 全角空格它拦不住")
                .isFalse();

        assertThat(new ArtifactRef(null).present()).isFalse();
        assertThat(new ArtifactRef(null).orEmpty()).isEmpty();
        assertThat(ArtifactRef.of("").present())
                .as("空串归一成 NULL ⇒ 库层的 btrim <> '' 永远打不到")
                .isFalse();

        assertThatThrownBy(() -> ArtifactRef.of("  ")).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> ArtifactRef.of("a b")).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> ArtifactRef.of("a\tb")).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> ArtifactRef.of("a\u3000b"))
                .as("领域层更严（Character.isWhitespace 含全角空格）= 400 安全")
                .isInstanceOf(NexoraException.class);
        assertThatCode(() -> ArtifactRef.of("a".repeat(512))).doesNotThrowAnyException();
        assertThatThrownBy(() -> ArtifactRef.of("a".repeat(513)))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★★ 回滚形状双向：ROLLBACK 必须带 rollback_of，DEPLOY 必须不带")
    void 回滚形状与库层一致() {
        assertThat(latestBlock("ck_deploy_release_rollback_shape"))
                .contains("kind = 'ROLLBACK' AND rollback_of_release_id IS NOT NULL")
                .contains("kind = 'DEPLOY' AND rollback_of_release_id IS NULL");

        assertThatThrownBy(
                        () ->
                                DeploymentRelease.request(
                                        DeployFixtures.fullTarget(),
                                        DeployFixtures.normalEnvironment(),
                                        "1.2.3",
                                        null,
                                        ReleaseKind.ROLLBACK,
                                        null,
                                        "alice",
                                        NOW))
                .as("回滚类不指明被回滚的发布 ⇒ 库层会拒，领域层必须先在 400 拦下")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(
                        () ->
                                DeploymentRelease.request(
                                        DeployFixtures.fullTarget(),
                                        DeployFixtures.normalEnvironment(),
                                        "1.2.3",
                                        null,
                                        ReleaseKind.DEPLOY,
                                        5L,
                                        "alice",
                                        NOW))
                .as("普通部署带被回滚 id ⇒ 自相矛盾的行")
                .isInstanceOf(NexoraException.class);

        DeploymentRelease rollback =
                DeploymentRelease.request(
                        DeployFixtures.fullTarget(),
                        DeployFixtures.normalEnvironment(),
                        "1.2.3",
                        null,
                        ReleaseKind.ROLLBACK,
                        5L,
                        "alice",
                        NOW);
        assertThat(rollback.kind()).isEqualTo(ReleaseKind.ROLLBACK);
        assertThat(rollback.rollbackOfReleaseId()).isEqualTo(5L);
        assertThat(rollback.status())
                .as("NORMAL 环境免审批 ⇒ 直接 APPROVED")
                .isEqualTo(ReleaseStatus.APPROVED);
        assertReleaseRowAccepted(rollback);
    }

    @Test
    @DisplayName("★★ 审批形状三分支：CANCELLED 刻意不约束（两种来源都合法）")
    void 审批形状与库层一致() {
        Map<String, Clause> shape =
                shapeOf("ck_deploy_release_approval_shape", names(ReleaseStatus.values()));
        assertThat(shape.keySet())
                .as("八态必须全部被三条分支覆盖")
                .isEqualTo(names(ReleaseStatus.values()));

        assertThat(shape.get("APPROVED").required())
                .containsExactlyInAnyOrder("approved_by", "approved_at");
        assertThat(shape.get("PENDING_APPROVAL").forbidden())
                .containsExactlyInAnyOrder("approved_by", "approved_at");
        assertThat(shape.get("REJECTED").forbidden())
                .containsExactlyInAnyOrder("approved_by", "approved_at");
        assertThat(shape.get("CANCELLED"))
                .as(
                        "取消可能来自 PENDING_APPROVAL（没批过）也可能来自 APPROVED"
                                + "（NORMAL 免审批后取消）⇒ 一个列都不能约束")
                .isEqualTo(new Clause(Set.of(), Set.of()));

        List<Set<String>> all = subsets(List.of("approved_by", "approved_at"));
        for (Map.Entry<String, Clause> entry : shape.entrySet()) {
            Set<String> required = entry.getValue().required();
            Set<String> forbidden = entry.getValue().forbidden();
            if (!forbidden.isEmpty()) {
                assertThat(required).doesNotContainAnyElementsOf(forbidden);
            }
            List<Set<String>> accepted =
                    all.stream()
                            .filter(present -> present.containsAll(required))
                            .filter(present -> present.stream().noneMatch(forbidden::contains))
                            .toList();
            int optional = 2 - required.size() - forbidden.size();
            assertThat(accepted)
                    .as("%s 必须恰好放行 2^%d 种组合", entry.getKey(), optional)
                    .hasSize(1 << optional);
        }

        // 两个方向的 CANCELLED 都必须被库层放行（这是「刻意不约束」的真正意义）
        assertReleaseRowAccepted(DeployFixtures.pendingRelease("alice").cancel("alice", NOW));
        assertReleaseRowAccepted(DeployFixtures.approvedRelease("alice").cancel("alice", NOW));
    }

    @Test
    @DisplayName("★ 拒绝理由双向：REJECTED 必填非空白，其余必须为空")
    void 拒绝理由形状与库层一致() {
        Map<String, Clause> shape =
                shapeOf("ck_deploy_release_reject_shape", names(ReleaseStatus.values()));
        assertThat(shape.get("REJECTED").required()).containsExactly("reject_reason");
        assertThat(shape.get("APPROVED").forbidden()).containsExactly("reject_reason");

        DeploymentRelease rejected =
                DeployFixtures.pendingRelease("alice").reject("bob", "  配置不对  ", NOW);
        assertThat(rejected.status()).isEqualTo(ReleaseStatus.REJECTED);
        assertThat(rejected.rejectReason())
                .as("领域层 trim 之后落库 ⇒ 库层的 btrim <> '' 恒成立")
                .isEqualTo("配置不对");
        assertThat(rejected.approvedBy()).isNull();
        assertReleaseRowAccepted(rejected);

        assertThatThrownBy(
                        () -> DeployFixtures.pendingRelease("alice").reject("bob", "   ", NOW))
                .as("空白理由 ⇒ 库层会拒，领域层必须先 400")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(
                        () ->
                                DeployFixtures.pendingRelease("alice")
                                        .reject(
                                                "bob",
                                                "x".repeat(
                                                        DeploymentRelease
                                                                        .MAX_REJECT_REASON_LENGTH
                                                                + 1),
                                                NOW))
                .as("上限必须等于 varchar(200)")
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★ 开始时间双向：执行过的四态必有，其余必无（取消只能发生在 RUNNING 之前）")
    void 开始时间形状与库层一致() {
        Map<String, Clause> shape =
                shapeOf("ck_deploy_release_start_shape", names(ReleaseStatus.values()));
        for (String status : List.of("RUNNING", "SUCCEEDED", "FAILED", "ROLLED_BACK")) {
            assertThat(shape.get(status).required()).as("%s 必须有 started_at", status).contains("started_at");
        }
        for (String status : List.of("PENDING_APPROVAL", "APPROVED", "REJECTED", "CANCELLED")) {
            assertThat(shape.get(status).forbidden()).as("%s 必须没有 started_at", status).contains("started_at");
        }

        DeploymentRelease running = DeployFixtures.approvedRelease("alice").markRunning(NOW);
        assertThat(running.startedAt()).isEqualTo(NOW);
        assertThat(running.finishedAt()).isNull();
        assertReleaseRowAccepted(running);

        assertThatThrownBy(() -> running.cancel("alice", NOW))
                .as("执行中的发布不能取消 —— 半成品比跑完更危险")
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★ 结束时间双向：三个执行终态必有，其余必无")
    void 结束时间形状与库层一致() {
        Map<String, Clause> shape =
                shapeOf("ck_deploy_release_finish_shape", names(ReleaseStatus.values()));
        for (String status : List.of("SUCCEEDED", "FAILED", "ROLLED_BACK")) {
            assertThat(shape.get(status).required())
                    .as("%s 必须有 finished_at", status)
                    .contains("finished_at");
        }
        for (String status : List.of("PENDING_APPROVAL", "APPROVED", "RUNNING", "REJECTED", "CANCELLED")) {
            assertThat(shape.get(status).forbidden())
                    .as("%s 必须没有 finished_at", status)
                    .contains("finished_at");
        }

        DeploymentRelease succeeded =
                DeployFixtures.approvedRelease("alice").markRunning(NOW).markSucceeded(NOW);
        assertThat(succeeded.status()).isEqualTo(ReleaseStatus.SUCCEEDED);
        assertThat(succeeded.finishedAt()).isEqualTo(NOW);
        assertThat(succeeded.isTerminal()).isTrue();
        assertReleaseRowAccepted(succeeded);
    }

    @Test
    @DisplayName("★★ 失败阶段：`failed_stage IS NOT NULL` 这一句不能省（NULL 三值逻辑）")
    void 失败阶段形状与库层一致() {
        String block = latestBlock("ck_deploy_release_failed_stage");
        assertThat(block)
                .as(
                        "CHECK 只对 FALSE 判违反：failed_stage 为 NULL 时 `failed_stage IN (...)`"
                                + " 求值为 NULL，`NULL OR false` = NULL ⇒ 整条约束通过")
                .contains("failed_stage IS NOT NULL");

        Matcher 阶段集 = Pattern.compile("failed_stage IN \\(([^)]*)\\)").matcher(block);
        assertThat(阶段集.find()).isTrue();
        assertThat(quoted(阶段集.group(1)))
                .as("发布上记的失败阶段必须与步骤的阶段集合同源")
                .isEqualTo(names(DeployStage.values()));

        Map<String, Clause> shape =
                shapeOf("ck_deploy_release_failed_stage", names(ReleaseStatus.values()));
        assertThat(shape.get("FAILED").required()).contains("failed_stage");
        assertThat(shape.get("ROLLED_BACK").required())
                .as("回滚成功也记「在哪一段失败的」—— 回滚是否成功由 status 表达")
                .contains("failed_stage");
        assertThat(shape.get("SUCCEEDED").forbidden())
                .as("成功必须没有失败阶段")
                .contains("failed_stage");
        assertThat(shape.get("RUNNING").forbidden()).contains("failed_stage");

        DeploymentRelease failed =
                DeployFixtures.approvedRelease("alice")
                        .markRunning(NOW)
                        .markFailed(DeployStage.HEALTH_CHECK, NOW);
        assertThat(failed.status()).isEqualTo(ReleaseStatus.FAILED);
        assertThat(failed.failedStage()).isEqualTo(DeployStage.HEALTH_CHECK);
        assertReleaseRowAccepted(failed);

        DeploymentRelease rolledBack =
                DeployFixtures.approvedRelease("alice")
                        .markRunning(NOW)
                        .markRolledBack(DeployStage.DEPLOY, NOW);
        assertThat(rolledBack.status()).isEqualTo(ReleaseStatus.ROLLED_BACK);
        assertThat(rolledBack.failedStage())
                .as("记的是失败的那一段，不是 ROLLBACK")
                .isEqualTo(DeployStage.DEPLOY);
        assertReleaseRowAccepted(rolledBack);

        // ⚠️ 库层单侧：领域层不拦 null 阶段 ⇒ 会写出库层拒绝的行（500）。
        //    三个调用点（DeployExecutionService）都保证非 null，因此**不可达**；库层是兜底。
        assertThat(accepts(() -> DeployFixtures.approvedRelease("alice").markRunning(NOW).markFailed(null, NOW)))
                .as("现状登记：markFailed(null) 领域层放行（改了就说明有人补了校验，需同步本条）")
                .isTrue();
    }

    @Test
    @DisplayName("★★ 八态状态机产出的每一行都必须被五条形状约束放行")
    void 八态产出行与库层一致() {
        DeploymentRelease pending = DeployFixtures.pendingRelease("alice");
        DeploymentRelease approved = DeployFixtures.approvedRelease("alice");
        Map<ReleaseStatus, DeploymentRelease> rows = new LinkedHashMap<>();
        rows.put(pending.status(), pending);
        rows.put(approved.status(), approved);
        rows.put(ReleaseStatus.RUNNING, approved.markRunning(NOW));
        rows.put(ReleaseStatus.SUCCEEDED, approved.markRunning(NOW).markSucceeded(NOW));
        rows.put(
                ReleaseStatus.FAILED,
                approved.markRunning(NOW).markFailed(DeployStage.HEALTH_CHECK, NOW));
        rows.put(
                ReleaseStatus.ROLLED_BACK,
                approved.markRunning(NOW).markRolledBack(DeployStage.DEPLOY, NOW));
        rows.put(ReleaseStatus.REJECTED, pending.reject("bob", "配置不对", NOW));
        rows.put(ReleaseStatus.CANCELLED, pending.cancel("alice", NOW));

        Set<String> covered = new LinkedHashSet<>();
        rows.keySet().forEach(status -> covered.add(status.name()));
        assertThat(covered)
                .as("八态必须全覆盖 —— 少一个就少测一条库层分支")
                .isEqualTo(names(ReleaseStatus.values()));

        rows.values().forEach(DeploymentEnumConsistencyTest::assertReleaseRowAccepted);
        // CANCELLED 的另一个来源（带审批字段）也必须放行
        assertReleaseRowAccepted(approved.cancel("alice", NOW));
    }

    // ──────────────────────────────────────────────── 步骤

    @Test
    @DisplayName("★ 步骤阶段与状态：两个枚举各自与库层一致")
    void 步骤枚举与库层一致() {
        assertThat(names(DeployStage.values())).isEqualTo(inList("ck_deploy_step_stage"));
        assertThat(names(DeployStepStatus.values())).isEqualTo(inList("ck_deploy_step_status"));
        assertThat(names(DeployStepStatus.values()))
                .containsExactlyInAnyOrder("SUCCEEDED", "FAILED", "SKIPPED");

        assertThat(DeployStage.PRE_CHECK.isBeforeDeploy()).isTrue();
        assertThat(DeployStage.BACKUP.isBeforeDeploy()).isTrue();
        assertThat(DeployStage.DEPLOY.isBeforeDeploy()).isFalse();
        assertThat(DeployStage.HEALTH_CHECK.isBeforeDeploy()).isFalse();
        assertThat(DeployStage.ROLLBACK.isBeforeDeploy()).isFalse();
        assertThat(DeployStepStatus.SUCCEEDED.succeeded()).isTrue();
        assertThat(DeployStepStatus.FAILED.succeeded()).isFalse();
    }

    @Test
    @DisplayName("★★ 跳过形状双向：SKIPPED 无退出码/输出/截断位；其余必须有退出码（输出与截断位自由）")
    void 跳过形状与库层一致() {
        assertThat(latestBlock("ck_deploy_step_skip_shape"))
                .contains(
                        "status = 'SKIPPED' AND exit_code IS NULL AND output IS NULL"
                                + " AND truncated = FALSE")
                .contains("status <> 'SKIPPED' AND exit_code IS NOT NULL");

        Map<String, Clause> shape =
                shapeOf("ck_deploy_step_skip_shape", names(DeployStepStatus.values()));
        assertThat(shape.get("SKIPPED").forbidden())
                .containsExactlyInAnyOrder("exit_code", "output");
        assertThat(shape.get("SUCCEEDED").required()).containsExactly("exit_code");
        assertThat(shape.get("SUCCEEDED").forbidden())
                .as("非跳过的阶段**可以**没有输出（命令不打印任何东西是常态）")
                .isEmpty();

        List<String> columns = List.of("exit_code", "output");
        List<Set<String>> all = subsets(columns);
        for (Map.Entry<String, Clause> entry : shape.entrySet()) {
            Set<String> required = entry.getValue().required();
            Set<String> forbidden = entry.getValue().forbidden();
            List<Set<String>> accepted =
                    all.stream()
                            .filter(present -> present.containsAll(required))
                            .filter(present -> present.stream().noneMatch(forbidden::contains))
                            .toList();
            int optional = columns.size() - required.size() - forbidden.size();
            assertThat(accepted)
                    .as("%s 必须恰好放行 2^%d 种组合", entry.getKey(), optional)
                    .hasSize(1 << optional);
        }

        DeploymentStep skipped = DeploymentStep.skipped(1L, 2L, DeployStage.BACKUP, NOW);
        assertThat(skipped.exitCode()).isNull();
        assertThat(skipped.output()).isNull();
        assertThat(skipped.truncated())
                .as("`truncated = FALSE` 是值约束（不是「列可有可无」）")
                .isFalse();

        assertThatThrownBy(
                        () ->
                                new DeploymentStep(
                                        null, 1L, 2L, DeployStage.BACKUP,
                                        DeployStepStatus.SKIPPED, 0, null, false, NOW, NOW, NOW))
                .as("跳过的阶段不得带退出码")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(
                        () ->
                                new DeploymentStep(
                                        null, 1L, 2L, DeployStage.BACKUP,
                                        DeployStepStatus.SKIPPED, null, "out", false, NOW, NOW, NOW))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(
                        () ->
                                new DeploymentStep(
                                        null, 1L, 2L, DeployStage.BACKUP,
                                        DeployStepStatus.SKIPPED, null, null, true, NOW, NOW, NOW))
                .as("跳过的阶段不得带截断位")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(
                        () ->
                                new DeploymentStep(
                                        null, 1L, 2L, DeployStage.DEPLOY,
                                        DeployStepStatus.SUCCEEDED, null, "out", false, NOW, NOW, NOW))
                .as("已执行的阶段必须带退出码")
                .isInstanceOf(NexoraException.class);

        assertThatCode(
                        () ->
                                new DeploymentStep(
                                        null, 1L, 2L, DeployStage.DEPLOY,
                                        DeployStepStatus.SUCCEEDED, 0, null, true, NOW, NOW, NOW))
                .as("非跳过阶段可以没有输出，也可以被截断")
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("★ 步骤时间单调：finished_at >= started_at（相等合法）")
    void 步骤时间与库层一致() {
        assertThat(latestBlock("ck_deploy_step_time")).contains("finished_at >= started_at");

        assertThatCode(
                        () ->
                                DeploymentStep.succeeded(
                                        1L, 2L, DeployStage.DEPLOY, 0, "ok", false, NOW, NOW))
                .as("零耗时的阶段合法（库层是 >= 不是 >）")
                .doesNotThrowAnyException();
        assertThatThrownBy(
                        () ->
                                DeploymentStep.succeeded(
                                        1L, 2L, DeployStage.DEPLOY, 0, "ok", false,
                                        NOW, NOW.minusSeconds(1)))
                .isInstanceOf(NexoraException.class);
    }

    // ──────────────────────────────────────────────── 索引 / 结构

    @Test
    @DisplayName("★★ 并发闸门谓词 == ReleaseStatus.isActive()（宽了误拒、窄了并发）")
    void 并发闸门与活跃判定一致() {
        Matcher matcher =
                Pattern.compile(
                                "CREATE UNIQUE INDEX uk_deployment_release_active"
                                        + "[\\s\\S]*?WHERE status IN \\(([^)]*)\\)")
                        .matcher(read(V1500));
        assertThat(matcher.find()).as("找不到并发闸门索引").isTrue();
        Set<String> predicate = quoted(matcher.group(1));

        assertThat(predicate)
                .as("闸门放行的状态必须正好是「活跃」—— 多一个误拒合法发布，少一个放过并发")
                .isEqualTo(状态名(ReleaseStatus::isActive));
        assertThat(predicate)
                .containsExactlyInAnyOrder("PENDING_APPROVAL", "APPROVED", "RUNNING");
    }

    @Test
    @DisplayName("★ 结构：跨模块软引用、环境不可删、目标软删释放名字、历史表 append-only、无占位符")
    void 结构与迁移纪律() {
        String sql = read(V1500);
        assertThat(sql)
                .as("server_id 指向 M10 的服务器 —— 跨模块只存 id，不建外键（AGENTS.md）")
                .containsPattern("server_id\\s+BIGINT\\s+NOT NULL\\s*,");
        assertThat(sql)
                .as("模块内部的三条外键必须存在")
                .containsPattern(
                        "environment_id\\s+BIGINT\\s+NOT NULL\\s+"
                                + "REFERENCES devops\\.deployment_environment \\(id\\)")
                .containsPattern(
                        "target_id\\s+BIGINT\\s+NOT NULL\\s+"
                                + "REFERENCES devops\\.deployment_target \\(id\\)")
                .containsPattern(
                        "rollback_of_release_id\\s+BIGINT\\s+"
                                + "REFERENCES devops\\.deployment_release \\(id\\)");

        assertThat(sql)
                .as("环境不可删（02 §2.3）⇒ 唯一索引是全表唯一，不带 deleted_at 谓词")
                .containsPattern(
                        "CREATE UNIQUE INDEX uk_deploy_env_name\\s+"
                                + "ON devops\\.deployment_environment \\(tenant_id, name\\);");
        assertThat(sql)
                .as("目标可软删 ⇒ 唯一索引必须带 WHERE deleted_at IS NULL（否则删过的名字再也用不了）")
                .containsPattern(
                        "CREATE UNIQUE INDEX uk_deploy_target_name[\\s\\S]*?WHERE deleted_at IS NULL;");

        int stepStart = sql.indexOf("CREATE TABLE devops.deployment_step (");
        assertThat(stepStart).as("找不到部署历史建表语句").isNotNegative();
        int stepEnd = sql.indexOf("\n);", stepStart);
        assertThat(stepEnd).isGreaterThan(stepStart);
        String stepDdl = sql.substring(stepStart, stepEnd);
        assertThat(stepDdl)
                .as("历史表 append-only：没有 deleted_at，也没有 version（仓储无 update/delete）")
                .doesNotContain("deleted_at")
                .doesNotContain("version");

        for (String migration : MIGRATIONS) {
            assertThat(read(migration))
                    .as("%s 里出现了「美元符紧跟左花括号」—— Flyway 会当占位符，应用起不来", migration)
                    .doesNotContain("${");
        }
    }

    // ──────────────────────────────────────────────── 夹具

    private static DeployTarget 目标(int retries, int interval) {
        return DeployTarget.create(
                1L,
                11L,
                31L,
                "web",
                "/srv/app",
                null,
                null,
                "echo deploy",
                null,
                null,
                retries,
                interval,
                TargetLimits.defaults(),
                NOW);
    }

    /**
     * 发布行上有值的列。
     *
     * @param release 发布
     * @return 列名集合
     */
    private static Set<String> presentReleaseColumns(DeploymentRelease release) {
        Set<String> present = new LinkedHashSet<>();
        if (release.approvedBy() != null) {
            present.add("approved_by");
        }
        if (release.approvedAt() != null) {
            present.add("approved_at");
        }
        if (release.rejectReason() != null) {
            present.add("reject_reason");
        }
        if (release.startedAt() != null) {
            present.add("started_at");
        }
        if (release.finishedAt() != null) {
            present.add("finished_at");
        }
        if (release.failedStage() != null) {
            present.add("failed_stage");
        }
        return present;
    }

    /**
     * 断言一条发布行能落进库层：五条形状约束里它那个状态的分支必须全部满足。
     *
     * @param release 发布
     */
    private static void assertReleaseRowAccepted(DeploymentRelease release) {
        Set<String> allStatuses = names(ReleaseStatus.values());
        Set<String> present = presentReleaseColumns(release);
        String status = release.status().name();
        for (String constraint : RELEASE_SHAPES) {
            Clause clause = shapeOf(constraint, allStatuses).get(status);
            assertThat(clause).as("%s 没有 %s 分支", constraint, status).isNotNull();
            assertThat(present)
                    .as(
                            "%s：领域层产出的 %s 行必须被库层放行（必填 %s，必空 %s）",
                            constraint, status, clause.required(), clause.forbidden())
                    .containsAll(clause.required());
            if (!clause.forbidden().isEmpty()) {
                assertThat(present).doesNotContainAnyElementsOf(clause.forbidden());
            }
        }
    }

    // ──────────────────────────────────────────────── 解析

    /**
     * 解析一条按状态分支的形状约束。
     *
     * @param constraintName 约束名
     * @param allStatuses    该列的全部合法取值（用于 {@code <>} / {@code NOT IN} 求补集）
     * @return 状态 → 子句
     */
    private static Map<String, Clause> shapeOf(String constraintName, Set<String> allStatuses) {
        Map<String, Clause> result = new LinkedHashMap<>();
        for (String segment : latestBlock(constraintName).split("\\s+OR\\s+\\(")) {
            Set<String> statuses = new LinkedHashSet<>();
            Matcher equals = STATUS_EQUALS.matcher(segment);
            while (equals.find()) {
                statuses.add(equals.group(1));
            }
            Matcher in = STATUS_IN.matcher(segment);
            while (in.find()) {
                statuses.addAll(quoted(in.group(1)));
            }
            Matcher notIn = STATUS_NOT_IN.matcher(segment);
            while (notIn.find()) {
                statuses.addAll(complement(allStatuses, quoted(notIn.group(1))));
            }
            Matcher notEquals = STATUS_NOT_EQUALS.matcher(segment);
            while (notEquals.find()) {
                statuses.addAll(complement(allStatuses, Set.of(notEquals.group(1))));
            }
            if (statuses.isEmpty()) {
                continue;
            }
            Set<String> required = new LinkedHashSet<>();
            Matcher notNull = NOT_NULL_COLUMN.matcher(segment);
            while (notNull.find()) {
                required.add(notNull.group(1));
            }
            Set<String> forbidden = new LinkedHashSet<>();
            Matcher isNull = NULL_COLUMN.matcher(segment);
            while (isNull.find()) {
                forbidden.add(isNull.group(1));
            }
            required.removeAll(forbidden);
            Clause clause = new Clause(required, forbidden);
            for (String status : statuses) {
                result.put(status, clause);
            }
        }
        return result;
    }

    /**
     * 一条形状约束里的一个分支：哪些列必须有值、哪些列必须为空。
     *
     * @param required  必须有值的列
     * @param forbidden 必须为空的列
     */
    private record Clause(Set<String> required, Set<String> forbidden) {}

    private static Set<String> complement(Set<String> all, Set<String> excluded) {
        Set<String> rest = new LinkedHashSet<>(all);
        rest.removeAll(excluded);
        return rest;
    }

    private static List<Set<String>> subsets(List<String> columns) {
        List<Set<String>> all = new ArrayList<>();
        int total = 1 << columns.size();
        for (int mask = 0; mask < total; mask++) {
            Set<String> subset = new LinkedHashSet<>();
            for (int index = 0; index < columns.size(); index++) {
                if ((mask & (1 << index)) != 0) {
                    subset.add(columns.get(index));
                }
            }
            all.add(subset);
        }
        return all;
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
        assertThat(literal.find())
                .as("%s 不是「列 ~ '正则'」形态", constraintName)
                .isTrue();
        return literal.group(1);
    }

    /**
     * 取某表某 {@code INT} 列的默认值。
     *
     * @param table  表名（不含 schema）
     * @param column 列名
     * @return 默认值
     */
    private static int columnDefault(String table, String column) {
        String sql = read(V1500);
        int tableStart = sql.indexOf("CREATE TABLE devops." + table + " (");
        assertThat(tableStart).as("找不到建表语句 %s", table).isNotNegative();
        int tableEnd = sql.indexOf("CREATE TABLE ", tableStart + 1);
        String ddl = tableEnd < 0 ? sql.substring(tableStart) : sql.substring(tableStart, tableEnd);

        Matcher matcher =
                Pattern.compile(
                                "\\b" + Pattern.quote(column) + "\\s+INT\\s+NOT NULL DEFAULT (\\d+)")
                        .matcher(ddl);
        assertThat(matcher.find()).as("%s.%s 没有 INT 默认值", table, column).isTrue();
        return Integer.parseInt(matcher.group(1));
    }

    private static Set<String> 状态名(Predicate<ReleaseStatus> filter) {
        return Arrays.stream(ReleaseStatus.values())
                .filter(filter)
                .map(Enum::name)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /**
     * 执行一次构造，返回是否被接受。
     *
     * @param action 动作
     * @return 被接受返回 {@code true}
     */
    private static boolean accepts(Runnable action) {
        try {
            action.run();
            return true;
        } catch (NexoraException rejected) {
            return false;
        }
    }

    /**
     * 截取某个约束<strong>最后一次定义</strong>的语句块。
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
                DeploymentEnumConsistencyTest.class
                        .getClassLoader()
                        .getResourceAsStream(resource)) {
            assertThat(in).as("测试类路径上找不到 %s", resource).isNotNull();
            return stripComments(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    /**
     * 剥掉 {@code --} 行注释。
     *
     * <p>⚠️ 必须剥：{@code ck_deploy_release_failed_stage} 上方的注释里就写着
     * 「{@code failed_stage IS NOT NULL} 这一句不能省」，而截块会把它一并吞进来
     * （注释在两个 {@code CONSTRAINT} 之间）—— 不剥的话，删掉真约束里那一句，
     * 断言仍会被<strong>注释里的同一段文字</strong>满足 ⇒ 假绿。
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

    private static <E extends Enum<E>> Set<String> names(E[] values) {
        return Arrays.stream(values)
                .map(Enum::name)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }
}

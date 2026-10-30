package com.nexora.cicd.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.cicd.adapter.input.web.dto.SaveRepositoryRequest;
import com.nexora.cicd.domain.CiErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.security.secret.SecretFormat;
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
import tools.jackson.databind.json.JsonMapper;

/**
 * 枚举 / 值对象与库层 {@code CHECK} 约束的一致性（M14 的枚举守卫）。
 *
 * <h2>★★ 最值钱的一条：{@code ck_ci_run_status_shape} 的五态矩阵</h2>
 * <p>它是本模块唯一一条<strong>跨三列的条件约束</strong>：{@code started_at} /
 * {@code finished_at} / {@code failed_step_name} 的「必有 / 必空」按 {@code status}
 * 分成五条分支。漂移的后果<strong>不是报错</strong>——
 * 少一条 {@code IS NULL} 会让「成功的 run 带着失败步名」这种矛盾行能写进去，
 * 而界面照常渲染、告警照常发。本测试把五条分支解析成
 * {@link Clause}（required / forbidden），穷举 {@code 2^3 = 8} 种组合，
 * 断言每种状态放行的组合数<strong>恰好是 {@code 2^可选列数}</strong>，
 * 再把状态机实际产出的组合逐一比对。
 *
 * <h2>★ 一条「刻意与 V1003 同场对照」的约束</h2>
 * <p>{@code ck_ci_secret_prefix} 用 {@code ~ '^v[0-9]+:'} 而不是
 * {@code LIKE 'v%:'}——迁移的注释里写着「V1003 的教训」。M10 的守卫已经在
 * {@code ServerEnumConsistencyTest} 里证明了 {@code LIKE} 写法会拒绝真实密文；
 * 这里再做一次<strong>同一判据的本地断言</strong>，防止有人「统一风格」时改回 {@code LIKE}。
 *
 * <h2>⚠️ 三处「库层管不了」——如实登记，不编假守卫</h2>
 * <ul>
 *   <li>{@code ci_run_log.step_name} <strong>没有</strong>形状约束：
 *       「{@code RUN_META} 必空、{@code STEP_*} 必填」只在
 *       {@link RunLogKind#requiresStepName()} + {@link RunLogSegment} 的构造器里
 *       （<strong>单侧守卫</strong>）；</li>
 *   <li>「同键的 variable 与 secret 不能并存」（{@code CI_SECRET_KEY_CONFLICT}）跨两张表，
 *       库层表达不了；</li>
 *   <li>五个聚合（仓库 / 流水线 / 变量 / 秘密 / 运行）<strong>不校验</strong> {@code tenantId}——
 *       它来自租户上下文、请求体里没有它，因此 {@code 0} 不可达；库层 {@code tenant_id > 0}
 *       是兜底。只有两个 append-only 记录（{@link PipelineRevision} /
 *       {@link RunLogSegment}）在领域层校验，因为它们由服务直接构造。</li>
 * </ul>
 */
class CiEnumConsistencyTest {

    private static final String V1400 = "db/migration/cicd/V1400__cicd_core.sql";
    private static final String V1401 = "db/migration/cicd/V1401__ci_run_pipeline_recent_index.sql";

    /** 按版本升序——顺序即语义，后出现的定义覆盖先出现的。 */
    private static final List<String> MIGRATIONS = List.of(V1400, V1401);

    private static final Pattern IN_LIST = Pattern.compile("IN\\s*\\(([^)]*)\\)");
    private static final Pattern QUOTED = Pattern.compile("'([^']*)'");
    private static final Pattern REGEX_LITERAL = Pattern.compile("~\\*?\\s*'([^']*)'");
    private static final Pattern NOT_MATCH_LITERAL = Pattern.compile("!~\\*?\\s*'([^']*)'");
    private static final Pattern LESS_EQUAL_INT = Pattern.compile("<=\\s*(\\d+)");
    private static final Pattern REQUIRED_COLUMN = Pattern.compile("(\\w+)\\s+IS NOT NULL");
    private static final Pattern FORBIDDEN_COLUMN = Pattern.compile("(\\w+)\\s+IS NULL");
    private static final Pattern STATUS_EQUALS = Pattern.compile("status\\s*=\\s*'([A-Z_]+)'");

    /** {@code ck_ci_run_status_shape} 约束的三列——穷举的子集空间。 */
    private static final List<String> SHAPE_COLUMNS =
            List.of("started_at", "finished_at", "failed_step_name");

    private static final Instant NOW = Instant.parse("2026-10-30T00:00:00Z");

    /** 12 字节 nonce（NIST SP 800-38D）与 16 字节认证标签——够 {@code encode} 用。 */
    private static final byte[] NONCE = new byte[SecretFormat.NONCE_LENGTH];

    private static final byte[] PAYLOAD = new byte[SecretFormat.TAG_LENGTH];

    // ──────────────────────────────────────────────── 枚举集合

    @Test
    @DisplayName("GitProviderKind 的取值集合 == ck_ci_repository_kind，且请求体的未知值给 400 不是框架报错")
    void 仓库提供商与库层一致() {
        assertThat(names(GitProviderKind.values())).isEqualTo(inList("ck_ci_repository_kind"));
        assertThat(inList("ck_ci_repository_kind"))
                .as("只有三家（02 §2.1：v1 不加 Bitbucket）")
                .containsExactlyInAnyOrder("GITEA", "GITLAB", "GITHUB");

        // 请求体里 providerKind 是字符串、手工解析（DTO 注释：可读的 400 而不是枚举绑定报错）。
        // 这条把「枚举里没有第四家」与「未知值走 NexoraException」一起钉住。
        assertThatThrownBy(
                        () -> new SaveRepositoryRequest(
                                        "n", "BITBUCKET", "https://g/x.git", "main", null, true)
                                .toCommand())
                .isInstanceOf(NexoraException.class);
        assertThatCode(
                        () -> new SaveRepositoryRequest(
                                        "n", " gitea ", "https://g/x.git", "main", null, true)
                                .toCommand())
                .as("大小写不敏感 + trim（照 DTO 的 parseProvider）")
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("TriggerKind 的取值集合 == ck_ci_run_trigger；触发配置的三态 == 四值 - RETRY")
    void 触发来源与库层一致() {
        assertThat(names(TriggerKind.values())).isEqualTo(inList("ck_ci_run_trigger"));
        assertThat(inList("ck_ci_run_trigger"))
                .containsExactlyInAnyOrder("MANUAL", "WEBHOOK", "SCHEDULE", "RETRY");

        // ⚠️ 运行记录是四值、触发配置是三值：RETRY 是「动作」不是「配置」（01 §一 的包布局逐字）。
        // 若有人给 TriggerKind 加了第五个「配置型」值却没加到 PipelineTriggers，这条会红。
        Set<String> configKinds =
                Arrays.stream(PipelineTriggers.class.getRecordComponents())
                        .map(component -> component.getName().toUpperCase(Locale.ROOT))
                        .collect(Collectors.toCollection(LinkedHashSet::new));
        Set<String> runKinds = new LinkedHashSet<>(names(TriggerKind.values()));
        runKinds.remove("RETRY");
        assertThat(configKinds).as("触发配置的分量名 == 运行记录四值去掉 RETRY").isEqualTo(runKinds);
    }

    @Test
    @DisplayName("RunStatus 的取值集合 == ck_ci_run_status；isActive 集合 == 并发闸门索引的谓词")
    void 运行状态与库层一致() {
        assertThat(names(RunStatus.values())).isEqualTo(inList("ck_ci_run_status"));
        assertThat(inList("ck_ci_run_status"))
                .containsExactlyInAnyOrder("PENDING", "RUNNING", "SUCCEEDED", "FAILED", "CANCELLED");

        Set<String> terminal = new LinkedHashSet<>();
        Set<String> active = new LinkedHashSet<>();
        for (RunStatus status : RunStatus.values()) {
            if (status.isTerminal()) {
                terminal.add(status.name());
            }
            if (status.isActive()) {
                active.add(status.name());
            }
        }
        assertThat(terminal).containsExactlyInAnyOrder("SUCCEEDED", "FAILED", "CANCELLED");
        assertThat(active).containsExactlyInAnyOrder("PENDING", "RUNNING");
        assertThat(terminal).as("终态与活跃必须是不相交的两半").doesNotContainAnyElementsOf(active);

        Set<String> both = new LinkedHashSet<>(terminal);
        both.addAll(active);
        assertThat(both).as("每个状态必须恰好落在终态或活跃之一").isEqualTo(names(RunStatus.values()));

        // ★ 关键交叉：uk_ci_run_active 是「同一 pipeline 至多一个活跃 run」的**库层**闸门，
        //   而 isActive() 是**应用层**的同一概念。两者分叉 = 闸门漏或误拒。
        assertThat(indexPredicate("uk_ci_run_active"))
                .as("并发闸门的谓词必须 == isActive() 的集合（D107）")
                .isEqualTo(active);
    }

    @Test
    @DisplayName("RunLogKind 的取值集合 == ck_ci_run_log_kind；requiresStepName 集合 == 以 STEP_ 开头的")
    void 日志种类与库层一致() {
        assertThat(names(RunLogKind.values())).isEqualTo(inList("ck_ci_run_log_kind"));
        assertThat(inList("ck_ci_run_log_kind"))
                .containsExactlyInAnyOrder(
                        "RUN_META", "STEP_STARTED", "STEP_OUTPUT", "STEP_FINISHED");

        Set<String> requiring = new LinkedHashSet<>();
        for (RunLogKind kind : RunLogKind.values()) {
            if (kind.requiresStepName()) {
                requiring.add(kind.name());
            }
        }
        Set<String> stepPrefixed =
                names(RunLogKind.values()).stream()
                        .filter(name -> name.startsWith("STEP_"))
                        .collect(Collectors.toCollection(LinkedHashSet::new));
        assertThat(requiring).as("「必须带步骤名」恰好是 STEP_ 族").isEqualTo(stepPrefixed);
    }

    // ──────────────────────────────────────────────── ★★ 五态矩阵

    @Test
    @DisplayName("★★ ck_ci_run_status_shape：五态 × 8 组合穷举，每种状态只放行 2^可选列数 种")
    void 运行状态形状与库层一致() {
        Map<String, Clause> shape = statusShape();
        assertThat(shape.keySet())
                .as("五条分支必须与 RunStatus 的五个值一一对应（顺序即状态机顺序）")
                .containsExactlyElementsOf(names(RunStatus.values()));

        List<Set<String>> all = subsets(SHAPE_COLUMNS);
        for (Map.Entry<String, Clause> entry : shape.entrySet()) {
            Set<String> required = entry.getValue().required();
            Set<String> forbidden = entry.getValue().forbidden();
            if (!forbidden.isEmpty()) {
                assertThat(required)
                        .as("%s：同一列不能既 required 又 forbidden", entry.getKey())
                        .doesNotContainAnyElementsOf(forbidden);
            }

            List<Set<String>> accepted =
                    all.stream()
                            .filter(provided -> provided.containsAll(required))
                            .filter(provided -> provided.stream().noneMatch(forbidden::contains))
                            .toList();
            int optional = SHAPE_COLUMNS.size() - required.size() - forbidden.size();
            assertThat(accepted)
                    .as(
                            "%s：库层放行的组合数必须是 2^%d（required=%s, forbidden=%s）",
                            entry.getKey(), optional, required, forbidden)
                    .hasSize(1 << optional);
        }

        // 领域层：状态机实际产出的组合必须落在库层放行集合里
        for (RunStatus status : RunStatus.values()) {
            Set<String> actual = 非空列(到达(status));
            assertThat(acceptedFor(shape, status.name()).stream().anyMatch(actual::equals))
                    .as("状态机跑到 %s 时的非空列 %s 必须被库层放行", status, actual)
                    .isTrue();
        }

        // ★ CANCELLED 的 started_at 是**可空**的（未启动前可取消）——两条路径都要被放行
        PipelineRun running = 到达(RunStatus.RUNNING);
        running.markCancelled(NOW);
        assertThat(非空列(到达(RunStatus.CANCELLED)))
                .as("PENDING → CANCELLED：只有 finished_at（未启动 ⇒ started_at 为空）")
                .containsExactly("finished_at");
        assertThat(非空列(running))
                .as("RUNNING → CANCELLED：有 started_at 与 finished_at，没有失败步名")
                .containsExactly("started_at", "finished_at");
        List<Set<String>> cancelled = acceptedFor(shape, "CANCELLED");
        assertThat(cancelled.stream().anyMatch(非空列(到达(RunStatus.CANCELLED))::equals))
                .as("库层对 CANCELLED 必须放行「未启动前取消」——否则这条路径写不进去")
                .isTrue();
        assertThat(cancelled.stream().anyMatch(非空列(running)::equals))
                .as("库层对 CANCELLED 也必须放行「跑起来后取消」")
                .isTrue();

        // FAILED 的失败步名是必填（库层 IS NOT NULL）——聚合层也拒空
        assertThatThrownBy(() -> {
                    PipelineRun failed = 到达(RunStatus.RUNNING);
                    failed.markFailed("   ", NOW);
                })
                .isInstanceOf(NexoraException.class);
    }

    // ──────────────────────────────────────────────── ★ 密文前缀

    @Test
    @DisplayName("★ 密文前缀与 SecretFormat 一致：正则而非 LIKE（V1003 的教训，本模块已按同场对照写）")
    void 密文前缀与密钥格式一致() {
        String block = latestBlock("ck_ci_secret_prefix");
        assertThat(block)
                .as("LIKE 'v%%:' 是整串匹配（要求以冒号结尾）——真实密文永远不满足")
                .doesNotContain("LIKE")
                .contains("~ '^v[0-9]+:'");
        Pattern db = Pattern.compile(regexLiteral("ck_ci_secret_prefix"));

        // ① 真实产物必须被库层接受
        String ciphertext = SecretFormat.encode("v1", NONCE, PAYLOAD);
        assertThat(ciphertext).startsWith("v1:");
        assertThat(db.matcher(ciphertext).find())
                .as("SecretCipher 的产物 %s 必须被库层正则 %s 接受", ciphertext, db.pattern())
                .isTrue();

        // ② 旧写法会拒绝它 —— 把成因钉死
        assertThat(ciphertext.endsWith(":"))
                .as("真实密文末尾是 base64 字符，因此 LIKE 'v%%:' 必然为假")
                .isFalse();

        // ③ 密钥版本的形状两侧一致（`v` + 一位以上数字）
        for (String version : List.of("v1", "v10", "v0", "v", "v1a", "V1", "1", "v-1", "")) {
            boolean dbAccepts = db.matcher(version + ":" + "AAAA").find();
            boolean domainAccepts = accepts(() -> SecretFormat.encode(version, NONCE, PAYLOAD));
            assertThat(domainAccepts)
                    .as(
                            "密钥版本 \"%s\"：库层判定 %s，SecretFormat 判定 %s。"
                                    + "领域层放行而库层拒绝 = 秘密写不进去（500）",
                            version, dbAccepts, domainAccepts)
                    .isEqualTo(dbAccepts);
        }
    }

    // ──────────────────────────────────────────────── 键 / 值

    @Test
    @DisplayName("★ 变量键与秘密键形状同源（逐串一致），但错误码方向不同")
    void 键形状与库层一致() {
        String variableKeyRegex = regexLiteral("ck_ci_variable_key_shape");
        assertThat(variableKeyRegex).isEqualTo(regexLiteral("ck_ci_secret_key_shape"));
        Pattern db = Pattern.compile(variableKeyRegex);

        for (String probe : List.of(
                "A", "ABC", "ABC_1", "A1_B2", "A".repeat(64), "a", "1A", "_A", "A-B", "A B", "")) {
            boolean dbAccepts = db.matcher(probe).matches();
            assertThat(accepts(() -> new VariableKey(probe)))
                    .as("变量键 \"%s\"：库层判定 %s", probe, dbAccepts)
                    .isEqualTo(dbAccepts);
            assertThat(accepts(() -> new SecretKey(probe)))
                    .as("秘密键 \"%s\"：库层判定 %s", probe, dbAccepts)
                    .isEqualTo(dbAccepts);
        }
        assertThat(accepts(() -> new VariableKey("A".repeat(65))))
                .as("65 字符必须被拒（正则的 {0,63} 是「1 + 最多 63」）")
                .isFalse();

        // 形状相同 ≠ 概念相同：错误码决定调用方往哪个方向查（MEMORY 1.8②）
        assertThatThrownBy(() -> new VariableKey("bad"))
                .satisfies(
                        error ->
                                assertThat(((NexoraException) error).getErrorCode())
                                        .isEqualTo(CiErrorCode.CI_VARIABLE_INVALID));
        assertThatThrownBy(() -> new SecretKey("bad"))
                .satisfies(
                        error ->
                                assertThat(((NexoraException) error).getErrorCode())
                                        .isEqualTo(CiErrorCode.CI_SECRET_INVALID));
    }

    @Test
    @DisplayName("★ 变量值：拒换行/NUL、≤4KB 字节；领域层更严的方向安全")
    void 变量值与库层一致() {
        String block = latestBlock("ck_ci_variable_value_shape");
        assertThat(block)
                .as("必须仍是「不匹配」——写成 ~ 会变成「必须含换行」，语义正好相反")
                .contains("btrim(variable_value) <> ''")
                .contains("!~ E'")
                .contains("octet_length(variable_value) <= 4096");

        int limit = lessEqualInt("ck_ci_variable_value_shape");
        assertThat(limit).isEqualTo(4096);

        // 边界两侧（字节口径，不是字符数）
        assertThatCode(() -> new VariableValue("a".repeat(limit))).doesNotThrowAnyException();
        assertThatThrownBy(() -> new VariableValue("a".repeat(limit + 1)))
                .isInstanceOf(NexoraException.class);
        assertThatCode(() -> new VariableValue("中".repeat(1365)))
                .as("1365 个汉字 = 4095 字节")
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> new VariableValue("中".repeat(1366)))
                .as("1366 个汉字 = 4098 字节")
                .isInstanceOf(NexoraException.class);

        assertThatThrownBy(() -> new VariableValue("a\nb")).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new VariableValue("a\u0000b")).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new VariableValue("")).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new VariableValue("   ")).isInstanceOf(NexoraException.class);

        // ⚠️ 刻意不对称（方向安全）：库层的 btrim 只去**空格**，因此 "\t" 库层放行、
        //    领域层（isBlank）拒绝 → 用户看到 400 而不是 500。反方向才是缺陷。
        assertThat(库层接受配置值("\t")).as("btrim 不去制表符——库层会放行").isTrue();
        assertThatThrownBy(() -> new VariableValue("\t")).isInstanceOf(NexoraException.class);

        // 一般判据：领域层接受 ⇒ 库层必须接受（子集关系）
        for (String probe : List.of("abc", " a ", "a b", "中文", "a\tb", "a\rb", "a".repeat(4096))) {
            if (accepts(() -> new VariableValue(probe))) {
                assertThat(库层接受配置值(probe))
                        .as("领域层放行 \"%s\" 而库层拒绝 = 写入时报 500", probe)
                        .isTrue();
            }
        }
    }

    @Test
    @DisplayName("★ 秘密值 redact 且与变量值共用同一份形状实现（差异是设计，不是不一致）")
    void 秘密值与变量值同源() {
        assertThat(new SecretValue("s3cret").toString())
                .as("明文经 toString 泄漏进日志是 CI 系统最经典的泄密渠道")
                .isEqualTo("***")
                .doesNotContain("s3cret");
        assertThat(new SecretValue("s3cret").value()).isEqualTo("s3cret");

        // 变量是明文、可回显（04 端点 18）——差异是设计
        assertThat(new VariableValue("plain").toString()).isEqualTo("plain");

        // 形状同源：逐个探针断言两者判定一致（CiShapes.requireConfigValue 是唯一实现）
        for (String probe : List.of("abc", "", "   ", "a\nb", "a\u0000b", "a".repeat(4097))) {
            assertThat(accepts(() -> new SecretValue(probe)))
                    .as("秘密值 \"%s\" 的形状判定必须与变量值一致", probe)
                    .isEqualTo(accepts(() -> new VariableValue(probe)));
        }

        assertThatThrownBy(() -> new SecretValue(""))
                .satisfies(
                        error ->
                                assertThat(((NexoraException) error).getErrorCode())
                                        .isEqualTo(CiErrorCode.CI_SECRET_INVALID));
    }

    // ──────────────────────────────────────────────── 仓库

    @Test
    @DisplayName("★ 仓库地址：只收 https、无空白、≤512——两侧边界都测")
    void 仓库地址与库层一致() {
        String block = latestBlock("ck_ci_repository_url_shape");
        assertThat(block)
                .as("~ 是包含匹配，但正则自带 ^ 锚点，因此等价于前缀匹配")
                .contains("repo_url ~ '^https://'")
                .contains("!~ '")
                .contains("char_length(repo_url) <= 512");
        assertThat(regexLiteral("ck_ci_repository_url_shape")).isEqualTo("^https://");
        assertThat(notMatchLiteral("ck_ci_repository_url_shape")).isEqualTo("\\s");

        int limit = lessEqualInt("ck_ci_repository_url_shape");
        assertThat(limit).isEqualTo(512);

        // 边界两侧：恰好 512 必须被接受（只测「超限被拒」时，把上限收窄仍然全绿）
        assertThatCode(() -> new RepoUrl("https://" + "a".repeat(limit - "https://".length())))
                .as("恰好 %d 字符必须被接受（库层放行它）", limit)
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> new RepoUrl("https://" + "a".repeat(limit - "https://".length() + 1)))
                .isInstanceOf(NexoraException.class);

        assertThatThrownBy(() -> new RepoUrl("http://git.example.com/a.git"))
                .as("只接受 https（ssh:// 的凭据管理不在 v1）")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new RepoUrl("ssh://git@git.example.com/a.git"))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new RepoUrl("https://git.example.com/a b.git"))
                .as("URL 里夹空白 = 同族的注入面")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new RepoUrl("https://"))
                .as("只有协议头 = 不完整")
                .isInstanceOf(NexoraException.class);

        // 归一：trim 之后才是库层看到的值
        assertThat(new RepoUrl("  https://g/x.git  ").value()).isEqualTo("https://g/x.git");
    }

    @Test
    @DisplayName("★ 仓库名 / 流水线名 / 分支名：非空且不超长，trim 归一后与库层同宽")
    void 名称与分支与库层一致() {
        assertThat(latestBlock("ck_ci_repository_name_not_blank")).contains("btrim(name)");
        assertThat(latestBlock("ck_ci_pipeline_name_not_blank")).contains("btrim(name)");
        assertThat(latestBlock("ck_ci_repository_branch_not_blank"))
                .contains("btrim(default_branch)");

        int nameLimit = lessEqualInt("ck_ci_repository_name_length");
        assertThat(nameLimit).isEqualTo(64);
        assertThat(columnWidth("devops.ci_repository", "name")).isEqualTo(nameLimit);
        assertThat(columnWidth("devops.ci_pipeline", "name")).isEqualTo(nameLimit);
        assertThat(columnWidth("devops.ci_repository", "default_branch")).isEqualTo(128);

        // 仓库名 / 流水线名：同一个 CiShapes.requireDisplayName
        assertThatCode(() -> new RepositoryName("a".repeat(nameLimit))).doesNotThrowAnyException();
        assertThatThrownBy(() -> new RepositoryName("a".repeat(nameLimit + 1)))
                .isInstanceOf(NexoraException.class);
        assertThatCode(() -> new PipelineName("a".repeat(nameLimit))).doesNotThrowAnyException();
        assertThatThrownBy(() -> new PipelineName("a".repeat(nameLimit + 1)))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new RepositoryName("   ")).isInstanceOf(NexoraException.class);
        assertThat(new RepositoryName("  主应用  ").value()).isEqualTo("主应用");

        // 分支名：128 边界 + git refname 的禁用字符子集
        assertThatCode(() -> new BranchName("a".repeat(128))).doesNotThrowAnyException();
        assertThatThrownBy(() -> new BranchName("a".repeat(129)))
                .isInstanceOf(NexoraException.class);
        for (char forbidden : "~^:?*[".toCharArray()) {
            assertThatThrownBy(() -> new BranchName("feature" + forbidden))
                    .as("分支名不得含 %s（会破坏 refs 解析）", forbidden)
                    .isInstanceOf(NexoraException.class);
        }
        assertThatThrownBy(() -> new BranchName("feature/x y"))
                .isInstanceOf(NexoraException.class);
        assertThat(new BranchName("  main  ").value()).isEqualTo("main");
    }

    @Test
    @DisplayName("★ checkout 密钥键名：可空、空白归一为 NULL、形状与秘密键同源")
    void checkout密钥键名与库层一致() {
        String block = latestBlock("ck_ci_repository_secret_key_shape");
        assertThat(block)
                .as("库层写成 checkout_secret_key IS NULL OR ...")
                .contains("checkout_secret_key IS NULL OR")
                .contains("^[A-Z][A-Z0-9_]{0,63}$");

        // 可空：库层放行 NULL
        assertThat(仓库(null).checkoutSecretKey()).isNull();
        // 空白归一为 NULL（否则会撞上库层正则 → 500）
        assertThat(仓库("   ").checkoutSecretKey()).isNull();
        // trim 之后才是库层看到的值
        assertThat(仓库("  GIT_TOKEN  ").checkoutSecretKey()).isEqualTo("GIT_TOKEN");

        assertThatCode(() -> 仓库("A".repeat(64))).doesNotThrowAnyException();
        assertThatThrownBy(() -> 仓库("A".repeat(65))).isInstanceOf(NexoraException.class);
        // ⚠️ 探针要打在「首字符必须是大写字母」这一条上：
        //    "git_token" 整串都含小写，放宽首字符也过不了，测不出这条规则（假绿）。
        assertThatThrownBy(() -> 仓库("aTOKEN"))
                .as("首字符必须是大写字母——库层正则 ^[A-Z] 的后半段允许数字与下划线，不含小写")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> 仓库("git_token")).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> 仓库("1_TOKEN")).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> 仓库("_TOKEN")).isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★ webhook token：库里只有 64 位小写哈希，明文只活在签发那一瞬")
    void webhook令牌与库层一致() {
        String block = latestBlock("ck_ci_repository_token_shape");
        assertThat(block).contains("^[0-9a-f]{64}$");
        Pattern db = regexOf("ck_ci_repository_token_shape");

        WebhookToken token = WebhookToken.generate();
        assertThat(token.plaintext()).startsWith(WebhookToken.PREFIX).hasSize(4 + 32);
        assertThat(db.matcher(token.hash()).matches())
                .as("哈希 %s 必须匹配库层正则 %s", token.hash(), db.pattern())
                .isTrue();
        assertThat(token.hash())
                .as("落库形态里不能出现明文——形状 CHECK 顺带防「顺手存明文」")
                .doesNotContain(token.plaintext());
        assertThat(token.toString()).isEqualTo("whk_***").doesNotContain(token.plaintext());

        // ⚠️ token **全局**唯一（不是租户内）：webhook 的 URL 只有 provider+token，
        //    它必须能唯一定位一个仓库（迁移的注释逐字）。改成租户内唯一 = 路由会撞。
        assertThat(read(V1400))
                .contains(
                        "CREATE UNIQUE INDEX uk_ci_repository_token"
                                + " ON devops.ci_repository (webhook_token_hash)");
    }

    // ──────────────────────────────────────────────── 流水线

    @Test
    @DisplayName("★ YAML：非空且 ≤ 64 KB（字节口径），流水线与修订同尺")
    void yaml大小与库层一致() {
        assertThat(latestBlock("ck_ci_pipeline_yaml_not_blank")).contains("btrim(yaml_text)");
        assertThat(latestBlock("ck_ci_revision_yaml_not_blank")).contains("btrim(yaml_text)");

        int limit = lessEqualInt("ck_ci_pipeline_yaml_size");
        assertThat(limit).isEqualTo(65536);

        // 修订（不解析 YAML）——边界两侧都能干净地测
        assertThatCode(() -> PipelineRevision.create(1L, 1L, 1, "a".repeat(limit), "op", NOW))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> PipelineRevision.create(1L, 1L, 1, "a".repeat(limit + 1), "op", NOW))
                .isInstanceOf(NexoraException.class);

        // 流水线（先查大小、再解析）：用「合法 YAML + 超长注释」把失败原因限定为大小
        assertThatCode(() -> 流水线(最小YAML())).doesNotThrowAnyException();
        // ⚠️ 边界**两侧**都要测：只测「超限被拒」时，把 CiPipeline 自己的上限收窄
        //    （65536→32768）仍然全绿——而那是「合法定义被 400」的反向漂移。
        assertThatCode(() -> 流水线(填充到(limit)))
                .as("恰好 %d 字节的合法 YAML 必须被接受（库层放行它）", limit)
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> 流水线(填充到(limit + 1)))
                .as("超 1 字节必须被拒——若大小校验被删掉，这段 YAML 会解析成功")
                .isInstanceOf(NexoraException.class);

        // 多字节按 UTF-8 字节计（不是字符数）
        assertThatThrownBy(() -> PipelineRevision.create(1L, 1L, 1, "中".repeat(21846), "op", NOW))
                .as("21846 个汉字 = 65538 字节 > 65536")
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★ parsed_json 与 triggers 必须是 JSON 对象；cron 是裸字符串不是 {value:...}")
    void 解析快照与触发配置是对象() {
        for (String constraint :
                List.of("ck_ci_pipeline_parsed_object", "ck_ci_pipeline_triggers_object")) {
            assertThat(latestBlock(constraint))
                    .as("%s 必须用 jsonb_typeof（immutable，可用于 CHECK）", constraint)
                    .contains("jsonb_typeof")
                    .contains("'object'");
        }

        JsonMapper mapper = JsonMapper.builder().build();
        PipelineDefinition definition =
                new PipelineDefinition(
                        List.of(
                                new PipelineDefinition.Stage(
                                        "build",
                                        List.of(new PipelineDefinition.Step("compile", "make", null)))));
        PipelineTriggers triggers =
                new PipelineTriggers(
                        false, null, new PipelineTriggers.ScheduleTriggers(new CronExpression("0 2 * * *")));

        for (String json :
                List.of(mapper.writeValueAsString(definition), mapper.writeValueAsString(triggers))) {
            assertThat(mapper.readTree(json).isObject())
                    .as("序列化结果必须是 JSON 对象：%s", json)
                    .isTrue();
        }

        // ⚠️ 单值 record 默认序列化成 {"value":...}——CronExpression 的 @JsonValue 是刻意的，
        //    去掉它 jsonb 形状会静默改变，而前端与 TriggerService 都按裸字符串读。
        assertThat(mapper.writeValueAsString(triggers))
                .as("cron 必须是裸字符串（04 §3.1 的目标形状）")
                .contains("\"cron\":\"0 2 * * *\"");
        // @JsonCreator 配对：读回要能还原（否则 jsonb 读回时炸在反序列化）
        assertThat(mapper.readValue(mapper.writeValueAsString(triggers), PipelineTriggers.class))
                .isEqualTo(triggers);
    }

    @Test
    @DisplayName("★ 修订号从 1 起（唯一自增处）；仓库与 runner 标识必须为正")
    void 修订号与标识为正() {
        assertThat(latestBlock("ck_ci_pipeline_revision_positive")).contains("revision_no >= 1");
        assertThat(latestBlock("ck_ci_revision_no_positive")).contains("revision_no >= 1");

        CiPipeline pipeline = 流水线(最小YAML());
        assertThat(pipeline.revisionNo()).as("创建即第 1 版").isEqualTo(1);
        pipeline.update(最小YAML(), new PipelineTriggers(true, null, null), 8L, "bob", NOW);
        assertThat(pipeline.revisionNo()).as("update 是唯一自增处").isEqualTo(2);

        assertThatThrownBy(() -> PipelineRevision.create(1L, 1L, 0, "y", "op", NOW))
                .isInstanceOf(NexoraException.class);

        assertThat(latestBlock("ck_ci_pipeline_repo_positive")).contains("repository_id > 0");
        assertThat(latestBlock("ck_ci_pipeline_runner_positive")).contains("runner_server_id > 0");
        assertThatThrownBy(
                        () ->
                                new CiPipeline(
                                        1L, 0L, new PipelineName("p"), 最小YAML(),
                                        new PipelineTriggers(true, null, null), 7L, "alice", NOW))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(
                        () ->
                                new CiPipeline(
                                        1L, 5L, new PipelineName("p"), 最小YAML(),
                                        new PipelineTriggers(true, null, null), 0L, "alice", NOW))
                .isInstanceOf(NexoraException.class);
    }

    // ──────────────────────────────────────────────── 运行 / 日志

    @Test
    @DisplayName("★ 运行快照 64 / 触发者 128 / 失败步名 128：两侧边界与列宽同尺")
    void 运行快照与触发者长度() {
        assertThat(latestBlock("ck_ci_run_pipeline_positive")).contains("pipeline_id > 0");
        assertThat(latestBlock("ck_ci_run_repo_positive")).contains("repository_id > 0");
        assertThat(latestBlock("ck_ci_run_revision_positive")).contains("revision_no >= 1");
        assertThat(latestBlock("ck_ci_run_runner_positive")).contains("runner_server_id > 0");

        assertThat(columnWidth("devops.ci_run", "pipeline_name_snapshot")).isEqualTo(64);
        assertThat(columnWidth("devops.ci_run", "triggered_by")).isEqualTo(128);
        assertThat(columnWidth("devops.ci_run", "failed_step_name")).isEqualTo(128);

        assertThatCode(() -> 运行("a".repeat(64), "a".repeat(128))).doesNotThrowAnyException();
        assertThatThrownBy(() -> 运行("a".repeat(65), "alice"))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> 运行("构建", "a".repeat(129)))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> 运行("  ", "alice")).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> 运行("构建", "  ")).isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★ 日志段：seq ≥ 1、payload 非空；step_name 的双向形状是**单侧守卫**（库层没有）")
    void 日志段与库层一致() {
        assertThat(latestBlock("ck_ci_run_log_seq_positive")).contains("seq >= 1");
        assertThat(latestBlock("ck_ci_run_log_run_positive")).contains("run_id > 0");
        assertThat(latestBlock("ck_ci_run_log_payload_not_blank")).contains("btrim(payload)");

        // ⚠️ 库层**没有** step_name 的形状约束（列是可空的 varchar(128)，无 CHECK）——
        //    「RUN_META 必空、STEP_* 必填」只在领域层。如实登记为单侧守卫，不编假守卫。
        assertThat(latestBlock("ck_ci_run_log_kind"))
                .as("kind 约束里不应出现 step_name——若出现了说明有人补了双向形状，请改写本用例")
                .doesNotContain("step_name");

        for (RunLogKind kind : RunLogKind.values()) {
            assertThat(accepts(() -> RunLogSegment.create(1L, 1L, 1, kind, null, "x", false, NOW)))
                    .as("%s 不带步骤名：领域层判定应为 requiresStepName() == false", kind)
                    .isEqualTo(!kind.requiresStepName());
            assertThat(accepts(() -> RunLogSegment.create(1L, 1L, 1, kind, "build", "x", false, NOW)))
                    .as("%s 带步骤名：领域层判定应为 requiresStepName() == true", kind)
                    .isEqualTo(kind.requiresStepName());
        }
        assertThatThrownBy(
                        () ->
                                RunLogSegment.create(
                                        1L, 1L, 1, RunLogKind.STEP_OUTPUT, "a".repeat(129), "x",
                                        false, NOW))
                .as("步骤名上限 128 与列宽同尺")
                .isInstanceOf(NexoraException.class);

        assertThatThrownBy(() -> RunLogSegment.create(1L, 1L, 0, RunLogKind.RUN_META, null, "x", false, NOW))
                .as("seq 从 1 起（uk_ci_run_log_seq 的前提）")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(
                        () -> RunLogSegment.create(1L, 1L, 1, RunLogKind.RUN_META, null, "  ", false, NOW))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("五处版本号 / 轮换号非负：从 0 起，只有轮换会 +1")
    void 版本号非负() {
        for (String constraint :
                List.of(
                        "ck_ci_repository_version_non_negative",
                        "ck_ci_pipeline_version_non_negative",
                        "ck_ci_variable_version_non_negative",
                        "ck_ci_secret_version_non_negative",
                        "ck_ci_secret_rotation_non_negative")) {
            assertThat(latestBlock(constraint))
                    .as("%s 必须是 >= 0（乐观锁从 0 起）", constraint)
                    .contains(">= 0");
        }

        assertThat(仓库("GIT_TOKEN").version()).isZero();
        assertThat(流水线(最小YAML()).version()).isZero();

        CiSecret secret =
                new CiSecret(
                        1L, null, new SecretKey("DEPLOY_TOKEN"),
                        SecretFormat.encode("v1", NONCE, PAYLOAD), "v1", "alice", NOW);
        assertThat(secret.rotationNo()).isZero();
        secret.rotate(SecretFormat.encode("v1", NONCE, PAYLOAD), "v1", "alice", NOW);
        assertThat(secret.rotationNo()).as("轮换 = 行内替换，rotation_no + 1").isEqualTo(1);
        assertThat(secret.version()).as("version 只在仓储一处递增").isZero();
    }

    // ──────────────────────────────────────────────── 作用域 / 租户

    @Test
    @DisplayName("★ 作用域二选一：pipeline_id 为空或正数；唯一索引必须用 COALESCE 兜住 NULL")
    void 作用域与库层一致() {
        for (String constraint :
                List.of("ck_ci_variable_scope_positive", "ck_ci_secret_scope_positive")) {
            assertThat(latestBlock(constraint))
                    .as("%s 必须是「为空或正数」两选一", constraint)
                    .contains("pipeline_id IS NULL OR pipeline_id > 0");
        }

        VariableValue value = new VariableValue("v");
        VariableKey key = new VariableKey("A");
        assertThatCode(() -> new CiVariable(1L, null, key, value, "op", NOW))
                .as("null = 租户级")
                .doesNotThrowAnyException();
        assertThatCode(() -> new CiVariable(1L, 5L, key, value, "op", NOW))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> new CiVariable(1L, 0L, key, value, "op", NOW))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new CiVariable(1L, -1L, key, value, "op", NOW))
                .isInstanceOf(NexoraException.class);

        // ⚠️ 可空列进唯一索引会让去重失效（两个 NULL 不相等）→ 必须是 COALESCE 表达式索引。
        //    两张表各一处；若有人「简化」成普通索引，「租户级同名键」会被插两条。
        assertThat(indexDdl("uk_ci_variable_key"))
                .as("变量：租户级同名键必须去重")
                .contains("COALESCE(pipeline_id, 0)");
        assertThat(indexDdl("uk_ci_secret_key"))
                .as("秘密：同上")
                .contains("COALESCE(pipeline_id, 0)");
    }

    @Test
    @DisplayName("★ 七处 tenant_id > 0：库层是兜底，聚合层依赖租户上下文（如实登记）")
    void 租户正数与领域层一致() {
        for (String constraint :
                List.of(
                        "ck_ci_repository_tenant_positive",
                        "ck_ci_pipeline_tenant_positive",
                        "ck_ci_revision_tenant_positive",
                        "ck_ci_variable_tenant_positive",
                        "ck_ci_secret_tenant_positive",
                        "ck_ci_run_tenant_positive",
                        "ck_ci_run_log_tenant_positive")) {
            assertThat(latestBlock(constraint))
                    .as("%s 必须是 tenant_id > 0（无 DEFAULT 0：漏带租户应直接插入失败）", constraint)
                    .contains("tenant_id > 0");
        }

        // 两个 append-only 记录在领域层校验（由服务直接构造，没有上下文可依赖）
        assertThatThrownBy(
                        () -> RunLogSegment.create(0L, 1L, 1, RunLogKind.RUN_META, null, "x", false, NOW))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> PipelineRevision.create(0L, 1L, 1, "y", "op", NOW))
                .isInstanceOf(NexoraException.class);

        // 五个聚合不校验 tenantId——它来自租户上下文，请求体里没有它，因此 0 不可达。
        // 若有人给聚合补了校验，这条会红：请把断言改成「抛」并删掉本条注释。
        assertThatCode(() -> new CiVariable(0L, null, new VariableKey("A"), new VariableValue("v"), "op", NOW))
                .as("租户来自上下文 ⇒ 0 不可达；库层的 tenant_id > 0 是兜底")
                .doesNotThrowAnyException();
    }

    // ──────────────────────────────────────────────── 夹具

    /** 最小合法 YAML（与 {@code CiAggregatesTest} 同一样本）。 */
    private static String 最小YAML() {
        return "stages:\n  - name: build\n    steps:\n      - name: s\n        run: echo hi\n";
    }

    /**
     * 造一段「合法 YAML 且恰好 {@code bytes} 字节」的原文（用注释填充）。
     *
     * <p>注释行被 YAML 忽略，因此这段文本<strong>能解析成功</strong>——
     * 唯一可能的失败原因就是大小校验。这样边界断言才不会被「解析失败」污染。
     *
     * @param bytes 目标字节数
     * @return YAML 原文
     */
    private static String 填充到(int bytes) {
        String base = 最小YAML();
        int padding = bytes - base.length() - 3;
        return base + "# " + "x".repeat(padding) + "\n";
    }

    private static CiPipeline 流水线(String yamlText) {
        return new CiPipeline(
                1L, 5L, new PipelineName("构建"), yamlText,
                new PipelineTriggers(true, null, null), 7L, "alice", NOW);
    }

    private static GitRepository 仓库(String checkoutSecretKey) {
        return new GitRepository(
                1L,
                new RepositoryName("主应用"),
                GitProviderKind.GITEA,
                new RepoUrl("https://git.example.com/team/app.git"),
                new BranchName("main"),
                new WebhookToken("whk_test_token_0001"),
                checkoutSecretKey,
                "alice",
                NOW);
    }

    private static PipelineRun 运行(String snapshot, String triggeredBy) {
        return new PipelineRun(
                1L, 5L, snapshot, 6L, 1, 7L, TriggerKind.MANUAL, triggeredBy, null, NOW);
    }

    /**
     * 把 run 驱到指定状态（走真实状态机，不 {@code restore}——{@code restore} 不校验形状）。
     *
     * @param target 目标状态
     * @return 到达该状态的 run
     */
    private static PipelineRun 到达(RunStatus target) {
        PipelineRun run = 运行("构建", "alice");
        switch (target) {
            case PENDING -> {
                // 新建即 PENDING
            }
            case RUNNING -> run.markRunning(NOW);
            case SUCCEEDED -> {
                run.markRunning(NOW);
                run.markSucceeded(NOW);
            }
            case FAILED -> {
                run.markRunning(NOW);
                run.markFailed("build", NOW);
            }
            case CANCELLED -> run.markCancelled(NOW);
        }
        return run;
    }

    /**
     * run 上「非空」的三列（与库层 CHECK 的列名对齐）。
     *
     * @param run 运行
     * @return 非空列名集合
     */
    private static Set<String> 非空列(PipelineRun run) {
        Set<String> present = new LinkedHashSet<>();
        if (run.startedAt() != null) {
            present.add("started_at");
        }
        if (run.finishedAt() != null) {
            present.add("finished_at");
        }
        if (run.failedStepName() != null) {
            present.add("failed_step_name");
        }
        return present;
    }

    private static List<Set<String>> acceptedFor(Map<String, Clause> shape, String status) {
        Clause clause = shape.get(status);
        assertThat(clause).as("形状约束里没有状态 %s", status).isNotNull();
        return subsets(SHAPE_COLUMNS).stream()
                .filter(provided -> provided.containsAll(clause.required()))
                .filter(provided -> provided.stream().noneMatch(clause.forbidden()::contains))
                .toList();
    }

    // ──────────────────────────────────────────────── 解析

    /**
     * 把 {@code ck_ci_run_status_shape} 解析成「状态 → 必填 / 必空列」。
     *
     * @return 按 SQL 里出现顺序的状态 → 子句
     */
    private static Map<String, Clause> statusShape() {
        String block = latestBlock("ck_ci_run_status_shape");
        Matcher matcher = STATUS_EQUALS.matcher(block);
        List<String> order = new ArrayList<>();
        List<Integer> starts = new ArrayList<>();
        List<Integer> ends = new ArrayList<>();
        while (matcher.find()) {
            order.add(matcher.group(1));
            starts.add(matcher.start());
            ends.add(matcher.end());
        }
        assertThat(order).as("ck_ci_run_status_shape 里没解析出任何 status = 'X'").isNotEmpty();

        Map<String, Clause> shape = new LinkedHashMap<>();
        for (int index = 0; index < order.size(); index++) {
            int from = ends.get(index);
            int to = index + 1 < starts.size() ? starts.get(index + 1) : block.length();
            String segment = block.substring(from, to);
            shape.put(order.get(index), new Clause(collect(REQUIRED_COLUMN, segment),
                    collect(FORBIDDEN_COLUMN, segment)));
        }
        return shape;
    }

    private static Set<String> collect(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        Set<String> found = new LinkedHashSet<>();
        while (matcher.find()) {
            found.add(matcher.group(1));
        }
        return found;
    }

    private static List<Set<String>> subsets(List<String> columns) {
        List<Set<String>> result = new ArrayList<>();
        for (int mask = 0; mask < (1 << columns.size()); mask++) {
            Set<String> chosen = new LinkedHashSet<>();
            for (int index = 0; index < columns.size(); index++) {
                if ((mask & (1 << index)) != 0) {
                    chosen.add(columns.get(index));
                }
            }
            result.add(chosen);
        }
        return result;
    }

    /**
     * 库层对「配置值」的判定（{@code ck_ci_variable_value_shape} 的逐条转写）。
     *
     * <p>⚠️ {@code btrim} 只去<strong>空格</strong>（U+0020），不去制表符——这正是
     * 「领域层更严」的那一处不对称。
     *
     * @param value 值
     * @return 库层是否会放行
     */
    private static boolean 库层接受配置值(String value) {
        if (value == null) {
            return false;
        }
        int start = 0;
        int end = value.length();
        while (start < end && value.charAt(start) == ' ') {
            start++;
        }
        while (end > start && value.charAt(end - 1) == ' ') {
            end--;
        }
        return end > start
                && value.indexOf('\n') < 0
                && value.indexOf('\0') < 0
                && value.getBytes(StandardCharsets.UTF_8).length <= 4096;
    }

    /**
     * 执行一次构造，返回是否被接受。
     *
     * <p>只把 {@link NexoraException} 视作「拒绝」——其它异常会照常抛出，
     * 避免把「代码写错了」误读成「校验生效了」。
     *
     * @param construction 构造动作
     * @return 构造成功返回 {@code true}
     */
    private static boolean accepts(Runnable construction) {
        try {
            construction.run();
            return true;
        } catch (NexoraException rejected) {
            return false;
        }
    }

    private static Set<String> inList(String constraintName) {
        Matcher list = IN_LIST.matcher(latestBlock(constraintName));
        assertThat(list.find()).as("%s 不是 IN (...) 形态", constraintName).isTrue();
        Matcher quoted = QUOTED.matcher(list.group(1));
        Set<String> values = new LinkedHashSet<>();
        while (quoted.find()) {
            values.add(quoted.group(1));
        }
        assertThat(values).as("%s 的 IN 列表解析为空", constraintName).isNotEmpty();
        return values;
    }

    /**
     * 取某个索引的完整 DDL（从索引名到第一个分号）。
     *
     * @param indexName 索引名
     * @return DDL 片段
     */
    private static String indexDdl(String indexName) {
        String sql = read(V1400);
        int at = sql.indexOf(indexName);
        assertThat(at).as("迁移里找不到索引 %s", indexName).isNotNegative();
        int end = sql.indexOf(';', at);
        return end < 0 ? sql.substring(at) : sql.substring(at, end);
    }

    /**
     * 取某个索引的 {@code WHERE ... IN (...)} 谓词。
     *
     * @param indexName 索引名
     * @return 谓词里的取值集合
     */
    private static Set<String> indexPredicate(String indexName) {
        Matcher list = IN_LIST.matcher(indexDdl(indexName));
        assertThat(list.find()).as("%s 不是「WHERE ... IN (...)」形态", indexName).isTrue();
        Matcher quoted = QUOTED.matcher(list.group(1));
        Set<String> values = new LinkedHashSet<>();
        while (quoted.find()) {
            values.add(quoted.group(1));
        }
        return values;
    }

    private static String regexLiteral(String constraintName) {
        Matcher literal = REGEX_LITERAL.matcher(latestBlock(constraintName));
        assertThat(literal.find())
                .as("%s 不是「列 ~ '正则'」形态", constraintName)
                .isTrue();
        return literal.group(1);
    }

    private static String notMatchLiteral(String constraintName) {
        Matcher literal = NOT_MATCH_LITERAL.matcher(latestBlock(constraintName));
        assertThat(literal.find())
                .as("%s 不是「列 !~ '正则'」形态", constraintName)
                .isTrue();
        return literal.group(1);
    }

    private static Pattern regexOf(String constraintName) {
        String regex = regexLiteral(constraintName);
        assertThat(regex)
                .as("%s 的正则必须自带锚点，否则 ~ 会变成包含匹配", constraintName)
                .startsWith("^")
                .endsWith("$");
        return Pattern.compile(regex);
    }

    private static int lessEqualInt(String constraintName) {
        Matcher matcher = LESS_EQUAL_INT.matcher(latestBlock(constraintName));
        assertThat(matcher.find())
                .as("%s 里没有 <= N 形态", constraintName)
                .isTrue();
        return Integer.parseInt(matcher.group(1));
    }

    /**
     * 取某表某列的 {@code varchar(n)} / {@code char(n)} 宽度。
     *
     * @param table  表名（含 schema）
     * @param column 列名
     * @return 宽度
     */
    private static int columnWidth(String table, String column) {
        String sql = read(V1400);
        int tableStart = sql.indexOf("CREATE TABLE " + table + " (");
        assertThat(tableStart).as("找不到建表语句 %s", table).isNotNegative();
        int tableEnd = sql.indexOf("CREATE TABLE ", tableStart + 1);
        String ddl = tableEnd < 0 ? sql.substring(tableStart) : sql.substring(tableStart, tableEnd);

        Matcher matcher =
                Pattern.compile("\\b" + Pattern.quote(column) + "\\s+(?:varchar|char)\\((\\d+)\\)")
                        .matcher(ddl);
        assertThat(matcher.find()).as("%s.%s 不是定长/变长字符串列", table, column).isTrue();
        return Integer.parseInt(matcher.group(1));
    }

    /**
     * 截取某个约束<strong>最后一次定义</strong>的语句块。
     *
     * <p>⚠️ 约束名还会出现在 {@code DROP CONSTRAINT} 与 {@code COMMENT ON CONSTRAINT} 里；
     * 若不排除，「最后一次出现」会落到 {@code COMMENT ON} 上，取到的块里根本没有 {@code CHECK}。
     *
     * @param constraintName 约束名
     * @return 约束片段
     */
    private static String latestBlock(String constraintName) {
        List<String> found = blocks(constraintName);
        assertThat(found).as("所有迁移里都找不到约束 %s", constraintName).isNotEmpty();
        return found.get(found.size() - 1);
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
                int next = sql.indexOf("CONSTRAINT ", start + 1);
                found.add(next < 0 ? sql.substring(start) : sql.substring(start, next));
            }
        }
        return found;
    }

    private static String read(String resource) {
        try (InputStream in =
                CiEnumConsistencyTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertThat(in).as("测试类路径上找不到 %s", resource).isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    private static <E extends Enum<E>> Set<String> names(E[] values) {
        return Arrays.stream(values)
                .map(Enum::name)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /**
     * 一条形状分支：哪些列必有、哪些列必空。
     *
     * @param required  必有列
     * @param forbidden 必空列
     */
    private record Clause(Set<String> required, Set<String> forbidden) {
    }
}

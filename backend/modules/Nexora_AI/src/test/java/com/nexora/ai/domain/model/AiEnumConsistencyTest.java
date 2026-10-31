package com.nexora.ai.domain.model;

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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 枚举 / 值对象与库层 {@code CHECK} 约束的一致性（M22 的枚举守卫）。
 *
 * <h2>★★ 最值钱的一条：两处「双条件」写成了布尔等值，不是单向 {@code OR}</h2>
 * <p>{@code ck_ai_invocation_error} 是 {@code (status = 'FAILED') = (error_code IS NOT NULL)}，
 * {@code ck_ai_proposal_rows} 是 {@code (status = 'EXECUTED') = (executed_rows IS NOT NULL)}。
 *
 * <p>如果写成 {@code status <> 'FAILED' OR error_code IS NOT NULL}（单向），只挡住
 * 「失败没原因」这一半，<strong>「成功却带错误码」照样落库</strong> —— 界面会同时显示
 * 「成功」与一条失败原因。布尔等值把两个方向一起钉住。
 *
 * <p>本测试做两件事：① 断言块里是 {@code =} 形态且没有 {@code OR}；② 用
 * {@link AiInvocation#isConsistent()} 与库层表达式在<strong>四象限</strong>上逐格比对真值 ——
 * 这个判据目前只有本测试在用，它是库层约束的领域侧镜像，改任一侧都必须红。
 *
 * <h2>★ 第二值钱：{@code findings} 用 {@code jsonb_array_length}，不是 {@code array_length}</h2>
 * <p>M20 踩过：{@code array_length(channels, 1)} 对<strong>空数组返回 NULL</strong>，而
 * {@code CHECK} 只在表达式为 {@code FALSE} 时判违反 ⇒ 空数组<strong>静默通过</strong>。
 * 这里用 {@code jsonb_array_length}（空数组返回 <strong>0</strong>）配 {@code > 0}，才真的生效。
 * 本测试断言块里<strong>不含</strong> {@code array_length(findings}，防止有人「顺手统一写法」。
 *
 * <h2>⚠️ 库层管不了的一处，如实登记</h2>
 * <p>{@code FindingKind} 住在 JSONB 数组里，库层没有任何 CHECK 能约束它 —— 不编假守卫。
 * 本测试只钉住「迁移里确实没有 findings 种类约束」这个<strong>现状</strong>，以及领域层拒空种类。
 */
class AiEnumConsistencyTest {

    private static final String V2200 = "db/migration/ai/V2200__ai_core.sql";

    /** 按版本升序——顺序即语义，后出现的定义覆盖先出现的。 */
    private static final List<String> MIGRATIONS = List.of(V2200);

    private static final Pattern IN_LIST = Pattern.compile("IN\\s*\\(([^)]*)\\)");
    private static final Pattern QUOTED = Pattern.compile("'([^']*)'");
    private static final Pattern REGEX_LITERAL = Pattern.compile("~\\*?\\s*'([^']*)'");
    private static final Pattern BETWEEN_INT = Pattern.compile("BETWEEN\\s+(\\d+)\\s+AND\\s+(\\d+)");

    private static final Instant NOW = Instant.parse("2026-10-31T00:00:00Z");

    // ──────────────────────────────────────────────── Provider

    @Test
    @DisplayName("★ 编码形状与库层同源：正则逐字相同，最小长度是 2（{1,31} 不是 {0,31}）")
    void 编码形状与库层一致() {
        String literal = regexLiteral("ck_ai_provider_code");
        assertThat(literal)
                .as("正则必须逐字相同 —— contains 证明不了（{1,31}→{0,31} 时仍绿）")
                .isEqualTo("^[a-z][a-z0-9-]{1,31}$");
        Pattern library = Pattern.compile(literal);

        for (String sample :
                List.of("ab", "openai-main", "a".repeat(32), "a", "a".repeat(33), "OpenAI", "a_b", "1abc")) {
            boolean domain = accepts(() -> ProviderCode.of(sample));
            boolean 库层 = library.matcher(sample).matches();
            assertThat(domain)
                    .as("编码 \"%s\"：领域层接受=%s，库层正则接受=%s（必须一致）", sample, domain, 库层)
                    .isEqualTo(库层);
        }
        assertThat(accepts(() -> ProviderCode.of("a")))
                .as("单字符被拒 —— 库层正则第一段之后还要求至少 1 个字符")
                .isFalse();
        assertThat(ProviderCode.of("  ab  ").value())
                .as("of() 先 trim 再判形状 ⇒ 库层看到的是 trim 后的值")
                .isEqualTo("ab");
    }

    @Test
    @DisplayName("★ 类型是单值域（库层与枚举都是 1 个取值）")
    void 类型单值域() {
        assertThat(names(AiProviderKind.values())).isEqualTo(inList("ck_ai_provider_kind"));
        assertThat(AiProviderKind.values())
                .as("加第二个类型必须先改迁移 —— 单值域 CHECK 不是占位")
                .hasSize(1);
        assertThat(names(AiProviderKind.values())).containsExactly("OPENAI_COMPATIBLE");
        assertThat(provider().kind()).isEqualTo(AiProviderKind.OPENAI_COMPATIBLE);
    }

    @Test
    @DisplayName("★ 基地址：http(s) 开头 + 不以 / 结尾 + 最长 500（两侧边界都测）")
    void 基地址形状与库层一致() {
        assertThat(latestBlock("ck_ai_provider_base_url"))
                .contains("base_url ~ '^https?://'")
                .contains("base_url !~ '/$'");
        assertThat(BaseUrl.MAX_LENGTH).isEqualTo(500);

        assertThatCode(() -> BaseUrl.of("https://api.example.com/v1")).doesNotThrowAnyException();
        assertThatCode(() -> BaseUrl.of("http://localhost:8080")).doesNotThrowAnyException();
        assertThatThrownBy(() -> BaseUrl.of("ftp://api.example.com"))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> BaseUrl.of("api.example.com")).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> BaseUrl.of("https://api.example.com/"))
                .as("尾斜杠会让 chatCompletionsUrl() 拼出 //，部分网关直接 404")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> BaseUrl.of("https://")).isInstanceOf(NexoraException.class);
        assertThat(BaseUrl.of("  https://api.example.com  ").value())
                .as("领域层 trim 之后才是库层看到的值")
                .isEqualTo("https://api.example.com");
        assertThat(BaseUrl.of("https://api.example.com").chatCompletionsUrl())
                .isEqualTo("https://api.example.com/chat/completions");

        String 满 = "https://" + "a".repeat(BaseUrl.MAX_LENGTH - 8);
        assertThat(满).hasSize(BaseUrl.MAX_LENGTH);
        assertThatCode(() -> BaseUrl.of(满)).doesNotThrowAnyException();
        assertThatThrownBy(() -> BaseUrl.of(满 + "a")).isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★ 超时 1–120、输出上限 1–32768：常量与库层同源，且默认值落在区间内")
    void 超时与输出上限与库层一致() {
        Matcher 超时 = BETWEEN_INT.matcher(latestBlock("ck_ai_provider_timeout"));
        assertThat(超时.find()).isTrue();
        assertThat(超时.group(1)).isEqualTo("1");
        assertThat(超时.group(2)).isEqualTo("120");
        Matcher 输出 = BETWEEN_INT.matcher(latestBlock("ck_ai_provider_max_tokens"));
        assertThat(输出.find()).isTrue();
        assertThat(输出.group(1)).isEqualTo("1");
        assertThat(输出.group(2)).isEqualTo("32768");

        assertThat(AiProvider.MIN_TIMEOUT_SECONDS).isEqualTo(1);
        assertThat(AiProvider.MAX_TIMEOUT_SECONDS).isEqualTo(120);
        assertThat(AiProvider.MIN_OUTPUT_TOKENS).isEqualTo(1);
        assertThat(AiProvider.MAX_OUTPUT_TOKENS).isEqualTo(32_768);

        // 列默认值必须落在自己的约束区间里，否则「不填」会造出一条插不进去的行
        assertThat(columnDefault("ai_provider", "timeout_seconds"))
                .as("库层默认超时必须落在 1–120")
                .isBetween(1, 120);
        assertThat(columnDefault("ai_provider", "max_output_tokens"))
                .as("库层默认输出上限必须落在 1–32768")
                .isBetween(1, 32_768);

        assertThatCode(() -> createProvider(1, 1)).doesNotThrowAnyException();
        assertThatCode(() -> createProvider(120, 32_768)).doesNotThrowAnyException();
        assertThatThrownBy(() -> createProvider(0, 2_048)).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> createProvider(121, 2_048)).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> createProvider(30, 0)).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> createProvider(30, 32_769)).isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★ 平台级：tenant_id 只能是 0，create 硬编码 0")
    void 平台级租户恒为零() {
        assertThat(latestBlock("ck_ai_provider_platform")).contains("tenant_id = 0");
        assertThat(provider().tenantId())
                .as("Provider 是平台级配置（01 D2212）—— 永远不属于某个租户")
                .isZero();
        assertThat(AiProvider.create(
                                ProviderCode.of("ab"),
                                BaseUrl.of("https://api.example.com"),
                                ModelName.of("m"),
                                null,
                                30,
                                2_048,
                                false,
                                NOW)
                        .tenantId())
                .isZero();
    }

    @Test
    @DisplayName("★ 密钥：可空、写库前归一（空白→null），且 toString 不泄明文")
    void 密钥归一与脱敏() {
        assertThat(AiProvider.create(
                                ProviderCode.of("ab"),
                                BaseUrl.of("https://api.example.com"),
                                ModelName.of("m"),
                                "   ",
                                30,
                                2_048,
                                false,
                                NOW)
                        .encryptedApiKey())
                .as("空白密钥归一成 NULL —— 库层 encrypted_api_key 是可空列")
                .isNull();
        assertThat(provider().hasApiKey()).isFalse();
        assertThat(new ApiKey("12345678").toString())
                .as("toString 泄明文会直接进日志")
                .isEqualTo("ApiKey(***)");
        assertThatThrownBy(() -> new ApiKey("1234567"))
                .isInstanceOf(NexoraException.class);
    }

    // ──────────────────────────────────────────────── 调用记录

    @Test
    @DisplayName("★ 调用目的与库层一致（三态）")
    void 调用目的与库层一致() {
        assertThat(names(InvocationPurpose.values())).isEqualTo(inList("ck_ai_invocation_purpose"));
        assertThat(names(InvocationPurpose.values()))
                .containsExactlyInAnyOrder("OPS_ANALYSIS", "SQL_GENERATION", "REPORT_DRAFT");
    }

    @Test
    @DisplayName("★★ 调用状态只有两态：没有 PENDING（append-only 的直接后果）")
    void 调用状态两态() {
        assertThat(names(InvocationStatus.values())).isEqualTo(inList("ck_ai_invocation_status"));
        assertThat(names(InvocationStatus.values())).containsExactlyInAnyOrder("SUCCEEDED", "FAILED");
        assertThat(Arrays.stream(InvocationStatus.values()).map(Enum::name))
                .as("加 PENDING 就等于把「不可变事实」变成可变表（02 §3.1）—— 必须先改迁移")
                .doesNotContain("PENDING");
    }

    @Test
    @DisplayName("★ token 与延迟非负：两侧边界都测，负数一律拒")
    void token与延迟非负() {
        assertThat(latestBlock("ck_ai_invocation_tokens"))
                .contains("prompt_tokens >= 0")
                .contains("completion_tokens >= 0");
        assertThat(latestBlock("ck_ai_invocation_latency")).contains("latency_ms >= 0");

        assertThatCode(() -> TokenUsage.exact(0, 0)).doesNotThrowAnyException();
        assertThatThrownBy(() -> TokenUsage.exact(-1, 0)).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> TokenUsage.exact(0, -1)).isInstanceOf(NexoraException.class);
        assertThat(TokenUsage.approximate(-4, -4).total())
                .as("按字符估算时负数被钳到 0，不会造出负 token")
                .isZero();
        assertThat(TokenUsage.estimated(1, 2).estimated()).isTrue();

        assertThatThrownBy(() -> succeededWithLatency(-1))
                .as("延迟为负 ⇒ 库层会拒，领域层必须先 400")
                .isInstanceOf(NexoraException.class);
        assertThat(succeededWithLatency(0).latencyMs()).isZero();
    }

    @Test
    @DisplayName("★★ 请求摘要 64 位小写 hex：正则逐字同源，SHA-256 产物必须被库层放行")
    void 请求摘要与库层一致() {
        String literal = regexLiteral("ck_ai_invocation_digest");
        assertThat(literal).isEqualTo("^[0-9a-f]{64}$");
        Pattern library = Pattern.compile(literal);

        for (String sample :
                List.of(
                        "0".repeat(64),
                        "a".repeat(64),
                        "A".repeat(64),
                        "0".repeat(63),
                        "0".repeat(65),
                        "g".repeat(64),
                        "")) {
            boolean domain = accepts(() -> new PromptDigest(sample));
            boolean 库层 = library.matcher(sample).matches();
            assertThat(domain)
                    .as("摘要 \"%s…\"：领域层接受=%s，库层正则接受=%s", sample.substring(0, Math.min(4, sample.length())), domain, 库层)
                    .isEqualTo(库层);
        }

        String digest = PromptDigest.of("分析这段日志").value();
        assertThat(digest)
                .as("Core/JVM 的 SHA-256 hex 必须被库层放行（大写或带 - 就会被拒）")
                .hasSize(64)
                .matches("^[0-9a-f]{64}$");
        assertThat(PromptDigest.of("分析这段日志").value())
                .as("同一输入必须得到同一摘要（否则日上限的计数键就散了）")
                .isEqualTo(digest);
        assertThat(PromptDigest.of(null).value()).isEqualTo(PromptDigest.of("").value());
    }

    @Test
    @DisplayName("★★ 错误码与状态是双条件（布尔等值），不是单向 OR")
    void 错误码与状态双条件() {
        String block = latestBlock("ck_ai_invocation_error");
        assertThat(block)
                .as(
                        "写成 `status <> 'FAILED' OR error_code IS NOT NULL` 只挡一半："
                                + "「成功却带错误码」照样落库")
                .contains("(status = 'FAILED') = (error_code IS NOT NULL)")
                .doesNotContain(" OR ");

        // 四象限：领域判据必须与库层表达式同真值
        for (InvocationStatus status : InvocationStatus.values()) {
            for (boolean hasError : List.of(Boolean.TRUE, Boolean.FALSE)) {
                boolean 库层 = (status == InvocationStatus.FAILED) == hasError;
                AiInvocation row =
                        AiInvocation.restore(
                                1L,
                                7L,
                                9L,
                                "openai",
                                "gpt-4o-mini",
                                InvocationPurpose.OPS_ANALYSIS,
                                status,
                                TokenUsage.exact(1, 1),
                                10,
                                hasError ? "AI_TIMEOUT" : null,
                                PromptDigest.of("p"),
                                NOW);
                assertThat(row.isConsistent())
                        .as(
                                "%s 且 errorCode%s：库层放行=%s，领域判据必须一致",
                                status, hasError ? "有值" : "为空", 库层)
                        .isEqualTo(库层);
            }
        }

        AiProvider provider = provider();
        AiInvocation ok =
                AiInvocation.succeeded(
                        7L, provider, InvocationPurpose.OPS_ANALYSIS, TokenUsage.exact(3, 4), 12,
                        PromptDigest.of("p"), NOW);
        assertThat(ok.errorCode()).isNull();
        assertThat(ok.isConsistent()).isTrue();

        assertThatThrownBy(
                        () ->
                                AiInvocation.failed(
                                        7L, provider, InvocationPurpose.OPS_ANALYSIS,
                                        TokenUsage.exact(0, 0), 5, "   ",
                                        PromptDigest.of("p"), NOW))
                .as("「失败但没原因」必须在 400 拦下")
                .isInstanceOf(NexoraException.class);
        AiInvocation bad =
                AiInvocation.failed(
                        7L, provider, InvocationPurpose.OPS_ANALYSIS, TokenUsage.exact(0, 0), 5,
                        "AI_TIMEOUT", PromptDigest.of("p"), NOW);
        assertThat(bad.errorCode()).isEqualTo("AI_TIMEOUT");
        assertThat(bad.isConsistent()).isTrue();
    }

    // ──────────────────────────────────────────────── 分析结论

    @Test
    @DisplayName("★★ findings 用 jsonb_array_length：空数组返回 0 才真的拦住（M20 的 array_length 返回 NULL）")
    void 分析结论必须非空数组() {
        String block = latestBlock("ck_ai_analysis_findings");
        assertThat(block)
                .contains("jsonb_typeof(findings) = 'array'")
                .contains("jsonb_array_length(findings) > 0");
        assertThat(block)
                .as(
                        "M20 的教训：array_length(arr,1) 对空数组返回 NULL，而 CHECK 只在 FALSE 时"
                                + "判违反 ⇒ 空数组静默通过。jsonb_array_length 返回 0，> 0 才生效")
                .doesNotContainPattern("(?<!jsonb_)array_length\\(");

        assertThatThrownBy(() -> AiAnalysis.create(7L, "主题", "结论", List.of(), 1L, NOW))
                .as("空结论列表 = 模型没给出东西 ⇒ 必须 400")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> AiAnalysis.create(7L, "主题", "结论", null, 1L, NOW))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> AiAnalysis.create(7L, "主题", "结论", 若干发现(AiAnalysis.MAX_FINDINGS + 1), 1L, NOW))
                .as("上限 20 条（库层没有对应 CHECK —— 应用层单侧）")
                .isInstanceOf(NexoraException.class);
        assertThatCode(() -> AiAnalysis.create(7L, "主题", "结论", 若干发现(AiAnalysis.MAX_FINDINGS), 1L, NOW))
                .doesNotThrowAnyException();

        AiAnalysis one =
                AiAnalysis.create(
                        7L, "  主题  ", "  结论  ",
                        List.of(AnalysisFinding.of(FindingKind.ANOMALY, "  CPU 高  ")), 1L, NOW);
        assertThat(one.subject()).isEqualTo("主题");
        assertThat(one.summary()).isEqualTo("结论");
        assertThat(one.findings()).hasSize(1);
        assertThat(one.findings().get(0).summary()).isEqualTo("CPU 高");
    }

    @Test
    @DisplayName("★ 主题与结论非空白（btrim 口径），主题列宽 200")
    void 主题与结论非空白() {
        assertThat(latestBlock("ck_ai_analysis_subject")).contains("length(btrim(subject)) > 0");
        assertThat(latestBlock("ck_ai_analysis_summary")).contains("length(btrim(summary)) > 0");
        assertThat(columnWidth("ai_analysis", "subject")).isEqualTo(200);

        assertThatThrownBy(() -> AiAnalysis.create(7L, "   ", "结论", 若干发现(1), 1L, NOW))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> AiAnalysis.create(7L, "主题", "   ", 若干发现(1), 1L, NOW))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> AiAnalysis.create(7L, "a".repeat(201), "结论", 若干发现(1), 1L, NOW))
                .as("上限必须等于 varchar(200)")
                .isInstanceOf(NexoraException.class);
        assertThatCode(() -> AiAnalysis.create(7L, "a".repeat(200), "结论", 若干发现(1), 1L, NOW))
                .doesNotThrowAnyException();
        // ⚠️ 刻意不对称：PG 的 btrim 只去空格，"\t" 库层放行；领域层 isBlank 拒它（更严 = 400）
        assertThatThrownBy(() -> AiAnalysis.create(7L, "\t", "结论", 若干发现(1), 1L, NOW))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★ FindingKind 住在 JSONB 里 —— 库层没有任何约束（如实登记，不编假守卫）")
    void 发现种类无库层约束() {
        assertThat(read(V2200))
                .as("库层只能校验「是数组且非空」，管不了数组元素的种类")
                .doesNotContain("ANOMALY")
                .doesNotContain("ROOT_CAUSE")
                .doesNotContain("SUGGESTED_ACTION");

        assertThatThrownBy(() -> new AnalysisFinding(null, "内容"))
                .as("种类为空只有领域层能拦")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new AnalysisFinding(FindingKind.RISK, "   "))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(
                        () -> new AnalysisFinding(FindingKind.RISK, "a".repeat(AnalysisFinding.MAX_SUMMARY_LENGTH + 1)))
                .isInstanceOf(NexoraException.class);
    }

    // ──────────────────────────────────────────────── SQL 提案

    @Test
    @DisplayName("★ 提案四态与库层一致，状态迁移闭包只有 PROPOSED 有出边")
    void 提案状态与库层一致() {
        assertThat(names(ProposalStatus.values())).isEqualTo(inList("ck_ai_proposal_status"));
        assertThat(names(ProposalStatus.values()))
                .containsExactlyInAnyOrder("PROPOSED", "EXECUTED", "REJECTED", "FAILED");

        int 边 = 0;
        for (ProposalStatus from : ProposalStatus.values()) {
            for (ProposalStatus to : ProposalStatus.values()) {
                if (from.allowedTargets().contains(to)) {
                    边++;
                }
            }
        }
        assertThat(边).as("3 条出边（PROPOSED → EXECUTED/REJECTED/FAILED），其余终态零出边").isEqualTo(3);
        assertThat(ProposalStatus.PROPOSED.allowedTargets())
                .containsExactlyInAnyOrder(
                        ProposalStatus.EXECUTED, ProposalStatus.REJECTED, ProposalStatus.FAILED);
        for (ProposalStatus terminal :
                List.of(ProposalStatus.EXECUTED, ProposalStatus.REJECTED, ProposalStatus.FAILED)) {
            assertThat(terminal.isTerminal()).isTrue();
            assertThat(terminal.allowedTargets()).isEmpty();
        }
        assertThat(ProposalStatus.PROPOSED.isTerminal()).isFalse();
    }

    @Test
    @DisplayName("★★ 执行行数与状态是双条件；四态产出的行全部满足")
    void 提案行数与状态双条件() {
        assertThat(latestBlock("ck_ai_proposal_rows"))
                .as("单向 OR 只挡「执行了却没有行数」，挡不住「没执行却带着行数」")
                .contains("(status = 'EXECUTED') = (executed_rows IS NOT NULL)")
                .doesNotContain(" OR ");

        SqlProposal proposed = 提案();
        SqlProposal executed = proposed.markExecuted(0, NOW);
        SqlProposal failed = proposed.markFailed(NOW);
        SqlProposal rejected = proposed.reject(NOW);

        assertThat(proposed.executedRows()).isNull();
        assertThat(executed.executedRows()).as("0 行是合法结果（查询没命中）").isZero();
        for (SqlProposal row : List.of(proposed, executed, failed, rejected)) {
            assertThat((row.status() == ProposalStatus.EXECUTED) == (row.executedRows() != null))
                    .as("%s 行必须满足库层双条件", row.status())
                    .isTrue();
        }

        assertThatThrownBy(() -> proposed.markExecuted(-1, NOW))
                .as("行数不能为负（库层 INT 无 CHECK，领域层守）")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> executed.markFailed(NOW))
                .as("终态不可再迁移")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> proposed.markExecuted(1, NOW).markExecuted(2, NOW))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★ 校验不通过必须有原因（单向 OR，刻意不对称）；未通过不可执行")
    void 提案校验原因单向() {
        assertThat(latestBlock("ck_ai_proposal_validation"))
                .contains("validation_passed OR validation_message IS NOT NULL");

        assertThat(提案().validationMessage())
                .as("通过时领域层统一写 NULL（库层也放行带原因，是刻意的单向）")
                .isNull();
        assertThatThrownBy(
                        () -> SqlProposal.create(7L, 1L, "查一下", "select 1", false, "   ", 1L, NOW))
                .as("不通过却没说原因 ⇒ 人看不懂为什么被拦")
                .isInstanceOf(NexoraException.class);

        SqlProposal blocked =
                SqlProposal.create(7L, 1L, "查一下", "delete from t", false, "  只读校验：不允许 DELETE  ", 1L, NOW);
        assertThat(blocked.validationPassed()).isFalse();
        assertThat(blocked.validationMessage()).isEqualTo("只读校验：不允许 DELETE");
        assertThatThrownBy(blocked::requireExecutable)
                .as("未通过只读校验的提案不能执行")
                .isInstanceOf(NexoraException.class);

        SqlProposal ok = 提案();
        assertThatCode(ok::requireExecutable).doesNotThrowAnyException();
        assertThatThrownBy(() -> ok.markExecuted(1, NOW).requireExecutable())
                .as("只有 PROPOSED 可执行")
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★ 提案上限：自然语言 2000 / SQL 20000，连接必须指明")
    void 提案上限与库层一致() {
        assertThat(columnWidth("ai_sql_proposal", "natural_language")).isEqualTo(2_000);
        assertThat(SqlProposal.MAX_NL_LENGTH).isEqualTo(2_000);
        assertThat(SqlProposal.MAX_SQL_LENGTH).isEqualTo(20_000);

        assertThatCode(() -> SqlProposal.create(7L, 1L, "a".repeat(2_000), "select 1", true, null, 1L, NOW))
                .doesNotThrowAnyException();
        assertThatThrownBy(
                        () -> SqlProposal.create(7L, 1L, "a".repeat(2_001), "select 1", true, null, 1L, NOW))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(
                        () -> SqlProposal.create(7L, 1L, "查", "a".repeat(20_001), true, null, 1L, NOW))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> SqlProposal.create(7L, 0L, "查", "select 1", true, null, 1L, NOW))
                .as("必须指明 M17 的连接")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> SqlProposal.create(7L, 1L, "  ", "select 1", true, null, 1L, NOW))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> SqlProposal.create(7L, 1L, "查", "   ", true, null, 1L, NOW))
                .isInstanceOf(NexoraException.class);
    }

    // ──────────────────────────────────────────────── 结构

    @Test
    @DisplayName("★ 结构：跨模块软引用 / 两张表 append-only / 编码全局唯一 / 无占位符")
    void 结构与迁移纪律() {
        String sql = read(V2200);
        assertThat(sql)
                .as("provider_id / connection_id / invocation_id 都不建外键（跨模块或只存 id）")
                .containsPattern("provider_id\\s+BIGINT\\s+NOT NULL\\s*,")
                .containsPattern("connection_id\\s+BIGINT\\s+NOT NULL\\s*,");
        assertThat(sql)
                .as("⚠️ 本模块没有 conversation / message 表（§32 第一句否掉独立聊天窗口）")
                .doesNotContain("ai_conversation")
                .doesNotContain("ai_message");

        assertThat(sql)
                .as("Provider 是平台级 ⇒ 编码全局唯一，不是 (tenant_id, code)")
                .contains("CONSTRAINT uk_ai_provider_code UNIQUE (code)");

        for (String table : List.of("ai_invocation", "ai_analysis")) {
            String ddl = tableDdl(sql, table);
            assertThat(ddl)
                    .as("%s 是 append-only：没有 version / updated_at / deleted_at", table)
                    .doesNotContain("version")
                    .doesNotContain("updated_at")
                    .doesNotContain("deleted_at");
        }

        for (String migration : MIGRATIONS) {
            assertThat(read(migration))
                    .as("%s 里出现了「美元符紧跟左花括号」—— Flyway 会当占位符，应用起不来", migration)
                    .doesNotContain("${");
        }
    }

    // ──────────────────────────────────────────────── 夹具

    private static AiProvider provider() {
        return provider(30, 2_048);
    }

    private static AiProvider provider(int timeoutSeconds, int maxOutputTokens) {
        return AiProvider.restore(
                9L,
                0L,
                ProviderCode.of("openai"),
                AiProviderKind.OPENAI_COMPATIBLE,
                BaseUrl.of("https://api.example.com/v1"),
                ModelName.of("gpt-4o-mini"),
                null,
                timeoutSeconds,
                maxOutputTokens,
                false,
                true,
                0L,
                NOW,
                NOW);
    }

    private static AiProvider createProvider(int timeoutSeconds, int maxOutputTokens) {
        return AiProvider.create(
                ProviderCode.of("ab"),
                BaseUrl.of("https://api.example.com"),
                ModelName.of("m"),
                null,
                timeoutSeconds,
                maxOutputTokens,
                false,
                NOW);
    }

    private static AiInvocation succeededWithLatency(int latencyMs) {
        return AiInvocation.succeeded(
                7L, provider(), InvocationPurpose.OPS_ANALYSIS, TokenUsage.exact(1, 1), latencyMs,
                PromptDigest.of("p"), NOW);
    }

    private static SqlProposal 提案() {
        return SqlProposal.create(7L, 1L, "查一下最近的失败任务", "select 1", true, null, 1L, NOW);
    }

    private static List<AnalysisFinding> 若干发现(int count) {
        List<AnalysisFinding> findings = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            findings.add(AnalysisFinding.of(FindingKind.ANOMALY, "发现 " + index));
        }
        return findings;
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
     * 取某表某列的 {@code varchar(n)} 宽度。
     *
     * @param table  表名（不含 schema）
     * @param column 列名
     * @return 宽度
     */
    private static int columnWidth(String table, String column) {
        String ddl = tableDdl(read(V2200), table);
        Matcher matcher =
                Pattern.compile(
                                "\\b" + Pattern.quote(column) + "\\s+(?:varchar|char)\\((\\d+)\\)",
                                Pattern.CASE_INSENSITIVE)
                        .matcher(ddl);
        assertThat(matcher.find()).as("%s.%s 不是定长/变长字符串列", table, column).isTrue();
        return Integer.parseInt(matcher.group(1));
    }

    /**
     * 取某表某 {@code INT} 列的默认值。
     *
     * @param table  表名（不含 schema）
     * @param column 列名
     * @return 默认值
     */
    private static int columnDefault(String table, String column) {
        Matcher matcher =
                Pattern.compile("\\b" + Pattern.quote(column) + "\\s+INT\\s+NOT NULL DEFAULT (\\d+)")
                        .matcher(tableDdl(read(V2200), table));
        assertThat(matcher.find()).as("%s.%s 没有 INT 默认值", table, column).isTrue();
        return Integer.parseInt(matcher.group(1));
    }

    /**
     * 截出某张表的建表语句。
     *
     * @param sql   迁移全文
     * @param table 表名（不含 schema）
     * @return 建表语句片段
     */
    private static String tableDdl(String sql, String table) {
        int start = sql.indexOf("CREATE TABLE platform." + table + " (");
        assertThat(start).as("找不到建表语句 %s", table).isNotNegative();
        int end = sql.indexOf("\n);", start);
        assertThat(end).isGreaterThan(start);
        return sql.substring(start, end);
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
                AiEnumConsistencyTest.class.getClassLoader().getResourceAsStream(resource)) {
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
     * 不剥的话，断言「某段文字存在」会被<strong>注释里的同段文字</strong>满足 ⇒ 假绿；
     * 解析器也可能读出注释里的「规则」⇒ 假红。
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

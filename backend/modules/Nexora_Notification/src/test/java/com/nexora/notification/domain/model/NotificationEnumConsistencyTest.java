package com.nexora.notification.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.notification.domain.NotificationErrorCode;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.lang.reflect.RecordComponent;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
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
 * 枚举 / 值对象与库层 {@code CHECK} 约束的一致性（M20 的枚举守卫）。
 *
 * <h2>★★ 最值钱的一条：{@code ck_notification_workflow_channels_not_empty} 被定义了两次</h2>
 * <p>{@code V2000} 写的是 {@code CHECK (array_length(channels, 1) >= 1)}。而 PostgreSQL 的
 * {@code array_length} 对<strong>空数组</strong>返回 <strong>{@code NULL}</strong>（不是 0），
 * 且 <strong>{@code CHECK} 只在表达式为 {@code FALSE} 时才判违反</strong> ——
 * {@code NULL} 是「未知」，<strong>视为通过</strong>。因此那条约束对空数组
 * <strong>完全不生效</strong>：空渠道数组插得进去，于是「启用了但一个渠道都没有」的工作流
 * 能建出来，通知静默地发不出去。
 *
 * <p>{@code V2001} 把它换成 {@code cardinality(channels) >= 1}（对空数组返回 0）。
 * 本测试因此<strong>必须取最后一次定义</strong>，并断言它用的是 {@code cardinality}、
 * <strong>不含</strong> {@code array_length}。
 *
 * <h2>★ 第二值钱：投递的四条「单维度」形状约束合起来是<u>双条件</u></h2>
 * <p>{@code status <> 'DELIVERED' OR delivered_at IS NOT NULL} 与
 * {@code status = 'DELIVERED' OR delivered_at IS NULL} 是一对逆否命题 ——
 * 合起来等价于「{@code delivered_at} 有值 <strong>当且仅当</strong> {@code status = 'DELIVERED'}」。
 * 少任何一条都会让「已送达却没时刻」或「待投递却有时刻」写进去。
 * 用例 {@code 投递时刻与状态是双条件} 穷举 {@code 4 状态 × 2 时刻} 共 8 种组合。
 *
 * <h2>★ 第三条：迁移文件里不得出现「美元符紧跟左花括号」</h2>
 * <p>Flyway 会把它当成<strong>自己的占位符</strong>，解析阶段直接失败
 * （{@code No value provided for placeholder}）—— 而那个错误<strong>只在真跑 Flyway 时</strong>
 * 出现，{@code psql} 手工执行 DDL 永远发现不了。{@code V2000} 用正则 {@code '\$\{'} 表达它。
 */
class NotificationEnumConsistencyTest {

    private static final String V2000 = "db/migration/notification/V2000__notification_core.sql";
    private static final String V2001 =
            "db/migration/notification/V2001__fix_workflow_channels_not_empty.sql";
    private static final String V2002 = "db/migration/notification/V2002__workflow_recipients.sql";
    private static final String V2004 =
            "db/migration/notification/V2004__notification_delivery_suppressed.sql";

    /** 按版本升序——顺序即语义，后出现的定义覆盖先出现的。 */
    private static final List<String> MIGRATIONS = List.of(V2000, V2001, V2002, V2004);

    private static final Pattern IN_LIST = Pattern.compile("IN\\s*\\(([^)]*)\\)");
    private static final Pattern QUOTED = Pattern.compile("'([^']*)'");
    private static final Pattern REGEX_LITERAL = Pattern.compile("~\\*?\\s*'([^']*)'");
    private static final Pattern NOT_MATCH_LITERAL = Pattern.compile("!~\\*?\\s*'([^']*)'");
    private static final Pattern LESS_EQUAL_INT = Pattern.compile("<=\\s*(\\d+)");
    private static final Pattern COLUMN_WIDTH = Pattern.compile("(?:varchar|char)\\((\\d+)\\)");

    /**
     * 「{@code status <比较符> 'X' OR <条件>}」形态。
     *
     * <p>⚠️ 本模块刻意把状态机拆成<strong>一条约束管一个维度</strong>
     * （{@code V2000} 的注释：状态取值非法时这几条用 {@code status <> 'X'} 写，
     * 对非法值恒为 TRUE，<strong>不会同时命中</strong>，因此 PG 报哪一条是确定的）。
     */
    private static final Pattern SHAPE_RULE =
            Pattern.compile("status\\s*(<>|=)\\s*'([A-Z]+)'\\s+OR\\s+([^)]+)");

    /** 「看起来像凭据」的字段名——{@code ProviderConfig} 与 {@code NotificationProvider} 都不得有。 */
    private static final Pattern CREDENTIAL_FIELD =
            Pattern.compile("password|passwd|secret|token|apikey|api_key|privatekey");

    private static final Instant NOW = Instant.parse("2026-10-30T00:00:00Z");

    private static final TemplateCode CODE = new TemplateCode("task.assigned");

    // ──────────────────────────────────────────────── 渠道 / 状态

    @Test
    @DisplayName("★ 渠道四个值：三处 IN 列表 + 一处 ARRAY 子集，四份清单必须完全一致")
    void 渠道清单在四处一致() {
        Set<String> names = names(NotificationChannel.values());
        assertThat(names).containsExactlyInAnyOrder("EMAIL", "SMS", "IN_APP", "WEBHOOK");

        for (String constraint :
                List.of(
                        "ck_notification_provider_channel",
                        "ck_notification_preference_channel",
                        "ck_notification_delivery_channel")) {
            assertThat(inList(constraint))
                    .as("%s 必须与 NotificationChannel 一一对应", constraint)
                    .isEqualTo(names);
        }

        // 工作流用「数组是子集」表达（channels <@ ARRAY[...]），不是 IN 列表
        String workflowBlock = latestBlock("ck_notification_workflow_channels_valid");
        assertThat(workflowBlock).contains("<@ ARRAY[");
        assertThat(quoted(workflowBlock))
                .as("channels <@ ARRAY[...] 里的清单也必须一致")
                .isEqualTo(names);

        // requiresProvider 只对 IN_APP 为假（它读写本模块自己的库）
        Set<String> requiring = new LinkedHashSet<>();
        for (NotificationChannel channel : NotificationChannel.values()) {
            if (channel.requiresProvider()) {
                requiring.add(channel.name());
            }
        }
        Set<String> notRequiring = new LinkedHashSet<>(names);
        notRequiring.removeAll(requiring);
        assertThat(notRequiring).containsExactly("IN_APP");
    }

    @Test
    @DisplayName("NotificationStatus 的取值集合 == ck_notification_status；isTerminal 恰是后三个")
    void 通知状态与库层一致() {
        assertThat(names(NotificationStatus.values())).isEqualTo(inList("ck_notification_status"));
        assertThat(inList("ck_notification_status"))
                .containsExactlyInAnyOrder("PENDING", "DELIVERING", "DELIVERED", "PARTIAL", "FAILED");

        Set<String> terminal = new LinkedHashSet<>();
        for (NotificationStatus status : NotificationStatus.values()) {
            if (status.isTerminal()) {
                terminal.add(status.name());
            }
        }
        assertThat(terminal).containsExactlyInAnyOrder("DELIVERED", "PARTIAL", "FAILED");
        assertThat(NotificationStatus.DELIVERED.delivered()).isTrue();
        assertThat(NotificationStatus.PARTIAL.delivered())
                .as("PARTIAL 可能意味着站内信发出去了——不能用 delivered() 判断「用户能不能看到」")
                .isFalse();
    }

    @Test
    @DisplayName("DeliveryStatus 的取值集合 == ck_notification_delivery_status；isTerminal 恰是后三个")
    void 投递状态与库层一致() {
        assertThat(names(DeliveryStatus.values()))
                .isEqualTo(inList("ck_notification_delivery_status"));
        // ⚠️ O-50 之后是**五个**值，且 `ck_notification_delivery_status` 被定义了两次
        //    （V2000 建四值、V2004 DROP 后重建五值）—— 守卫取**最后一次**才拿到真的那一版。
        //    只改 Java 不改迁移 ⇒ 插 SUPPRESSED 行会被库层直接拒绝，而单测全绿。
        assertThat(inList("ck_notification_delivery_status"))
                .containsExactlyInAnyOrder(
                        "PENDING", "SENDING", "DELIVERED", "FAILED", "SUPPRESSED");

        Set<String> terminal = new LinkedHashSet<>();
        for (DeliveryStatus status : DeliveryStatus.values()) {
            if (status.isTerminal()) {
                terminal.add(status.name());
            }
        }
        assertThat(terminal).containsExactlyInAnyOrder("DELIVERED", "FAILED", "SUPPRESSED");
    }

    // ──────────────────────────────────────────────── ★★ 双条件

    @Test
    @DisplayName("★★ delivered_at ⟺ status='DELIVERED'：两条逆否约束合起来是双条件，穷举 8 组合")
    void 投递时刻与状态是双条件() {
        List<ShapeRule> rules = shapeRules();
        List<ShapeRule> aboutDeliveredAt =
                rules.stream().filter(rule -> rule.column().equals("delivered_at")).toList();
        assertThat(aboutDeliveredAt)
                .as(
                        "delivered_at 的两条约束必须成对："
                                + "(status <> 'DELIVERED' OR delivered_at IS NOT NULL) 与 "
                                + "(status = 'DELIVERED' OR delivered_at IS NULL)")
                .hasSize(2);

        // 一条「<>（除非不是 X）」、一条「=（除非是 X）」——方向必须相反
        assertThat(aboutDeliveredAt.stream().map(ShapeRule::negated).collect(Collectors.toSet()))
                .containsExactlyInAnyOrder(true, false);

        for (DeliveryStatus status : DeliveryStatus.values()) {
            for (boolean hasDeliveredAt : new boolean[] {true, false}) {
                boolean dbAccepts = acceptsByRules(aboutDeliveredAt, status, 1, 3, hasDeliveredAt);
                boolean expected = hasDeliveredAt == (status == DeliveryStatus.DELIVERED);
                assertThat(dbAccepts)
                        .as(
                                "status=%s, delivered_at %s：库层判定 %s，"
                                        + "「有值当且仅当 DELIVERED」要求 %s",
                                status, hasDeliveredAt ? "有值" : "为 NULL", dbAccepts, expected)
                        .isEqualTo(expected);
            }
        }

        // 领域层产出的四个状态都落在库层放行集合里
        NotificationDelivery delivery = 投递(3);
        assertThat(非空时刻(delivery)).as("新建：PENDING，无时刻").isFalse();
        delivery.claim(NOW);
        assertThat(delivery.status()).isEqualTo(DeliveryStatus.SENDING);
        assertThat(非空时刻(delivery)).as("SENDING 不得有投递时刻").isFalse();
        delivery.succeed(DeliveryOutcome.of("200", "ok"), NOW);
        assertThat(delivery.status()).isEqualTo(DeliveryStatus.DELIVERED);
        assertThat(非空时刻(delivery)).as("DELIVERED 必须有投递时刻").isTrue();

        NotificationDelivery failed = 投递(1);
        failed.claim(NOW);
        assertThat(failed.fail(DeliveryOutcome.of("500", "boom"), NOW))
                .as("max=1 时一次失败即用尽")
                .isTrue();
        assertThat(failed.status()).isEqualTo(DeliveryStatus.FAILED);
        assertThat(非空时刻(failed)).as("FAILED 不得有投递时刻").isFalse();
    }

    @Test
    @DisplayName("★ attempt_count 三条形状：SENDING ⟹ ≥1、FAILED ⟹ ≥max、0 ≤ count ≤ max")
    void 投递尝试次数形状与库层一致() {
        String attempts = latestBlock("ck_notification_delivery_attempts");
        assertThat(attempts)
                .contains("attempt_count >= 0")
                .contains("max_attempts > 0")
                .contains("attempt_count <= max_attempts");

        List<ShapeRule> rules = shapeRules();
        Map<String, String> byStatus =
                rules.stream()
                        .filter(rule -> rule.column().equals("attempt_count"))
                        .collect(
                                Collectors.toMap(
                                        ShapeRule::status,
                                        rule -> rule.condition().trim(),
                                        (left, right) -> left,
                                        java.util.LinkedHashMap::new));
        assertThat(byStatus)
                .as("两条 attempt_count 约束：SENDING 至少试过 1 次、FAILED 必须试够")
                .containsOnlyKeys("SENDING", "FAILED");
        assertThat(byStatus.get("SENDING")).isEqualTo("attempt_count >= 1");
        assertThat(byStatus.get("FAILED")).isEqualTo("attempt_count >= max_attempts");

        // 领域层：SENDING 一定伴随 attempt ≥ 1（claim 同时递增）
        NotificationDelivery delivery = 投递(3);
        delivery.claim(NOW);
        assertThat(delivery.attemptCount()).isEqualTo(1);
        assertThat(delivery.status()).isEqualTo(DeliveryStatus.SENDING);

        // FAILED 一定意味着试够了（nextAfterFailure 是重试上限的唯一实现）
        NotificationDelivery limited = 投递(2);
        limited.claim(NOW);
        assertThat(limited.fail(null, NOW)).isFalse();
        assertThat(limited.status()).isEqualTo(DeliveryStatus.PENDING);
        limited.claim(NOW);
        assertThat(limited.fail(null, NOW)).isTrue();
        assertThat(limited.status()).isEqualTo(DeliveryStatus.FAILED);
        assertThat(limited.attemptCount()).isEqualTo(limited.maxAttempts());

        // 已达上限后不得再领取（否则「上限」形同虚设）
        assertThatThrownBy(() -> limited.claim(NOW)).isInstanceOf(NexoraException.class);

        // 上限必须为正、已尝试次数必须在 0..max 之内
        assertThatThrownBy(() -> 投递(0)).isInstanceOf(NexoraException.class);
        assertThatThrownBy(
                        () ->
                                NotificationDelivery.restore(
                                        1L, 1L, 1L, NotificationChannel.EMAIL, "smtp",
                                        DeliveryStatus.PENDING, 4, 3, null, null, null, NOW, NOW))
                .as("已尝试次数超过上限的行说明有人绕过领域层写了库")
                .isInstanceOf(NexoraException.class);
    }

    // ──────────────────────────────────────────────── ★★ O-50 SUPPRESSED

    @Test
    @DisplayName("★★ O-50：SUPPRESSED ⟹ 从未尝试 + 原因与状态<u>同进同退</u>（布尔等值，两个方向都拦）")
    void 被拦投递行的形状与库层一致() {
        // ① 状态取值必须**重定义**过：只改 Java 不改迁移 ⇒ 插 SUPPRESSED 行被库层拒绝
        assertThat(blocks("ck_notification_delivery_status"))
                .as("V2000 建四值、V2004 DROP 后重建五值——两次带 CHECK 的定义")
                .hasSize(2);

        // ② 「从未尝试」：SUPPRESSED ⟹ attempt_count = 0
        List<ShapeRule> rules = shapeRules("ck_notification_delivery_suppressed_shape");
        assertThat(rules).hasSize(1);
        assertThat(rules.get(0).negated())
                .as("必须是 `status <> 'SUPPRESSED' OR …` 形态")
                .isTrue();
        assertThat(rules.get(0).status()).isEqualTo("SUPPRESSED");
        assertThat(rules.get(0).column()).isEqualTo("attempt_count");
        assertThat(rules.get(0).condition()).isEqualTo("attempt_count = 0");
        for (int attemptCount : new int[] {0, 1, 3}) {
            assertThat(acceptsByRules(rules, DeliveryStatus.SUPPRESSED, attemptCount, 3, false))
                    .as("SUPPRESSED 且 attempt_count=%s", attemptCount)
                    .isEqualTo(attemptCount == 0);
        }
        // ⚠️ 成对：别的状态**不受**这条约束（否则 PENDING 一建就被拒）
        for (DeliveryStatus status : DeliveryStatus.values()) {
            if (status == DeliveryStatus.SUPPRESSED) {
                continue;
            }
            assertThat(acceptsByRules(rules, status, 3, 3, status == DeliveryStatus.DELIVERED))
                    .as("%s 不该被 suppressed_shape 影响", status)
                    .isTrue();
        }

        // ③ 「为什么没发」必须查得到，且**不能**用没有原因的 SUPPRESSED 蒙过去 ——
        //    布尔等值 `(A) = (B)` 是唯一两个方向都拦的写法；
        //    写成 `status <> 'SUPPRESSED' OR suppressed_reason IS NOT NULL` 只拦一半。
        String reasonBlock = latestBlock("ck_notification_delivery_suppressed_reason");
        assertThat(reasonBlock)
                .as("必须是布尔等值，不能是单侧 OR")
                .contains("(status = 'SUPPRESSED') = (suppressed_reason IS NOT NULL)");
        assertThat(reasonBlock)
                .as("单侧 OR 只拦「有 SUPPRESSED 却没原因」，漏掉「有原因却没标 SUPPRESSED」")
                .doesNotContain("status <> 'SUPPRESSED' OR");

        // ④ 领域层：新建就是终态、无尝试、无时刻，且原因必填
        NotificationDelivery suppressed =
                NotificationDelivery.suppressed(
                        1L, 1L, NotificationChannel.EMAIL, "PREFERENCE_OFF", NOW);
        assertThat(suppressed.status()).isEqualTo(DeliveryStatus.SUPPRESSED);
        assertThat(suppressed.suppressed()).isTrue();
        assertThat(suppressed.attemptCount()).isZero();
        assertThat(suppressed.deliveredAt()).isNull();
        assertThat(suppressed.suppressedReason()).isEqualTo("PREFERENCE_OFF");
        assertThatThrownBy(
                        () ->
                                NotificationDelivery.suppressed(
                                        1L, 1L, NotificationChannel.EMAIL, "  ", NOW))
                .as("没有原因的 SUPPRESSED 行等于「查不到为什么没发」")
                .isInstanceOf(NexoraException.class);
        // ⚠️ 成对：非 SUPPRESSED 行**不得**带原因（restore 归一成 null，与库层同向）
        assertThat(
                        NotificationDelivery.restore(
                                        1L, 1L, 1L, NotificationChannel.EMAIL, "smtp",
                                        DeliveryStatus.PENDING, 0, 3, null, "PREFERENCE_OFF",
                                        null, NOW, NOW)
                                .suppressedReason())
                .as("非 SUPPRESSED 行带原因是数据写坏了 —— 领域层归一成 null，与布尔等值约束同向")
                .isNull();
    }

    // ──────────────────────────────────────────────── ★★ V2001

    @Test
    @DisplayName("★★ 工作流渠道非空：最后一次定义必须是 cardinality（V2001 修的是「空数组静默放过」）")
    void 工作流渠道非空用cardinality() {
        List<String> blocks = blocks("ck_notification_workflow_channels_not_empty");
        assertThat(blocks)
                .as("V2000 建、V2001 DROP 后重建——两次带 CHECK 的定义")
                .hasSize(2);

        assertThat(blocks.get(0))
                .as("V2000 的原写法：array_length 对空数组返回 NULL，CHECK 把 NULL 当通过 ⇒ 对空数组不生效")
                .contains("array_length");

        String latest = blocks.get(blocks.size() - 1);
        assertThat(latest)
                .as(
                        "必须取 V2001 重建后的定义：cardinality 对空数组返回 0，"
                                + "否则「启用了但一个渠道都没有」的工作流能建出来")
                .contains("cardinality(channels) >= 1")
                .doesNotContain("array_length");

        // 另一条约束也拦不住空数组：空集是任何集合的子集
        assertThat(latestBlock("ck_notification_workflow_channels_valid"))
                .as("channels <@ ARRAY[...] 对空数组恒为 TRUE，因此非空必须由 cardinality 单独管")
                .contains("<@");

        // 领域层：空渠道列表被拒
        assertThatThrownBy(
                        () ->
                                new NotificationWorkflow(
                                        1L, new EventCode("task.assigned"), CODE, List.of(),
                                        "alice", NOW))
                .isInstanceOf(NexoraException.class);
        assertThatCode(
                        () ->
                                new NotificationWorkflow(
                                        1L, new EventCode("task.assigned"), CODE,
                                        List.of(NotificationChannel.EMAIL), "alice", NOW))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("★ 工作流渠道不得重复——库层管不了（数组包含只保证取值在集合里）")
    void 工作流渠道不得重复() {
        // ⚠️ 库层没有「元素不重复」的约束（PG 不许 CHECK 里写子查询）⇒ 单侧守卫
        assertThat(latestBlock("ck_notification_workflow_channels_valid"))
                .as("若这条约束开始出现去重语义，说明库层补了守卫——请把本用例改成双向")
                .doesNotContain("cardinality");

        NotificationWorkflow workflow = 工作流();
        assertThatThrownBy(
                        () ->
                                new NotificationWorkflow(
                                        1L, new EventCode("task.assigned"), CODE,
                                        List.of(NotificationChannel.EMAIL, NotificationChannel.EMAIL),
                                        "alice", NOW))
                .as("重复渠道 = 同一条通知被发两次（两条投递行各自独立重试）")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(
                        () ->
                                workflow.update(
                                        CODE,
                                        List.of(NotificationChannel.SMS, NotificationChannel.SMS),
                                        "alice", NOW))
                .isInstanceOf(NexoraException.class);
    }

    // ──────────────────────────────────────────────── 形状同源

    @Test
    @DisplayName("★ 模板码 / 事件码（点分两段）与偏好分类（单段）形状同源")
    void 码形状与库层一致() {
        // ★ 强断言：库层三条正则必须与 CodePatterns 的**逐字相同**（javadoc 声称「逐字相同」）
        String dotted = regexLiteral("ck_notification_template_code_format");
        assertThat(dotted)
                .as("模板码的库层正则必须逐字等于 ^CodePatterns.DOTTED$")
                .isEqualTo("^" + CodePatterns.DOTTED + "$");
        assertThat(regexLiteral("ck_notification_workflow_event_format"))
                .as("事件码与模板码共享形状 —— 两处各写一份就会漂移")
                .isEqualTo(dotted);
        String segment = regexLiteral("ck_notification_preference_category_format");
        assertThat(segment)
                .as(
                        "分类是模板码的<u>首段</u> ⇒ 库层必须是 ^SEGMENT$ 而不是另一条规则"
                                + "（SEGMENT=%s）",
                        CodePatterns.SEGMENT)
                .isEqualTo("^" + CodePatterns.SEGMENT + "$");
        assertThat(dotted)
                .as("点分正则必须内嵌同一段——否则「模板建得出来、工作流存不进去」")
                .contains(CodePatterns.SEGMENT);

        Pattern dottedDb = Pattern.compile(dotted);
        Pattern segmentDb = Pattern.compile(segment);

        for (String probe : List.of(
                "task.assigned",
                "task.assigned.v2",
                "a.b",
                "system.maintenance",
                "task",
                "Task.assigned",
                "task.Assigned",
                "task..assigned",
                ".task",
                "task.",
                "task_assigned",
                "task assigned",
                "1task.assigned",
                "task.1assigned",
                "")) {
            boolean dbDotted = dottedDb.matcher(probe).matches();
            assertThat(accepts(() -> new TemplateCode(probe)))
                    .as("模板码 \"%s\"：库层判定 %s", probe, dbDotted)
                    .isEqualTo(dbDotted);
            assertThat(accepts(() -> new EventCode(probe)))
                    .as("事件码 \"%s\"：库层判定 %s", probe, dbDotted)
                    .isEqualTo(dbDotted);

            boolean dbSegment = segmentDb.matcher(probe).matches();
            assertThat(accepts(() -> new PreferenceCategory(probe)))
                    .as("分类 \"%s\"：库层判定 %s", probe, dbSegment)
                    .isEqualTo(dbSegment);
        }

        // 「分类 = 模板码的首段」这条关系本身：首段必然合法，无需再校验
        for (String code : List.of("task.assigned", "requirement.status-changed", "a.b.c")) {
            TemplateCode templateCode = new TemplateCode(code);
            assertThat(templateCode.preferenceCategory().value())
                    .isEqualTo(templateCode.category());
            assertThat(accepts(() -> new PreferenceCategory(templateCode.category()))).isTrue();
        }
    }

    // ──────────────────────────────────────────────── ★ 凭据

    @Test
    @DisplayName("★ 配置不得含凭据键：库层清单与 ProviderConfig.FORBIDDEN_KEYS 同源（大小写不敏感）")
    void 配置不得含凭据键() {
        String block = latestBlock("ck_notification_provider_config_no_secret");
        assertThat(block).contains("?| ARRAY[");
        Set<String> libraryRaw = quoted(block);
        Set<String> libraryKeys =
                libraryRaw.stream()
                        .map(key -> key.toLowerCase(Locale.ROOT))
                        .collect(Collectors.toCollection(LinkedHashSet::new));
        assertThat(libraryKeys)
                .as("库层写的是 apiKey（驼峰），领域层按小写比较 ⇒ 比较前必须归一")
                .isEqualTo(ProviderConfig.FORBIDDEN_KEYS);

        // 领域层：五个键的任意大小写都被拒
        for (String key : ProviderConfig.FORBIDDEN_KEYS) {
            for (String variant : List.of(key, key.toUpperCase(Locale.ROOT), " " + key + " ")) {
                assertThatThrownBy(() -> new ProviderConfig(Map.of(variant, "x"), null))
                        .as("配置键 \"%s\" 必须被拒（凭据只存引用，不存值）", variant)
                        .isInstanceOf(NexoraException.class);
            }
        }

        // ⚠️ 刻意不对称：库层 ?| 是**大小写敏感**的键匹配，且清单里只有驼峰的 'apiKey'
        //    ⇒ {"APIKEY": ...} 库层放行、领域层拒绝 —— 领域层更严 = 400 而不是 500，方向安全。
        assertThat(libraryRaw)
                .as("库层清单里只有驼峰 'apiKey'，没有全小写形态 ⇒ 大写键它拦不住，靠领域层兜住")
                .contains("apiKey")
                .doesNotContain("apikey");

        assertThatCode(() -> new ProviderConfig(Map.of("host", "smtp.example.com"), null))
                .doesNotThrowAnyException();
        assertThatCode(() -> new ProviderConfig(Map.of(), "notification/smtp/main"))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("★ ProviderConfig 只有两个分量，整条链上不得有凭据字段（反射守）")
    void 配置类没有凭据字段() {
        Set<String> components =
                Arrays.stream(ProviderConfig.class.getRecordComponents())
                        .map(RecordComponent::getName)
                        .collect(Collectors.toCollection(LinkedHashSet::new));
        assertThat(components)
                .as("凭据只能以「引用（键名）」的形式出现——加一个 apiKey 字段不会被任何行为测试发现")
                .containsExactlyInAnyOrder("settings", "credentialRef");

        for (Class<?> type : List.of(ProviderConfig.class, NotificationProvider.class)) {
            List<String> exempted = new java.util.ArrayList<>();
            for (Field field : type.getDeclaredFields()) {
                String name = field.getName().toLowerCase(Locale.ROOT);
                boolean looksLikeCredential = CREDENTIAL_FIELD.matcher(name).find();
                // ⚠️ 2026-10-31（O-49）：`boolean hasSecret` 是**标志位**，不是凭据材料 ——
                //    「知道有没有配」与「拿着它」是两件事，界面与可用性判定只需要前者。
                //    豁免条件必须是「**boolean** 且以 has 开头」：`String secret` 仍然红。
                boolean flagOnly = field.getType() == boolean.class && name.startsWith("has");
                if (flagOnly && looksLikeCredential) {
                    exempted.add(field.getName());
                }
                assertThat(looksLikeCredential && !flagOnly)
                        .as(
                                "%s.%s 看起来是凭据字段 —— 本模块只存凭据的密文/引用（02 §四 第 4 条）",
                                type.getSimpleName(), field.getName())
                        .isFalse();
            }
            // ⚠️ 豁免名单要**钉死**：否则下次有人加 `String hasSecret` 之外的擦边字段时，
            //    豁免会静默扩大，而这条守卫看起来还绿着。
            if (type == NotificationProvider.class) {
                assertThat(exempted)
                        .as("豁免的「标志位」必须恰好是 hasSecret —— 多一个都要有理由")
                        .containsExactly("hasSecret");
            } else {
                assertThat(exempted)
                        .as("ProviderConfig 一个都不该豁免 —— 它连标志位都不该有")
                        .isEmpty();
            }
        }
    }

    @Test
    @DisplayName("★ credentialRef 可空但不得空白：空串会让「没配」与「配了个空的」无法区分")
    void 凭据引用形状与库层一致() {
        assertThat(latestBlock("ck_notification_provider_credential_ref_shape"))
                .contains("credential_ref IS NULL OR")
                .contains("length(btrim(credential_ref)) > 0");
        assertThat(columnWidth("platform.notification_provider", "credential_ref"))
                .isEqualTo(ProviderConfig.CREDENTIAL_REF_MAX_LENGTH);

        assertThat(new ProviderConfig(Map.of(), null).credentialRef()).isNull();
        assertThat(new ProviderConfig(Map.of(), "  notification/smtp/main  ").credentialRef())
                .as("trim 之后才是库层看到的值")
                .isEqualTo("notification/smtp/main");
        assertThatThrownBy(() -> new ProviderConfig(Map.of(), "   "))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new ProviderConfig(Map.of(), "a".repeat(257)))
                .isInstanceOf(NexoraException.class);
        assertThatCode(() -> new ProviderConfig(Map.of(), "a".repeat(256)))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("★ Provider 不得配 IN_APP（领域比库层严：库层的 channel 约束是四渠道通用枚举）")
    void Provider渠道比库层更严() {
        // 库层允许 IN_APP（通用枚举校验）—— 领域层拒绝，方向安全
        assertThat(inList("ck_notification_provider_channel")).contains("IN_APP");
        assertThatThrownBy(
                        () ->
                                new NotificationProvider(
                                        1L, NotificationChannel.IN_APP, "inapp",
                                        ProviderConfig.empty(), "alice", NOW))
                .as("站内信不经过任何外部服务——为它配 Provider 会是一条永远不会被读到的死配置")
                .isInstanceOf(NexoraException.class);
        assertThatCode(
                        () ->
                                new NotificationProvider(
                                        1L, NotificationChannel.EMAIL, "smtp",
                                        new ProviderConfig(Map.of("host", "smtp.example.com"), null),
                                        "alice", NOW))
                .doesNotThrowAnyException();

        // WEBHOOK 必须配 https 目标（否则是一条注定失败的死配置）
        assertThatThrownBy(
                        () ->
                                new NotificationProvider(
                                        1L, NotificationChannel.WEBHOOK, "hook",
                                        ProviderConfig.empty(), "alice", NOW))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(
                        () ->
                                new NotificationProvider(
                                        1L, NotificationChannel.WEBHOOK, "hook",
                                        new ProviderConfig(Map.of("url", "http://a/b"), null),
                                        "alice", NOW))
                .as("Webhook 只收 https（第 1 道闸在值对象）")
                .isInstanceOf(NexoraException.class);
    }

    // ──────────────────────────────────────────────── ★ 占位符

    @Test
    @DisplayName("★ 渲染后正文不得残留占位符；迁移文件里不得出现「美元符紧跟左花括号」")
    void 正文不得残留占位符() {
        // ⚠️⚠️ Flyway 会把字面量当成自己的占位符，解析阶段直接失败——
        //    而那个错误只在真跑 Flyway 时出现（psql 手工执行永远发现不了）。
        for (String migration : MIGRATIONS) {
            assertThat(read(migration))
                    .as(
                            "%s 里出现了「美元符紧跟左花括号」—— Flyway 会当占位符，应用起不来",
                            migration)
                    .doesNotContain("${");
        }

        String block = latestBlock("ck_notification_body_rendered");
        assertThat(block)
                .as("必须仍是「不匹配」——写成 ~ 会变成「必须含占位符」，语义正好相反")
                .contains("!~")
                .contains("\\$\\{");

        assertThatThrownBy(
                        () ->
                                new Notification(
                                        1L, 1L, CODE, "标题", "尊敬的 ${name}", "alice", NOW))
                .as("渲染器保留未声明变量（不报错），聚合必须拦住——否则用户收到带占位符的残句")
                .satisfies(
                        error ->
                                assertThat(((NexoraException) error).getErrorCode())
                                        .isEqualTo(NotificationErrorCode.NOTIFICATION_VARIABLE_MISSING));
        assertThatCode(() -> new Notification(1L, 1L, CODE, "标题", "尊敬的 张三", "alice", NOW))
                .doesNotThrowAnyException();
    }

    // ──────────────────────────────────────────────── 长度 / 非空

    @Test
    @DisplayName("★ 标题/正文非空与长度：模板 8000、通知 4000，两侧边界都测")
    void 标题与正文长度与库层一致() {
        assertThat(latestBlock("ck_notification_template_title_not_blank"))
                .contains("length(btrim(title)) > 0");
        assertThat(latestBlock("ck_notification_template_body_not_blank"))
                .contains("length(btrim(body)) > 0");
        assertThat(latestBlock("ck_notification_title_not_blank"))
                .contains("length(btrim(title)) > 0");
        assertThat(latestBlock("ck_notification_body_not_blank"))
                .contains("length(btrim(body)) > 0");

        int templateBody = lessEqualInt("ck_notification_template_body_length");
        int notificationBody = lessEqualInt("ck_notification_body_length");
        assertThat(templateBody).isEqualTo(NotificationTemplate.BODY_MAX_LENGTH).isEqualTo(8000);
        assertThat(notificationBody).isEqualTo(Notification.BODY_MAX_LENGTH).isEqualTo(4000);
        assertThat(columnWidth("platform.notification_template", "title"))
                .isEqualTo(NotificationTemplate.TITLE_MAX_LENGTH);
        assertThat(columnWidth("platform.notification", "title"))
                .isEqualTo(Notification.TITLE_MAX_LENGTH);

        // 边界两侧（正文按字符数，不是字节）
        assertThatCode(() -> 模板("a".repeat(templateBody))).doesNotThrowAnyException();
        assertThatThrownBy(() -> 模板("a".repeat(templateBody + 1)))
                .isInstanceOf(NexoraException.class);
        assertThatCode(() -> 通知("a".repeat(notificationBody))).doesNotThrowAnyException();
        assertThatThrownBy(() -> 通知("a".repeat(notificationBody + 1)))
                .isInstanceOf(NexoraException.class);

        // 标题 256 边界（列宽，库层没有独立 CHECK）
        assertThatCode(() -> new Notification(1L, 1L, CODE, "a".repeat(256), "b", "alice", NOW))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> new Notification(1L, 1L, CODE, "a".repeat(257), "b", "alice", NOW))
                .isInstanceOf(NexoraException.class);

        assertThatThrownBy(() -> 模板("   ")).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new Notification(1L, 1L, CODE, "  ", "b", "alice", NOW))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new Notification(1L, 1L, CODE, "t", "  ", "alice", NOW))
                .isInstanceOf(NexoraException.class);
    }

    // ──────────────────────────────────────────────── jsonb

    @Test
    @DisplayName("★ config 必须是 JSON 对象（数组/标量会让前端读不出键值对）")
    void 配置必须是JSON对象() {
        assertThat(latestBlock("ck_notification_provider_config_object"))
                .contains("jsonb_typeof")
                .contains("'object'");

        JsonMapper mapper = JsonMapper.builder().build();
        ProviderConfig config =
                new ProviderConfig(Map.of("host", "smtp.example.com", "port", "587"), null);
        String json = mapper.writeValueAsString(config);
        assertThat(mapper.readTree(json).isObject())
                .as("序列化结果必须是 JSON 对象：%s", json)
                .isTrue();
        // 落库的只是 settings（config 列），credential_ref 是独立列
        String settings = mapper.writeValueAsString(config.settings());
        assertThat(mapper.readTree(settings).isObject()).isTrue();
        assertThat(settings).contains("\"host\"").doesNotContain("credentialRef");
    }

    // ──────────────────────────────────────────────── 正数

    @Test
    @DisplayName("★ suppressed_count 非负：库层 CHECK 与领域层 requireSuppressedCount 是同一条规则")
    void 被拦渠道数非负() {
        assertThat(latestBlock("ck_notification_suppressed_non_negative"))
                .contains("suppressed_count >= 0");

        Notification notification = 通知("正文");
        assertThatThrownBy(() -> notification.recomputeStatus(List.of(), -1))
                .as("负数会被库层 CHECK 拒 —— 但那已经是 500，必须在聚合里变成 400")
                .isInstanceOf(NexoraException.class);
        assertThatCode(() -> notification.recomputeStatus(List.of(), 0))
                .as("0 是合法的（没有渠道被偏好拦掉）")
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("★ 六处 tenant_id > 0 + 收件人/用户 > 0")
    void 租户与用户标识为正() {
        for (String constraint :
                List.of(
                        "ck_notification_template_tenant_positive",
                        "ck_notification_workflow_tenant_positive",
                        "ck_notification_provider_tenant_positive",
                        "ck_notification_preference_tenant_positive",
                        "ck_notification_tenant_positive",
                        "ck_notification_delivery_tenant_positive")) {
            assertThat(latestBlock(constraint))
                    .as("%s 必须是 tenant_id > 0", constraint)
                    .contains("tenant_id > 0");
        }
        assertThat(latestBlock("ck_notification_recipient_positive"))
                .contains("recipient_user_id > 0");
        assertThat(latestBlock("ck_notification_preference_user_positive"))
                .contains("user_id > 0");

        assertThatThrownBy(() -> 通知(1L, 0L, "b")).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> 通知(0L, 1L, "b")).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> 投递(1L, 0L)).isInstanceOf(NexoraException.class);
        assertThatThrownBy(
                        () ->
                                new NotificationPreference(
                                        1L, 0L, NotificationChannel.EMAIL,
                                        new PreferenceCategory("task"), true, "alice", NOW))
                .isInstanceOf(NexoraException.class);
    }

    // ──────────────────────────────────────────────── V2002 单侧守卫

    @Test
    @DisplayName("★ V2002 刻意不加「收件人非空」CHECK（单侧守卫，如实登记）")
    void 收件人非空只在领域层() {
        assertThat(blocks("ck_notification_workflow_recipients_not_empty"))
                .as("库层没有这条约束——加了会让既有部署的迁移失败，或静默停用已交付的能力")
                .isEmpty();
        assertThat(read(V2002))
                .as("迁移里必须留着「为什么不能加」的登记")
                .contains("不加")
                .contains("recipient_user_ids");

        // 领域层：空收件人是**合法**状态（旧路径的收件人由调用方给）
        NotificationWorkflow workflow = 工作流();
        assertThatCode(() -> workflow.updateRecipients(List.of(), "alice", NOW))
                .doesNotThrowAnyException();
        assertThat(workflow.recipientUserIds()).isEmpty();

        // 但非正数必须拒（那是写坏了的数据，不是「合法的空」）
        assertThatThrownBy(() -> workflow.updateRecipients(List.of(0L), "alice", NOW))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> workflow.updateRecipients(Arrays.asList(7L, null), "alice", NOW))
                .as("null 元素必须在 copyOf 之前拦下——否则 NPE 会变成 500")
                .isInstanceOf(NexoraException.class);

        // 去重：重复的收件人会让同一个人收到两条
        workflow.updateRecipients(List.of(7L, 7L, 8L), "alice", NOW);
        assertThat(workflow.recipientUserIds()).containsExactly(7L, 8L);

        // restore 把 null 归一成不可变空列表（「没有收件人」只有一种表示法）
        assertThat(
                        NotificationWorkflow.restore(
                                        1L, 1L, new EventCode("task.assigned"), CODE,
                                        List.of(NotificationChannel.EMAIL), null, true,
                                        "alice", NOW, "alice", NOW, 0L)
                                .recipientUserIds())
                .isEmpty();
    }

    // ──────────────────────────────────────────────── 夹具

    private static NotificationTemplate 模板(String body) {
        return new NotificationTemplate(1L, CODE, "标题", body, "alice", NOW);
    }

    private static Notification 通知(String body) {
        return new Notification(1L, 1L, CODE, "标题", body, "alice", NOW);
    }

    private static Notification 通知(long tenantId, long recipient, String body) {
        return new Notification(tenantId, recipient, CODE, "标题", body, "alice", NOW);
    }

    private static NotificationDelivery 投递(int maxAttempts) {
        return new NotificationDelivery(
                1L, 1L, NotificationChannel.EMAIL, "smtp", maxAttempts, NOW);
    }

    private static NotificationDelivery 投递(long tenantId, long notificationId) {
        return new NotificationDelivery(
                tenantId, notificationId, NotificationChannel.EMAIL, "smtp", 3, NOW);
    }

    private static NotificationWorkflow 工作流() {
        return new NotificationWorkflow(
                1L, new EventCode("task.assigned"), CODE,
                List.of(NotificationChannel.EMAIL, NotificationChannel.IN_APP), "alice", NOW);
    }

    private static boolean 非空时刻(NotificationDelivery delivery) {
        return delivery.deliveredAt() != null;
    }

    // ──────────────────────────────────────────────── 解析

    /**
     * 把「{@code status <比较符> 'X' OR <条件>}」形态的四条约束解析成规则。
     *
     * @return 规则清单
     */
    private static List<ShapeRule> shapeRules() {
        return shapeRules(
                "ck_notification_delivery_delivered_shape",
                "ck_notification_delivery_sending_shape",
                "ck_notification_delivery_failed_shape",
                "ck_notification_delivery_not_delivered_shape");
    }

    /**
     * 把指定约束的「{@code status <比较符> 'X' OR <条件>}」形态解析成规则。
     *
     * @param constraints 约束名（各取最后一次定义）
     * @return 规则清单
     */
    private static List<ShapeRule> shapeRules(String... constraints) {
        List<ShapeRule> rules = new ArrayList<>();
        for (String constraint : constraints) {
            String block = latestBlock(constraint);
            Matcher matcher = SHAPE_RULE.matcher(block);
            assertThat(matcher.find())
                    .as("%s 不是「status <>/= 'X' OR <条件>」形态", constraint)
                    .isTrue();
            rules.add(
                    new ShapeRule(
                            "<>".equals(matcher.group(1)),
                            matcher.group(2),
                            matcher.group(3).trim()));
        }
        return rules;
    }

    /**
     * 按解析出的规则判定库层是否接受一个（状态, 次数, 上限, 是否有投递时刻）组合。
     *
     * @param rules          规则
     * @param status         状态
     * @param attemptCount   已尝试次数
     * @param maxAttempts    上限
     * @param hasDeliveredAt 是否有投递时刻
     * @return 库层是否放行
     */
    private static boolean acceptsByRules(
            List<ShapeRule> rules,
            DeliveryStatus status,
            int attemptCount,
            int maxAttempts,
            boolean hasDeliveredAt) {
        for (ShapeRule rule : rules) {
            boolean statusMatches =
                    rule.negated()
                            ? !status.name().equals(rule.status())
                            : status.name().equals(rule.status());
            if (statusMatches) {
                // 前提成立 ⇒ 该约束对本行不施加条件
                continue;
            }
            if (!rule.conditionHolds(attemptCount, maxAttempts, hasDeliveredAt)) {
                return false;
            }
        }
        return true;
    }

    /**
     * 一条「{@code status <比较符> 'X' OR <条件>}」约束。
     *
     * @param negated   比较符是否为 {@code <>}（是 ⇒ 前提是「状态不是 X」）
     * @param status    状态字面量
     * @param condition 条件原文（用于断言与求值）
     */
    private record ShapeRule(boolean negated, String status, String condition) {

        /** 条件涉及的列（原文的第一个标识符）。 */
        String column() {
            int space = condition.indexOf(' ');
            return space < 0 ? condition : condition.substring(0, space);
        }

        /**
         * 条件是否成立。
         *
         * @param attemptCount 已尝试次数
         * @param maxAttempts  上限
         * @param hasDeliveredAt 是否有投递时刻
         * @return 成立返回 {@code true}
         */
        boolean conditionHolds(int attemptCount, int maxAttempts, boolean hasDeliveredAt) {
            return switch (condition.replaceAll("\\s+", " ")) {
                case "delivered_at IS NOT NULL" -> hasDeliveredAt;
                case "delivered_at IS NULL" -> !hasDeliveredAt;
                case "attempt_count >= 1" -> attemptCount >= 1;
                case "attempt_count >= max_attempts" -> attemptCount >= maxAttempts;
                // O-50：`SUPPRESSED` 是「**从未尝试**」，不是「投了但失败了」
                case "attempt_count = 0" -> attemptCount == 0;
                // ⚠️ 出现未登记的条件形态时**大声失败**，而不是默认放行
                default -> throw new AssertionError("未登记的形状条件：" + condition);
            };
        }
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

    private static String notMatchLiteral(String constraintName) {
        Matcher literal = NOT_MATCH_LITERAL.matcher(latestBlock(constraintName));
        assertThat(literal.find())
                .as("%s 不是「列 !~ '正则'」形态", constraintName)
                .isTrue();
        return literal.group(1);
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
        String sql = read(V2000);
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
     * 执行一次构造，返回是否被接受。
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

    /**
     * 截取某个约束<strong>最后一次定义</strong>的语句块。
     *
     * <p>⚠️ {@code ck_notification_workflow_channels_not_empty} 被 {@code V2001}
     * {@code DROP} 后重建——取最后一次才拿到修好的那一版。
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
                // ⚠️ 块必须在**语句边界**截断，不能只截到下一个 CONSTRAINT：
                //    同表里最后一条约束之后紧跟着 COMMENT ON ...（含中文单引号文本）
                //    和后续建表的 DEFAULT '{}' —— 那些字面量会被 quoted() 当成约束清单。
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
                NotificationEnumConsistencyTest.class
                        .getClassLoader()
                        .getResourceAsStream(resource)) {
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
}

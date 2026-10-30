package com.nexora.billing.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.billing.domain.service.MoneyMath;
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
 * 枚举 / 值对象与库层 {@code CHECK} 约束的一致性（M15 的枚举守卫）。
 *
 * <h2>⚠️ 为什么读迁移文件而不是抄一份常量</h2>
 * <p>把 {@code ('TRIALING','ACTIVE',...)} 抄进测试，测的只是「枚举 == 我抄的那份副本」。
 *
 * <h2>★ 本模块最值钱的不是枚举，是「终态必须有时间戳」这条双向条件</h2>
 * <p>{@code ck_billing_subscription_terminal} 把状态分成两组：
 * <ul>
 *   <li>{@code CANCELLED} ⇒ {@code cancelled_at} 非空且 {@code expired_at} 为空；</li>
 *   <li>{@code EXPIRED} ⇒ {@code expired_at} 非空且 {@code cancelled_at} 为空；</li>
 *   <li>其余三个 ⇒ 两个时间戳都为空。</li>
 * </ul>
 * 这正好等于 {@link SubscriptionStatus#isTerminal()} 的集合。
 * 若有人给枚举加一个终态却忘了改这条 CHECK，那个状态就能<strong>不带时间戳</strong>留在库里——
 * 按「取消时间」出的报表会静默漏掉这批订阅，而且不报错。
 * <p>账单侧同理：{@code ck_billing_invoice_paid_shape} / {@code ck_billing_invoice_void_shape}
 * 各是一个双向等价，两组合起来 == {@link InvoiceStatus#isTerminal()}。
 *
 * <h2>★ 金额三件套是「一条规则五个子句」</h2>
 * <p>{@code ck_billing_invoice_amounts} 同时要求：三者非负、折扣不超过小计、
 * {@code total = subtotal - discount}。领域层不是用一句 if 表达的，而是靠
 * {@link Money}（拒绝负数）+ {@link Money#minus}（减出负数即抛）+ {@link MoneyMath#total}。
 * 所以这条守卫要<strong>逐个机制</strong>对上每个子句，而不是只比一个数字。
 */
class BillingEnumConsistencyTest {

    /** 全部计费表（一个脚本，40 条 CHECK）。 */
    private static final String V2100 = "db/migration/billing/V2100__billing_core.sql";

    /** 匹配 {@code IN ( ... )}（含 {@code NOT IN}），跨行也匹配。 */
    private static final Pattern IN_LIST = Pattern.compile("IN\\s*\\(([^)]*)\\)");

    /** 匹配 {@code 'XXX'}。 */
    private static final Pattern QUOTED = Pattern.compile("'([^']*)'");

    /** 匹配 {@code ~ '正则'}。 */
    private static final Pattern REGEX_LITERAL = Pattern.compile("~\\s*'([^']*)'");

    /** 匹配 {@code = 'XXX'}。 */
    private static final Pattern EQUALS_LITERAL = Pattern.compile("=\\s*'([^']*)'");

    /** 匹配 {@code BETWEEN n AND m}。 */
    private static final Pattern BETWEEN = Pattern.compile("BETWEEN\\s+(\\d+)\\s+AND\\s+(\\d+)");

    /** 匹配 {@code <= n}。 */
    private static final Pattern LESS_EQUAL = Pattern.compile("<=\\s*(\\d+)");

    private static final Instant NOW = Instant.parse("2026-10-30T00:00:00Z");

    // ------------------------------------------------------------ 枚举

    @Test
    @DisplayName("SubscriptionStatus 的取值集合 == ck_billing_subscription_status 的 IN 列表（5 个）")
    void 订阅状态与库层一致() {
        assertThat(names(SubscriptionStatus.values()))
                .isEqualTo(inList("ck_billing_subscription_status"));
    }

    @Test
    @DisplayName("InvoiceStatus 的取值集合 == ck_billing_invoice_status 的 IN 列表")
    void 账单状态与库层一致() {
        assertThat(names(InvoiceStatus.values()))
                .isEqualTo(inList("ck_billing_invoice_status"));
    }

    @Test
    @DisplayName("PaymentStatus 的取值集合 == ck_billing_payment_status 的 IN 列表")
    void 支付状态与库层一致() {
        assertThat(names(PaymentStatus.values()))
                .isEqualTo(inList("ck_billing_payment_status"));
    }

    @Test
    @DisplayName("RefundStatus 的取值集合 == ck_billing_refund_status 的 IN 列表")
    void 退款状态与库层一致() {
        assertThat(names(RefundStatus.values()))
                .isEqualTo(inList("ck_billing_refund_status"));
    }

    @Test
    @DisplayName("DiscountType 的取值集合 == ck_billing_coupon_type 的 IN 列表")
    void 折扣类型与库层一致() {
        assertThat(names(DiscountType.values()))
                .isEqualTo(inList("ck_billing_coupon_type"));
    }

    @Test
    @DisplayName("BillingPeriod 的取值集合 == ck_billing_plan_period 的 IN 列表")
    void 计费周期与库层一致() {
        assertThat(names(BillingPeriod.values()))
                .isEqualTo(inList("ck_billing_plan_period"));
    }

    @Test
    @DisplayName("ProviderCode 的取值集合 == ck_billing_payment_provider 的 IN 列表（5 个）")
    void 支付渠道与库层一致() {
        assertThat(names(ProviderCode.values()))
                .isEqualTo(inList("ck_billing_payment_provider"));
        // v1 只实现 MANUAL（真实渠道未接），但枚举与库层都保留了 5 个值：
        // 渠道编码是「对外契约」，删掉会让历史支付记录无法反序列化。
        assertThat(inList("ck_billing_payment_provider")).contains("MANUAL");
    }

    // ------------------------------------------------------------ 规则

    @Test
    @DisplayName("★ 订阅终态集合 == ck_billing_subscription_terminal 里要求时间戳的状态集合")
    void 订阅终态时间戳与库层一致() {
        Set<String> dbTerminal = equalsLiterals("ck_billing_subscription_terminal");
        Set<String> dbNonTerminal = inList("ck_billing_subscription_terminal");
        Set<String> domainTerminal =
                Arrays.stream(SubscriptionStatus.values())
                        .filter(SubscriptionStatus::isTerminal)
                        .map(Enum::name)
                        .collect(Collectors.toCollection(LinkedHashSet::new));

        assertThat(domainTerminal)
                .as("库层「必须有终态时间戳」的状态必须恰好等于 isTerminal() 的集合")
                .isEqualTo(dbTerminal);
        assertThat(dbTerminal).containsExactlyInAnyOrder("CANCELLED", "EXPIRED");

        // 终态还有第二个定义：没有出口。两者必须一致 ——
        // 否则会出现「状态机说有出口、时间戳规则说它是终态」的自相矛盾。
        assertThat(domainTerminal)
                .as("isTerminal() 必须等于「allowedTargets() 为空」的集合")
                .isEqualTo(subscriptionTerminal());

        // 另一半：非终态必须两个时间戳都为空。库层用 IN (...) 列出它们，
        // 这一组必须是终态的补集 —— 漏一个就有一类状态既不在终态组、也不受「时间戳为空」约束。
        Set<String> expectedNonTerminal = new LinkedHashSet<>(names(SubscriptionStatus.values()));
        expectedNonTerminal.removeAll(domainTerminal);
        assertThat(dbNonTerminal)
                .as("库层的非终态组必须是终态集合的补集（漏一个就有状态不受约束）")
                .isEqualTo(expectedNonTerminal);
    }

    @Test
    @DisplayName("★ 账单终态集合 == 两条 shape 约束里要求时间戳的状态集合")
    void 账单终态时间戳与库层一致() {
        Set<String> dbTerminal = new LinkedHashSet<>();
        dbTerminal.addAll(equalsLiterals("ck_billing_invoice_paid_shape"));
        dbTerminal.addAll(equalsLiterals("ck_billing_invoice_void_shape"));

        // InvoiceStatus 没有 isTerminal()，用可推导的定义：终态 = 没有出口。
        Set<String> domainTerminal = invoiceTerminal();

        assertThat(domainTerminal)
                .as("PAID / VOID 各有一个时间戳，两者合起来必须等于「无出口」的状态集合")
                .isEqualTo(dbTerminal);
        assertThat(dbTerminal).containsExactlyInAnyOrder("PAID", "VOID");
    }

    @Test
    @DisplayName("★ 金额三件套：ck_billing_invoice_amounts 的五个子句逐个对上领域机制")
    void 金额三件套与库层一致() {
        String sql = block("ck_billing_invoice_amounts");
        assertThat(sql)
                .as("五个子句缺一不可")
                .contains("subtotal_minor >= 0")
                .contains("discount_minor >= 0")
                .contains("total_minor >= 0")
                .contains("discount_minor <= subtotal_minor")
                .contains("total_minor = subtotal_minor - discount_minor");

        // 子句 1–3「三者非负」：由 Money 的构造器保证，是类型级约束
        assertThatThrownBy(() -> Money.of(-1, "CNY"))
                .isInstanceOf(NexoraException.class)
                .extracting(t -> ((NexoraException) t).getErrorCode())
                .isEqualTo(BillingErrorCode.BILLING_AMOUNT_INVALID);

        // 子句 4「折扣不超过小计」+ 子句 5「total = subtotal - discount」：
        // 领域层不是一句 if，而是 Money#minus 在减出负数时抛 —— 顺带保证了恒等式。
        Money subtotal = Money.of(10_000, "CNY");
        Money tooMuch = Money.of(10_001, "CNY");
        assertThatThrownBy(() -> MoneyMath.total(subtotal, tooMuch))
                .as("折扣超过小计 = 倒找钱，必须被拒绝")
                .isInstanceOf(NexoraException.class);
        assertThat(MoneyMath.total(subtotal, Money.of(1_000, "CNY")).amountMinor())
                .as("total 必须是 subtotal - discount，不是外部传进来的第三个值")
                .isEqualTo(9_000L);
    }

    @Test
    @DisplayName("★ 套餐试用上限：Plan.HARD_MAX_TRIAL_DAYS == ck_billing_plan_trial 的上界")
    void 试用天数上限与库层一致() {
        int sqlUpperBound = lessEqualInt("ck_billing_plan_trial");
        assertThat(Plan.HARD_MAX_TRIAL_DAYS)
                .as("领域层硬上限必须等于库层 CHECK 的上界，否则配置成 91 天就 500")
                .isEqualTo(sqlUpperBound);
        assertThat(sqlUpperBound).isEqualTo(90);
    }

    @Test
    @DisplayName("★ 百分比折扣上限：PercentBp.FULL == ck_billing_coupon_percent 的上界")
    void 百分比折扣上限与库层一致() {
        int sqlUpperBound = betweenUpperBound("ck_billing_coupon_percent");
        assertThat(PercentBp.FULL)
                .as("万分比满值必须等于库层 BETWEEN 1 AND N 的上界")
                .isEqualTo(sqlUpperBound);
        assertThat(sqlUpperBound).isEqualTo(10_000);
        // 库层下界是 1（不是 0）：0% 折扣的券没有意义，且 discount_value > 0 已经拦掉 0。
        // 所以 PercentBp 允许 0 与库层不冲突 —— 但 PERCENT 券的 0 会被 Coupon.create 先拒。
        assertThat(betweenLowerBound("ck_billing_coupon_percent")).isEqualTo(1);
    }

    // ------------------------------------------------------------ 正则

    @Test
    @DisplayName("⚠️ 币种正则在四处列上各写一遍，四个约束都必须与 Money 一致")
    void 币种正则与库层一致() {
        // 同一个 ^[A-Z]{3}$ 落在 plan / invoice / payment / refund 四个列上。
        // 只测一个会漏：给币种放宽（比如允许小写）时改了一处、忘了另外三处，
        // 对应的表就会 500。
        for (String constraint : List.of(
                "ck_billing_plan_currency",
                "ck_billing_invoice_currency",
                "ck_billing_payment_currency",
                "ck_billing_refund_currency")) {
            assertProbesAgree(
                    constraint,
                    regexOf(constraint),
                    value -> accepts(() -> Money.of(0, value)),
                    List.of("CNY", "USD", "cny", "CnY", "CN", "CNYY", "C1Y", "C Y"));
        }
    }

    @Test
    @DisplayName("Product 编码正则与 ck_billing_product_code 逐串一致")
    void 商品编码正则与库层一致() {
        assertProbesAgree(
                "ck_billing_product_code",
                regexOf("ck_billing_product_code"),
                value -> accepts(() -> Product.create(value, "合法名称", null, NOW)),
                List.of(
                        "ab",
                        "a",
                        "a" + "0".repeat(31),
                        "a" + "0".repeat(32),
                        "1a",
                        "Ab",
                        "a-b1",
                        "a_b",
                        "a.b"));
    }

    @Test
    @DisplayName("优惠券编码正则与 ck_billing_coupon_code 逐串一致")
    void 券码正则与库层一致() {
        assertProbesAgree(
                "ck_billing_coupon_code",
                regexOf("ck_billing_coupon_code"),
                value -> accepts(() -> 建券(value)),
                List.of(
                        // 下界：2（不像其它编码要求字母开头）
                        "AB",
                        "A",
                        // 上界：32
                        "A".repeat(32),
                        "A".repeat(33),
                        // 允许大小写、数字、短横线
                        "Ab-12",
                        // 不允许下划线、点、空格
                        "A_B",
                        "A.B",
                        "A B"));
    }

    @Test
    @DisplayName("用量指标正则与 ck_billing_usage_metric 逐串一致")
    void 用量指标正则与库层一致() {
        assertProbesAgree(
                "ck_billing_usage_metric",
                regexOf("ck_billing_usage_metric"),
                value -> accepts(() -> UsageRecord.create(1L, value, 1L, NOW)),
                List.of(
                        // 下界：1 + 1 = 2
                        "a1",
                        "a",
                        // 上界：1 + 63 = 64
                        "a" + "0".repeat(63),
                        "a" + "0".repeat(64),
                        // 允许点（api.calls）
                        "api.calls",
                        "api.calls.v2",
                        // 必须小写字母开头
                        "1a",
                        "Aa",
                        // 不允许短横线、下划线
                        "a-b",
                        "a_b"));
    }

    // ------------------------------------------------------------ 夹具

    private static Coupon 建券(String code) {
        return Coupon.create(
                code, DiscountType.FIXED, 100L, null, NOW, NOW.plusSeconds(86_400), null, NOW);
    }

    /**
     * 订阅「没有出口」的状态集合——终态的可推导定义。
     *
     * @return 状态名集合
     */
    private static Set<String> subscriptionTerminal() {
        return Arrays.stream(SubscriptionStatus.values())
                .filter(status -> status.allowedTargets().isEmpty())
                .map(Enum::name)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /**
     * 账单「没有出口」的状态集合——终态的可推导定义。
     *
     * @return 状态名集合
     */
    private static Set<String> invoiceTerminal() {
        return Arrays.stream(InvoiceStatus.values())
                .filter(status -> status.allowedTargets().isEmpty())
                .map(Enum::name)
                .collect(Collectors.toCollection(LinkedHashSet::new));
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
        Matcher list = IN_LIST.matcher(block(constraintName));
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
        Matcher matcher = EQUALS_LITERAL.matcher(block(constraintName));
        Set<String> values = new LinkedHashSet<>();
        while (matcher.find()) {
            values.add(matcher.group(1));
        }
        assertThat(values).as("%s 里没有 = 'XXX' 形态", constraintName).isNotEmpty();
        return values;
    }

    /**
     * 取 {@code ~ '正则'} 并编译。
     *
     * @param constraintName 约束名
     * @return 库层正则
     */
    private static Pattern regexOf(String constraintName) {
        Matcher literal = REGEX_LITERAL.matcher(block(constraintName));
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
        Matcher matcher = LESS_EQUAL.matcher(block(constraintName));
        assertThat(matcher.find())
                .as("%s 里没有 <= N 形态", constraintName)
                .isTrue();
        return Integer.parseInt(matcher.group(1));
    }

    /**
     * 取 {@code BETWEEN n AND m} 的上界。
     *
     * @param constraintName 约束名
     * @return 上界
     */
    private static int betweenUpperBound(String constraintName) {
        return betweenGroups(constraintName)[1];
    }

    /**
     * 取 {@code BETWEEN n AND m} 的下界。
     *
     * @param constraintName 约束名
     * @return 下界
     */
    private static int betweenLowerBound(String constraintName) {
        return betweenGroups(constraintName)[0];
    }

    private static int[] betweenGroups(String constraintName) {
        Matcher matcher = BETWEEN.matcher(block(constraintName));
        assertThat(matcher.find())
                .as("%s 里没有 BETWEEN n AND m 形态", constraintName)
                .isTrue();
        return new int[] {
            Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2))
        };
    }

    /**
     * 截取某个约束的语句块。
     *
     * @param constraintName 约束名
     * @return 从约束名起、到下一个 {@code CONSTRAINT} 为止的片段
     */
    private static String block(String constraintName) {
        String sql = read(V2100);
        String marker = "CONSTRAINT " + constraintName;
        int start = sql.indexOf(marker);
        assertThat(start).as("%s 里找不到约束 %s", V2100, constraintName).isNotNegative();

        // 截到下一个 CONSTRAINT 为止 —— 否则会把后面约束里的 IN / 正则也吃进来
        int next = sql.indexOf("CONSTRAINT ", start + marker.length());
        return next < 0 ? sql.substring(start) : sql.substring(start, next);
    }

    /**
     * 读测试类路径上的迁移文件。
     *
     * @param resource 相对类路径的位置
     * @return 文件内容
     */
    private static String read(String resource) {
        try (InputStream in =
                BillingEnumConsistencyTest.class.getClassLoader().getResourceAsStream(resource)) {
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

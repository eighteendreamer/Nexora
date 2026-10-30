package com.nexora.testcase.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.testcase.domain.TestCaseErrorCode;
import com.nexora.testcase.domain.model.TestCaseCode;
import com.nexora.testcase.domain.repository.TestCaseSequencePort;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * {@link TestCaseCodePolicy} / {@link TestCaseCode} 的单元测试
 * （{@code 09-test-plan.md} 用例 67–70）。
 *
 * <h2>⚠️ 为什么这里要测「两件事」</h2>
 * <ul>
 *   <li><strong>格式只在一处实现</strong>（类注释的硬约束 ②）：{@link TestCaseCode#of(long)}
 *       是唯一的「前缀 + 零填充」入口。本测试因此断言
 *       {@code policy.next(t) == TestCaseCode.of(seq)} —— 若有人在
 *       {@code TestCaseCodePolicy} 里再写一份 {@code String.format}，两份会各自演化，
 *       而<strong>编译器不会发现它们已经不一致</strong>；</li>
 *   <li><strong>格式与库层 {@code ck_test_case_code_format} 逐字一致</strong>（用例 69）：
 *       两边不一致的后果是<strong>静默的</strong> —— 领域层放行、库层拒绝（用户看到
 *       「保存失败」而不知原因），或反之脏数据进库。所以这里<strong>读迁移文件</strong>
 *       取正则，而不是把 {@code ^TC[0-9]{6,12}$} 抄一份（抄副本只能测「我抄得对」）。</li>
 * </ul>
 */
class TestCaseCodePolicyTest {

    /** 编码格式约束所在的迁移文件。 */
    private static final String V901 = "db/migration/testcase/V901__test_case_core.sql";

    /** 从 {@code CHECK (code ~ '...')} 里取正则。 */
    private static final Pattern REGEX_IN_SQL = Pattern.compile("~\\s*'([^']*)'");

    @Test
    @DisplayName("67 合法格式 TC + 6 位数字 → 通过")
    void 合法编码通过() {
        assertThat(new TestCaseCode("TC000123").value()).isEqualTo("TC000123");
        // 12 位也是合法的（上限）
        assertThat(new TestCaseCode("TC123456789012").value()).isEqualTo("TC123456789012");
    }

    @ParameterizedTest(name = "拒绝 \"{0}\"")
    @ValueSource(
            strings = {
                "TC-1", // 分隔符不是数字
                "tc000123", // 前缀必须大写
                "TC0001", // 只有 4 位数字（少于 6）
                "TC1234567890123", // 13 位数字（超过 12）
                "TASK000123", // 拿错了模块的前缀
                "TC 000123", // 空格
                "TC000123 " // 尾随空格（正则未 trim，必须是「整串匹配」）
            })
    @DisplayName("68 非法格式一律拒绝（含大小写、位数上下界、错前缀）")
    void 非法编码被拒(String value) {
        assertThatThrownBy(() -> new TestCaseCode(value))
                .isInstanceOf(NexoraException.class)
                .extracting(throwable -> ((NexoraException) throwable).getErrorCode())
                .isEqualTo(TestCaseErrorCode.TEST_CASE_CODE_INVALID);
    }

    @Test
    @DisplayName("68b 为空 / 空白 → 拒绝（不是 NPE）")
    void 空编码被拒() {
        assertThatThrownBy(() -> new TestCaseCode(null)).isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new TestCaseCode("   ")).isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("69 领域层正则 == 库层 ck_test_case_code_format（读 V901 比对）")
    void 与库层正则逐字一致() {
        // ⚠️ 把 '^TC[0-9]{6,12}$' 抄进测试只能测「我抄得对」；
        //    迁移改了副本没改照样全绿。所以这里读原文。
        assertThat(TestCaseCode.pattern()).isEqualTo(sqlRegex());
    }

    @Test
    @DisplayName("70 编码是**全局序列**的纯函数：只由序号决定，与租户/项目无关")
    void 编码只由序号决定() {
        // 编码是跨项目展示的（用例池会同时列出多个项目的用例）。若编码按项目局部递增，
        // 用户会在池视图里看到两个 TC000001，以为「是同一条用例」或「页面出 bug」。
        //
        // 结构上已保证：next(long tenantId) 没有 projectId 参数。行为上再钉一次：
        // 同一个序号、不同租户 → 完全相同的编码文本。
        assertThat(policyOf(42L).next(1L).value())
                .isEqualTo(policyOf(42L).next(9_999L).value())
                .isEqualTo("TC000042");
    }

    @Test
    @DisplayName("⚠️ 策略不重复实现格式化：next(t) 与 TestCaseCode.of(seq) 逐字相同")
    void 格式化只在值对象一处() {
        for (long seq : new long[] {1L, 123_456L, 1_000_000L, 999_999_999_999L}) {
            assertThat(policyOf(seq).next(7L).value())
                    .as("序号 %d", seq)
                    .isEqualTo(TestCaseCode.of(seq).value());
        }
    }

    @Test
    @DisplayName("序号 1 → TC000001（补零到 6 位）")
    void 补零到六位() {
        assertThat(TestCaseCode.of(1L).value()).isEqualTo("TC000001");
    }

    @Test
    @DisplayName("⚠️ 序号 1000000 → TC1000000（7 位，**不截断**）")
    void 超六位不截断() {
        // 截断会与 100000 生成同一个编码，唯一约束到插入时才炸，
        // 报的还是「编码冲突」这种指错方向的消息。
        assertThat(TestCaseCode.of(1_000_000L).value())
                .isEqualTo("TC1000000")
                .isNotEqualTo("TC100000");
    }

    @Test
    @DisplayName("⚠️ 超过 12 位（13 位数字）→ 拒绝，**不是**静默截断")
    void 超十二位被拒() {
        assertThatThrownBy(() -> TestCaseCode.of(1_000_000_000_000L))
                .isInstanceOf(NexoraException.class)
                .extracting(throwable -> ((NexoraException) throwable).getErrorCode())
                .isEqualTo(TestCaseErrorCode.TEST_CASE_CODE_INVALID);
    }

    @ParameterizedTest(name = "序号 {0} 被拒")
    @ValueSource(longs = {0L, -1L})
    @DisplayName("序号非正 → 拒绝（0 会生成 TC000000，看起来像合法编码）")
    void 非正序号被拒(long seq) {
        // 0 尤其危险：%06d 会生成 TC000000，完全匹配格式，
        // 若放行就会产生一条「序号 0」的用例，而序列表里没有这个号。
        assertThatThrownBy(() -> TestCaseCode.of(seq))
                .isInstanceOf(NexoraException.class)
                .extracting(throwable -> ((NexoraException) throwable).getErrorCode())
                .isEqualTo(TestCaseErrorCode.TEST_CASE_CODE_INVALID);
    }

    @Test
    @DisplayName("序号端口为空 → 构造即失败（不留到运行期 NPE）")
    void 端口为空被拒() {
        assertThatThrownBy(() -> new TestCaseCodePolicy(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("序号端口");
    }

    /** 造一个固定返回 {@code seq} 的策略。 */
    private static TestCaseCodePolicy policyOf(long seq) {
        TestCaseSequencePort port = tenantId -> seq;
        return new TestCaseCodePolicy(port);
    }

    /** 从迁移文件里取编码格式正则。 */
    private static String sqlRegex() {
        String sql = read(V901);
        int start = sql.indexOf("ck_test_case_code_format");
        assertThat(start).as("%s 里找不到 ck_test_case_code_format", V901).isNotNegative();
        Matcher matcher = REGEX_IN_SQL.matcher(sql.substring(start));
        assertThat(matcher.find()).as("约束形态变了，解析器需要更新").isTrue();
        return matcher.group(1);
    }

    /** 读测试类路径上的迁移文件。 */
    private static String read(String resource) {
        try (InputStream in =
                TestCaseCodePolicyTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertThat(in).as("测试类路径上找不到 %s", resource).isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

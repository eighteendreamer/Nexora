package com.nexora.task.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.task.domain.TaskErrorCode;
import com.nexora.task.domain.model.TaskCode;
import com.nexora.task.domain.repository.TaskCodeGenerator;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link TaskCodePolicy} 的单元测试（{@code 09-test-plan.md} 用例 67–70）。
 *
 * <h2>⚠️ 为什么值得单独测（这段代码只有两行，但错法都不报错）</h2>
 * <ul>
 *   <li><strong>补零宽度写错</strong>（{@code %d} 忘了补零、或写成 {@code %05d}）——
 *       生成 {@code TASK1} / {@code TASK00001}，<u>大多数</u>路径仍然可用，
 *       直到某天编码要按字符串排序（{@code TASK10} 排在 {@code TASK9} 前面）；</li>
 *   <li><strong>「截断」而不是「放宽」</strong>—— 序号到 7 位时若写 {@code substring(0, 6)}，
 *       会生成<strong>重复编码</strong>（1000000 与 100000 都变成 {@code TASK100000}），
 *       而唯一约束要到插入时才炸，报的是「编码冲突」这种指错方向的消息；</li>
 *   <li><strong>租户串号</strong>—— 若把 {@code tenantId} 写成常量或漏传，
 *       所有租户共用一个计数表：A 租户的编号会出现在 B 租户里，
 *       且<strong>不违反任何约束</strong>（编码本来就允许跨租户重复）。</li>
 * </ul>
 *
 * <p>⚠️ 格式的<strong>权威</strong>是库层 {@code ck_task_code_format}
 * （{@code ^TASK[0-9]{6,12}$}）与 {@link TaskCode} 的构造校验 ——
 * 本测试只钉住「策略产出的字符串落在这个区间内」。
 */
class TaskCodePolicyTest {

    /** 记录被问到的租户（用来证明 tenantId 原样透传）。 */
    private final AtomicLong lastTenant = new AtomicLong(-1);

    @Test
    @DisplayName("67 序号 1 → TASK000001（补零到 6 位）")
    void 补零到六位() {
        assertThat(policyOf(1L).next(7L).value()).isEqualTo("TASK000001");
    }

    @Test
    @DisplayName("68 序号 123456 → TASK123456（恰好 6 位，不补不截）")
    void 恰好六位时不补不截() {
        assertThat(policyOf(123_456L).next(7L).value()).isEqualTo("TASK123456");
    }

    @Test
    @DisplayName("69 序号 1000000 → TASK1000000（7 位，**不截断**）")
    void 超六位不截断() {
        // ⚠️ 截断会与 100000 生成同一个编码 —— 唯一约束到插入时才炸，
        //    报的还是「编码冲突」这种指错方向的消息。
        assertThat(policyOf(1_000_000L).next(7L).value()).isEqualTo("TASK1000000");
        // 与「截断成 6 位」的写法逐字区分开
        assertThat(policyOf(1_000_000L).next(7L).value()).isNotEqualTo("TASK100000");
    }

    @Test
    @DisplayName("70 生成结果始终匹配 ck_task_code_format（^TASK[0-9]{6,12}$）")
    void 始终满足库层格式() {
        // 覆盖 6 位 / 7 位 / 12 位三个宽度 —— 每个都必须是**合法**的 TaskCode
        // （构造 TaskCode 本身就会按同一个正则校验，抛异常即失败）。
        for (long seq : new long[] {1L, 999_999L, 1_000_000L, 999_999_999_999L}) {
            String code = policyOf(seq).next(7L).value();
            assertThat(code)
                    .as("序号 %d 生成的编码", seq)
                    .matches("^TASK[0-9]{6,12}$")
                    // 与库层 varchar(16) 一致：TASK + 12 位 = 16
                    .hasSizeLessThanOrEqualTo(TaskCode.MAX_LENGTH);
        }
    }

    @Test
    @DisplayName("⚠️ 超过 12 位（999999999999 之上）→ 拒绝创建，**不是**静默截断")
    void 超十二位被拒() {
        // ⚠️ 已知边界（TaskCodePolicy 类注释逐字登记）：上限 999999999999。
        //    再往上编码格式校验失败 → 抛 TASK_CODE_INVALID。
        //    「静默截断」会让两个不同序号生成同一个编码，而这里必须**显式失败**。
        assertThatThrownBy(() -> policyOf(1_000_000_000_000L).next(7L))
                .as("13 位序号应被编码格式拒绝")
                .isInstanceOf(NexoraException.class)
                .extracting(throwable -> ((NexoraException) throwable).getErrorCode())
                .isEqualTo(TaskErrorCode.TASK_CODE_INVALID);
    }

    @Test
    @DisplayName("⚠️ 租户标识原样透传给序号端口（防「所有租户共用一个计数表」）")
    void 租户标识原样透传() {
        TaskCodePolicy policy = policyOf(1L);

        policy.next(42L);

        // ⚠️ 串号不违反任何约束（编码允许跨租户重复），只表现为「A 租户的编号出现在 B 租户」。
        assertThat(lastTenant.get()).isEqualTo(42L);
    }

    @Test
    @DisplayName("序号端口为空 → 构造即失败（不留到运行期 NPE）")
    void 端口为空被拒() {
        assertThatThrownBy(() -> new TaskCodePolicy(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("序号端口");
    }

    /**
     * 造一个固定返回 {@code seq} 的策略，并记录收到的租户。
     *
     * @param seq 端口返回的序号
     * @return 策略
     */
    private TaskCodePolicy policyOf(long seq) {
        TaskCodeGenerator generator =
                tenantId -> {
                    lastTenant.set(tenantId);
                    return seq;
                };
        return new TaskCodePolicy(generator);
    }
}

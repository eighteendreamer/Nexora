package com.nexora.requirement.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.requirement.domain.model.RequirementCode;
import com.nexora.requirement.domain.repository.RequirementSequencePort;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * M07 <strong>`RequirementCodePolicy` 的单元测试</strong>。
 *
 * <h2>⚠️ 为什么此前没有这一个类</h2>
 * <p>实测（2026-10-27，「零测试行为类」全仓扫描）：`RequirementCodePolicy` 在**全仓测试里零提到**。
 *
 * <h2>⚠️ 本类守的边界（都来自 javadoc 里写明的东西）</h2>
 * <ol>
 *   <li><b>格式必须能被 `RequirementCode` 接受</b> —— 它的格式是
 *       {@code ^[A-Z][A-Z0-9]{1,9}$}、{@code MAX_LENGTH = 10}
 *       （「与 M06 的 `ProjectCode` **完全一致**」）；
 *       ⚠️ 生成器与值对象**是两处** ⇒ 不一致时会在**运行时**才炸；</li>
 *   <li><b>零填充宽度 6、超过不截断</b> —— javadoc 原文：
 *       「序号零填充宽度（不足补零，**超过不截断**）」；</li>
 *   <li><b>序号从 1 开始</b>（端口契约）—— 且**每个租户独立**。</li>
 * </ol>
 *
 * <h2>⚠️ 用桩端口而不是真实仓储</h2>
 * <p>`RequirementSequencePort` 是一个**单方法端口** ⇒ 桩极简单（本类的内部类）。
 * ⚠️ 这比「起数据库」快得多，且本类要测的是**编码拼装**，不是序号分配本身
 * （后者的并发正确性在持久化集成测试里覆盖）。
 */
class RequirementCodePolicyTest {

    /**
     * 记录型的桩端口：按租户各自递增。
     */
    private static final class StubSequencePort implements RequirementSequencePort {

        /** 各租户的下一个序号。 */
        private final java.util.Map<Long, AtomicLong> byTenant = new java.util.HashMap<>();

        /** 调用记录（断言「每个租户独立」）。 */
        private final List<Long> calls = new ArrayList<>();

        @Override
        public long nextRequirementSeq(long tenantId) {
            calls.add(tenantId);
            return byTenant.computeIfAbsent(tenantId, k -> new AtomicLong(1)).getAndIncrement();
        }
    }

    private final StubSequencePort port = new StubSequencePort();

    private final RequirementCodePolicy policy = new RequirementCodePolicy(port);

    // ── ★ 格式与值对象一致（两处不一致会在运行时才炸）───────────────

    @Test
    @DisplayName("⚠️⚠️ 生成的前 N 个编码都**必须能被 `RequirementCode` 接受**（格式两处一致）")
    void 生成编码格式合法() {
        for (int i = 1; i <= 200; i++) {
            String value = policy.next(1L).value();
            // ⚠️ 若生成器与值对象的格式不一致，这一行会抛 —— 那正是本用例要抓的
            assertThat(new RequirementCode(value).value())
                    .as("⚠️ 生成器产出 = %s（第 %d 个）；它必须满足值对象的 `^[A-Z][A-Z0-9]{1,9}$`",
                            value, i)
                    .isEqualTo(value);
            assertThat(value.length())
                    .as("⚠️ `MAX_LENGTH = 10` ⇒ 前 6 位序号时长度为 9（REQ + 6）")
                    .isLessThanOrEqualTo(RequirementCode.MAX_LENGTH);
        }
    }

    @Test
    @DisplayName("⚠️ 首个编码是 `REQ000001`（前缀 + 零填充到 6 位）")
    void 首个编码形态() {
        assertThat(policy.next(1L).value())
                .as("⚠️ javadoc 给出示例「形如 `REQ000042`」⇒ 前缀 `REQ` + 宽度 6")
                .isEqualTo("REQ000001");
    }

    @Test
    @DisplayName("⚠️ 前缀是 `REQ`，与 M06 的 `ProjectCode` **格式一致**（仅前缀不同）")
    void 前缀与格式() {
        String value = policy.next(1L).value();

        assertThat(value).startsWith("REQ");
        assertThat(value.matches("^[A-Z][A-Z0-9]{1,9}$"))
                .as("⚠️ `RequirementCode` 的格式是 `^[A-Z][A-Z0-9]{1,9}$` —— "
                        + "「与 M06 的 ProjectCode **完全一致**」")
                .isTrue();
    }

    // ── ★ 零填充与「超过不截断」────────────────────────────────────

    @Test
    @DisplayName("⚠️ 零填充：1 → `000001`、42 → `000042`（javadoc 的示例）")
    void 零填充到六位() {
        // 造一个从 42 开始的桩
        RequirementCodePolicy from42 = new RequirementCodePolicy(new FixedPort(42));

        assertThat(from42.next(1L).value())
                .as("⚠️ javadoc 原文「形如 `REQ000042`」—— 这正是它给的示例")
                .isEqualTo("REQ000042");
    }

    @Test
    @DisplayName("⚠️⚠️ 序号**超过 6 位时不截断**（javadoc：「超过不截断」）")
    void 超六位不截断() {
        RequirementCodePolicy big = new RequirementCodePolicy(new FixedPort(1_234_567L));

        assertThat(big.next(1L).value())
                .as("⚠️ javadoc 原文：「序号零填充宽度（不足补零，**超过不截断**）」—— "
                        + "若实现用 `substring(0, 6)` 会**截断成重复编码**（编码撞车的隐患）")
                .isEqualTo("REQ1234567");
    }

    @Test
    @DisplayName("⚠️ 序号到 999999（仍是 6 位）→ 不越 `MAX_LENGTH`")
    void 六位边界() {
        RequirementCodePolicy max = new RequirementCodePolicy(new FixedPort(999_999L));

        String value = max.next(1L).value();
        assertThat(value).isEqualTo("REQ999999");
        assertThat(value.length()).as("REQ + 6 = 9 ≤ MAX_LENGTH(10)").isLessThanOrEqualTo(10);
    }

    @Test
    @DisplayName("⚠️ 序号到 1000000（7 位）→ 长度 10，**恰好等于 `MAX_LENGTH`**")
    void 七位刚好到上限() {
        RequirementCodePolicy port1m = new RequirementCodePolicy(new FixedPort(1_000_000L));

        String value = port1m.next(1L).value();
        assertThat(value).isEqualTo("REQ1000000");
        assertThat(value.length())
                .as("⚠️ 长度 = 10 = MAX_LENGTH（**刚好**，还合法）—— "
                        + "这是「已知的边界，不是静默截断」（javadoc 原文）")
                .isEqualTo(RequirementCode.MAX_LENGTH);
    }

    @Test
    @DisplayName("⚠️⚠️ 序号到 10000000（8 位）→ 长度 **11 > MAX_LENGTH** ⇒ 值对象会拒（**这是已知边界**）")
    void 八位超上限() {
        RequirementCodePolicy tooBig = new RequirementCodePolicy(new FixedPort(10_000_000L));

        assertThatThrownBy(() -> tooBig.next(1L))
                .as("⚠️ javadoc 原文：「届时需要扩展位数上限（`RequirementCode.MAX_LENGTH` 与库层的 "
                        + "`varchar(16)` **都还有余量**）—— **这是一个已知的边界，不是静默截断**」"
                        + "⇒ 本用例把「炸在哪里」钉住：**值对象构造时抛**，而不是产出非法编码")
                .isInstanceOf(NexoraException.class);
    }

    // ── ★ 每个租户独立 ──────────────────────────────────────────────

    @Test
    @DisplayName("⚠️ 序号**按租户独立**（端口契约：`nextRequirementSeq(tenantId)`）")
    void 序号按租户独立() {
        assertThat(policy.next(1L).value()).isEqualTo("REQ000001");
        assertThat(policy.next(1L).value()).isEqualTo("REQ000002");

        assertThat(policy.next(2L).value())
                .as("⚠️ 另一个租户从 1 重新开始（序号是**每租户**的）")
                .isEqualTo("REQ000001");

        assertThat(port.calls).as("端口被调用了 3 次，且带正确的租户")
                .containsExactly(1L, 1L, 2L);
    }

    @Test
    @DisplayName("⚠️ 端口每次都被调用（不缓存）—— 序号必须由持久化层原子分配（决策 D48）")
    void 端口调用次数等于生成次数() {
        CountingPort counting = new CountingPort();
        RequirementCodePolicy p = new RequirementCodePolicy(counting);

        p.next(1L);
        p.next(1L);
        p.next(2L);

        assertThat(counting.count)
                .as("⚠️ javadoc：参考实现是 `INSERT ... ON CONFLICT ... RETURNING next_seq`"
                        + "（决策 D48）⇒ **唯一的分配点是库**；"
                        + "本类若缓存，两个节点会拿到同一个序号")
                .isEqualTo(3);
    }

    // ── 构造契约 ────────────────────────────────────────────────────

    @Test
    @DisplayName("⚠️ 端口为 null → 构造时就抛（不是等到第一次调用）")
    void 端口为null立即拒() {
        assertThatThrownBy(() -> new RequirementCodePolicy(null))
                .as("⚠️ `Objects.requireNonNull(..., \"序号端口不能为空\")` —— "
                        + "**构造时**就暴露，而不是运行到一半 NPE")
                .isInstanceOf(NullPointerException.class);
    }

    // ── 桩 ──────────────────────────────────────────────────────────

    /**
     * 固定返回同一个序号的桩（用于测零填充边界）。
     */
    private static final class FixedPort implements RequirementSequencePort {

        private final long value;

        FixedPort(long value) {
            this.value = value;
        }

        @Override
        public long nextRequirementSeq(long tenantId) {
            return value;
        }
    }

    /**
     * 计数桩（用于测「不缓存」）。
     */
    private static final class CountingPort implements RequirementSequencePort {

        private int count;

        @Override
        public long nextRequirementSeq(long tenantId) {
            return ++count;
        }
    }
}
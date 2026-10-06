package com.nexora.testcase.domain.service;

import com.nexora.testcase.domain.model.TestCaseCode;
import com.nexora.testcase.domain.repository.TestCaseSequencePort;
import java.util.Objects;

/**
 * 用例编码生成（决策：<strong>由后端生成</strong>，不由用户输入）。
 *
 * <p>格式 {@code ^TC[0-9]{6,12}$}，形如 {@code TC000042}
 * （与 {@link TestCaseCode} 的 {@code pattern()} 同一来源）。
 *
 * <table border="1">
 *   <caption>为什么编码由后端生成（与 M06 的项目编码由用户输入相反）</caption>
 *   <tr><th>理由</th><th>说明</th></tr>
 *   <tr><td>用例是<strong>高频创建</strong>的</td>
 *       <td>让用户每次想一个唯一编码是无谓的摩擦，且会导致编码格式漂移
 *           （{@code TC1} / {@code TC-1} / {@code 用例1}）</td></tr>
 *   <tr><td>用例的「给人看的标识」是标题</td>
 *       <td>编码只需要「能引用」，不需要「有意义」</td></tr>
 * </table>
 *
 * <p><strong>不用「查最大值 + 1」</strong>：并发下会产生重复。序号由
 * {@link TestCaseSequencePort} 原子分配，且与事务同生共死（不跳号）。
 *
 * <p><strong>位数与溢出</strong>：序号<strong>零填充到 6 位</strong>，
 * 但<strong>不做截断</strong>——序号 1000000 生成 {@code TC1000000}（9 位），
 * 仍满足 {@code ^TC[0-9]{6,12}$}。上限是 12 位数字
 * （{@code TestCaseCode} 的正则与库层 {@code varchar(16)} 都还有余量）。
 * 再往上会因编码格式校验失败而拒绝创建——
 * <strong>这是一个已知的边界，不是静默截断</strong>。
 *
 * <p><strong>本类不重复实现「前缀 + 零填充」</strong>（硬约束 ②）：
 * 格式化规则<strong>只在 {@link TestCaseCode#of(long)} 一处</strong>。
 * 本类若自带一份 {@code format(...)}，两份实现会各自演化，
 * 而<strong>编译器不会发现它们已经不一致</strong>
 * （{@code 09-test-plan.md} 的用例应直接断言 {@code TestCaseCode.of(42)}
 * 的文本，而不是断言本类的一个便捷方法）。
 */
public class TestCaseCodePolicy {

    private final TestCaseSequencePort sequencePort;

    /**
     * 构造编码策略。
     *
     * @param sequencePort 序号分配端口
     */
    public TestCaseCodePolicy(TestCaseSequencePort sequencePort) {
        this.sequencePort = Objects.requireNonNull(sequencePort, "序号端口不能为空");
    }

    /**
     * 生成下一个用例编码。
     *
     * @param tenantId 租户标识
     * @return 形如 {@code TC000042} 的编码
     */
    public TestCaseCode next(long tenantId) {
        long seq = sequencePort.nextTestCaseSeq(tenantId);
        return TestCaseCode.of(seq);
    }
}

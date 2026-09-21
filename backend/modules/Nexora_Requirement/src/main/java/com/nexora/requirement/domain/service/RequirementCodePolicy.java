package com.nexora.requirement.domain.service;

import com.nexora.requirement.domain.model.RequirementCode;
import com.nexora.requirement.domain.repository.RequirementSequencePort;
import java.util.Locale;
import java.util.Objects;

/**
 * 需求编码生成（决策 D22：<strong>由后端生成</strong>，不由用户输入）。
 *
 * <p>格式：{@code REQ} + 至少 6 位序号，形如 {@code REQ000042}。
 *
 * <table border="1">
 *   <caption>为什么需求编码由后端生成（与 M06 的项目编码由用户输入相反）</caption>
 *   <tr><th>理由</th><th>说明</th></tr>
 *   <tr><td>需求是<strong>高频创建</strong>的</td>
 *       <td>让用户每次想一个唯一编码是无谓的摩擦，且会导致编码格式漂移
 *           （{@code REQ1} / {@code REQ-1} / {@code 需求1}）</td></tr>
 *   <tr><td>需求的「给人看的标识」是标题</td>
 *       <td>编码只需要「能引用」，不需要「有意义」</td></tr>
 * </table>
 *
 * <p><strong>不用「查最大值 + 1」</strong>：并发下会产生重复。序号由
 * {@link RequirementSequencePort} 原子分配（决策 D48），且与事务同生共死（不跳号）。
 *
 * <p><strong>位数与溢出</strong>：序号<strong>零填充到 6 位</strong>，但<strong>不做截断</strong>——
 * 序号 1000000 生成 {@code REQ1000000}（10 位），仍然满足
 * {@link RequirementCode} 的格式 {@code ^[A-Z][A-Z0-9]{1,9}$}。
 * 上限是 9,999,999（{@code REQ} + 7 位）。再往上会因编码格式校验失败而拒绝创建，
 * 届时需要扩展位数上限（{@link RequirementCode#MAX_LENGTH} 与库层的
 * {@code varchar(16)} 都还有余量）——<strong>这是一个已知的边界，不是静默截断</strong>。
 *
 * <p><strong>为什么不用 {@code RequirementCode} 承载「是否允许用户自定义」</strong>：
 * 决策 D22 明确第一阶段不允许用户自定义编码。若评审要求开放，本类需要增加一个
 * 「校验用户输入」的分支，并处理「用户输入与自动生成冲突」。
 */
public class RequirementCodePolicy {

    /** 编码前缀。 */
    private static final String PREFIX = "REQ";

    /** 序号零填充宽度（不足补零，超过不截断）。 */
    private static final int SEQUENCE_WIDTH = 6;

    private final RequirementSequencePort sequencePort;

    /**
     * 构造编码策略。
     *
     * @param sequencePort 序号分配端口
     */
    public RequirementCodePolicy(RequirementSequencePort sequencePort) {
        this.sequencePort = Objects.requireNonNull(sequencePort, "序号端口不能为空");
    }

    /**
     * 生成下一个需求编码。
     *
     * @param tenantId 租户标识
     * @return 形如 {@code REQ000042} 的编码
     */
    public RequirementCode next(long tenantId) {
        long seq = sequencePort.nextRequirementSeq(tenantId);
        return new RequirementCode(
                PREFIX + String.format("%0" + SEQUENCE_WIDTH + "d", seq));
    }
}

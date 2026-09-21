package com.nexora.requirement.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.requirement.domain.RequirementErrorCode;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 需求编码。
 *
 * <p>格式 {@code ^[A-Z][A-Z0-9]{1,9}$}——<strong>与 M06 的 {@code ProjectCode} 完全一致</strong>。
 * 同一格式在 M06 与 M07 是刻意一致的：前端表单可以复用校验规则，
 * 用户也不会遇到「项目编码能用短横线但需求编码不能」这种不一致。
 *
 * <p><strong>但生成方式不同</strong>（决策 D22）：
 *
 * <table border="1">
 *   <caption>为什么项目编码由用户输入、需求编码由后端生成</caption>
 *   <tr><th>理由</th><th>说明</th></tr>
 *   <tr><td>需求是<strong>高频创建</strong>的（一个团队每周几十条）</td>
 *       <td>让用户每次想一个唯一编码是无谓的摩擦，且会导致编码格式漂移
 *           （{@code REQ1} / {@code REQ-1} / {@code 需求1}）</td></tr>
 *   <tr><td>项目是<strong>低频创建</strong>的（一个团队一年几个）</td>
 *       <td>让用户起一个有意义的编码（{@code NEX} / {@code PAY}）是有价值的
 *           ——项目编码是给人看的标识</td></tr>
 *   <tr><td>需求的「给人看的标识」是<strong>标题</strong></td>
 *       <td>编码只需要「能引用」，不需要「有意义」</td></tr>
 * </table>
 *
 * <p>生成者是 {@link com.nexora.requirement.domain.service.RequirementCodePolicy}
 * （形如 {@code REQ000042}）；唯一性范围是 {@code (tenant_id, code)}——
 * 不同租户可以各有 {@code REQ000001}。
 *
 * <p><strong>本值对象不做归一</strong>（与 M06 的 {@code ProjectCode} 不同）：
 * 编码不由用户输入，没有「大小写 / 首尾空白」的输入形态需要归一。
 *
 * @param value 编码
 */
public record RequirementCode(String value) {

    /** 编码格式：大写字母开头，后跟 1–9 位大写字母或数字（总长 2–10）。 */
    private static final Pattern FORMAT = Pattern.compile("^[A-Z][A-Z0-9]{1,9}$");

    /** 编码最大长度，与库层 {@code requirement.code varchar(16)} 留出余量。 */
    public static final int MAX_LENGTH = 10;

    /**
     * 构造编码并校验格式。
     *
     * @param value 编码
     * @throws NexoraException 为空或不匹配 {@code ^[A-Z][A-Z0-9]{1,9}$}
     */
    public RequirementCode {
        Objects.requireNonNull(value, "需求编码不可为空");
        if (!FORMAT.matcher(value).matches()) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_CODE_INVALID,
                    "需求编码格式非法：" + value + "（应为 2–10 位大写字母与数字，首字符为字母）");
        }
    }
}

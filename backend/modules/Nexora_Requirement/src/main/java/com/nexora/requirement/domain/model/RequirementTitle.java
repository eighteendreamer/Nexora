package com.nexora.requirement.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.requirement.domain.RequirementErrorCode;

/**
 * 需求标题。
 *
 * <p>约束：去首尾空白后非空、长度 ≤ 256（与库层 {@code requirement.title varchar(256)} 一致）。
 *
 * <p><strong>为什么单独做值对象而不是直接用 {@code String}</strong>：
 * 「标题非空」这条规则在创建、更新、从模板创建三条路径上都要成立，
 * 而 {@code String} 无法携带这条约束——漏掉其中一条不会报错，
 * 只会在库里留下一行空标题。值对象让「不合法就构造不出来」。
 *
 * @param value 去首尾空白后的标题
 */
public record RequirementTitle(String value) {

    /** 标题最大长度，与库层 {@code requirement.title varchar(256)} 一致。 */
    public static final int MAX_LENGTH = 256;

    /**
     * 构造标题并校验。
     *
     * @param value 原始标题
     * @throws NexoraException 去空白后为空或超长
     */
    public RequirementTitle {
        String trimmed = value == null ? null : value.trim();
        if (trimmed == null || trimmed.isEmpty()) {
            throw new NexoraException(RequirementErrorCode.REQUIREMENT_TITLE_INVALID, "需求标题不能为空");
        }
        if (trimmed.length() > MAX_LENGTH) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_TITLE_INVALID,
                    "需求标题长度不能超过 " + MAX_LENGTH + "，实际：" + trimmed.length());
        }
        value = trimmed;
    }
}

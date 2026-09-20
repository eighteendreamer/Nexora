package com.nexora.project.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.project.domain.ProjectErrorCode;

/**
 * 项目名称。
 *
 * <p>约束：去首尾空白后非空、长度 ≤ 128（与库层 {@code varchar(128)} 一致）。
 *
 * <p><strong>为什么单独做值对象而不是直接用 {@code String}</strong>：
 * 「名称非空」这条规则在创建、重命名、导入三条路径上都要成立，
 * 而 {@code String} 无法携带这条约束——漏掉其中一条不会报错，
 * 只会在库里留下一行空名字。值对象让「不合法就构造不出来」。
 *
 * @param value 去首尾空白后的名称
 */
public record ProjectName(String value) {

    /** 名称最大长度，与库层 {@code project.name varchar(128)} 一致。 */
    public static final int MAX_LENGTH = 128;

    /**
     * 构造名称并校验。
     *
     * @param value 原始名称
     * @throws NexoraException 去空白后为空或超长
     */
    public ProjectName {
        String trimmed = value == null ? null : value.trim();
        if (trimmed == null || trimmed.isEmpty()) {
            throw new NexoraException(ProjectErrorCode.PROJECT_NAME_INVALID, "项目名称不能为空");
        }
        if (trimmed.length() > MAX_LENGTH) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_NAME_INVALID,
                    "项目名称长度不能超过 " + MAX_LENGTH + "，实际：" + trimmed.length());
        }
        value = trimmed;
    }
}

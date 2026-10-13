package com.nexora.cicd.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;

/**
 * 分支名（{@code 02-domain-model.md} §2.1 —— 默认分支与触发匹配用）。
 *
 * <p>形状照 git 的 refname 约束**取子集**（{@code 09} §3.3 逐字）：非空、≤ 128、
 * 禁空白与 {@code ~ ^ : ? * [}。⚠️ 这是**平台接受面**的子集而非全集——
 * 目的是挡住「会破坏 refs 解析的字符」，不是复刻 git 的全部规则（登记该取舍）。
 *
 * @param value 分支名
 */
public record BranchName(String value) {

    /** 最长 128 字符（与库层 varchar(128) 同宽）。 */
    private static final int MAX_LENGTH = 128;

    /** git refname 里会破坏解析的字符（取子集——见类注释的取舍登记）。 */
    private static final String FORBIDDEN = "~^:?*[";

    public BranchName {
        if (value == null || value.isBlank()) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "分支名不能为空");
        }
        String trimmed = value.trim();
        if (trimmed.length() > MAX_LENGTH) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "分支名不能超过 " + MAX_LENGTH + " 个字符");
        }
        for (int index = 0; index < trimmed.length(); index++) {
            char ch = trimmed.charAt(index);
            if (Character.isWhitespace(ch) || ch < 0x20 || ch == 0x7F) {
                throw new NexoraException(ErrorCode.BAD_REQUEST, "分支名不得包含空白或控制字符");
            }
            if (FORBIDDEN.indexOf(ch) >= 0) {
                throw new NexoraException(
                        ErrorCode.BAD_REQUEST, "分支名不得包含 " + FORBIDDEN + " 中的字符");
            }
        }
        value = trimmed;
    }

    @Override
    public String toString() {
        return value;
    }
}

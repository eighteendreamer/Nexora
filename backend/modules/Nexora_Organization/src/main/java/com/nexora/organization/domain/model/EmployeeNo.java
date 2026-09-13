package com.nexora.organization.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.domain.OrganizationErrorCode;
import java.util.regex.Pattern;

/**
 * 员工工号值对象。
 *
 * <p>对应 {@code 02-domain-model.md} §9。工号在<strong>租户内唯一</strong>且离职后
 * 不可复用（设计决策 D12）——复用会让「离职-复职-再离职」的历史互相覆盖，
 * 无法追溯。
 *
 * @param value 工号，字母、数字、下划线、连字符，长度 1–32
 */
public record EmployeeNo(String value) {

    /** 工号格式：字母、数字、下划线、连字符，长度 1–32。 */
    private static final Pattern PATTERN = Pattern.compile("^[A-Za-z0-9_-]{1,32}$");

    public EmployeeNo {
        if (value == null || value.isBlank()) {
            throw new NexoraException(OrganizationErrorCode.EMPLOYEE_NO_INVALID, "工号不能为空");
        }
        String normalized = value.trim();
        if (!PATTERN.matcher(normalized).matches()) {
            throw new NexoraException(
                    OrganizationErrorCode.EMPLOYEE_NO_INVALID,
                    "工号需匹配 ^[A-Za-z0-9_-]{1,32}$，实际输入：" + normalized);
        }
        value = normalized;
    }

    /**
     * 构造工号。
     *
     * @param value 工号
     * @return 工号
     */
    public static EmployeeNo of(String value) {
        return new EmployeeNo(value);
    }

    @Override
    public String toString() {
        return value;
    }
}

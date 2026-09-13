package com.nexora.organization.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.domain.OrganizationErrorCode;

/**
 * 员工姓名值对象。
 *
 * @param value 姓名，去首尾空白后 1–32 字符
 */
public record EmployeeName(String value) {

    private static final int MAX_LENGTH = 32;

    public EmployeeName {
        if (value == null || value.isBlank()) {
            throw new NexoraException(OrganizationErrorCode.EMPLOYEE_NAME_INVALID, "员工姓名不能为空");
        }
        String normalized = value.trim();
        if (normalized.length() > MAX_LENGTH) {
            throw new NexoraException(
                    OrganizationErrorCode.EMPLOYEE_NAME_INVALID,
                    "员工姓名长度不能超过 " + MAX_LENGTH + " 个字符，实际长度：" + normalized.length());
        }
        value = normalized;
    }

    /**
     * 构造员工姓名。
     *
     * @param value 姓名
     * @return 员工姓名
     */
    public static EmployeeName of(String value) {
        return new EmployeeName(value);
    }

    @Override
    public String toString() {
        return value;
    }
}

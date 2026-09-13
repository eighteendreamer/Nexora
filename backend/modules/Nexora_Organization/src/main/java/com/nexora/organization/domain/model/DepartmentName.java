package com.nexora.organization.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.domain.OrganizationErrorCode;

/**
 * 部门名称值对象。
 *
 * @param value 名称，去首尾空白后 1–64 字符
 */
public record DepartmentName(String value) {

    private static final int MAX_LENGTH = 64;

    public DepartmentName {
        if (value == null || value.isBlank()) {
            throw new NexoraException(OrganizationErrorCode.DEPARTMENT_NAME_INVALID, "部门名称不能为空");
        }
        String normalized = value.trim();
        if (normalized.length() > MAX_LENGTH) {
            throw new NexoraException(
                    OrganizationErrorCode.DEPARTMENT_NAME_INVALID,
                    "部门名称长度不能超过 " + MAX_LENGTH + " 个字符，实际长度：" + normalized.length());
        }
        value = normalized;
    }

    /**
     * 构造部门名称。
     *
     * @param value 名称
     * @return 部门名称
     */
    public static DepartmentName of(String value) {
        return new DepartmentName(value);
    }

    @Override
    public String toString() {
        return value;
    }
}

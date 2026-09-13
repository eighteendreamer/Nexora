package com.nexora.organization.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.domain.OrganizationErrorCode;
import java.util.regex.Pattern;

/**
 * 部门编码值对象。
 *
 * <p>对应 {@code 02-domain-model.md} §9。刻意允许大写：部门编码常与外部 HR 系统
 * 对接，强制小写会带来无谓的映射成本。
 *
 * @param value 编码值
 */
public record DepartmentCode(String value) {

    /** 编码格式：字母、数字、下划线、连字符，长度 1–32。 */
    private static final Pattern PATTERN = Pattern.compile("^[A-Za-z0-9_-]{1,32}$");

    public DepartmentCode {
        if (value == null || value.isBlank()) {
            throw new NexoraException(OrganizationErrorCode.DEPARTMENT_CODE_INVALID, "部门编码不能为空");
        }
        String normalized = value.trim();
        if (!PATTERN.matcher(normalized).matches()) {
            throw new NexoraException(
                    OrganizationErrorCode.DEPARTMENT_CODE_INVALID,
                    "部门编码需匹配 ^[A-Za-z0-9_-]{1,32}$，实际输入：" + normalized);
        }
        value = normalized;
    }

    /**
     * 构造部门编码。
     *
     * @param value 编码值
     * @return 部门编码
     */
    public static DepartmentCode of(String value) {
        return new DepartmentCode(value);
    }

    @Override
    public String toString() {
        return value;
    }
}

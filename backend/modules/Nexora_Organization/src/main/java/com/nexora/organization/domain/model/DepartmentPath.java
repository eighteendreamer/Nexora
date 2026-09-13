package com.nexora.organization.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.domain.OrganizationErrorCode;
import java.util.regex.Pattern;

/**
 * 部门物化路径值对象。
 *
 * <p>对应 {@code 02-domain-model.md} §9，形如 {@code /1/5/12/}。
 * 它是<strong>派生数据</strong>，但被纳入聚合由不变式强制与 {@code parentId} 强一致：
 * 两者一旦不一致，「查子树」会静默少数据而不报错，这类问题极难发现
 * （{@code 03-database-design.md} §3.2）。
 *
 * @param value 路径值，必须以 {@code /} 开头结尾，由纯数字段构成
 */
public record DepartmentPath(String value) {

    /** 路径格式：{@code /数字/数字/.../}，必须以斜杠开头结尾。 */
    private static final Pattern PATTERN = Pattern.compile("^/(\\d+/)+$");

    public DepartmentPath {
        if (value == null || value.isBlank()) {
            throw new NexoraException(OrganizationErrorCode.DEPARTMENT_PATH_INVALID, "部门路径不能为空");
        }
        if (!PATTERN.matcher(value).matches()) {
            throw new NexoraException(
                    OrganizationErrorCode.DEPARTMENT_PATH_INVALID,
                    "部门路径需匹配 ^/(\\d+/)+$，实际输入：" + value);
        }
    }

    /**
     * 构造部门路径。
     *
     * @param value 路径值
     * @return 部门路径
     */
    public static DepartmentPath of(String value) {
        return new DepartmentPath(value);
    }

    /**
     * 构造根部门路径：{@code /{departmentId}/}。
     *
     * @param departmentId 部门主键
     * @return 根部门路径
     */
    public static DepartmentPath root(long departmentId) {
        return new DepartmentPath("/" + departmentId + "/");
    }

    /**
     * 构造子部门路径：父路径 + 自身主键 + {@code /}。
     *
     * @param parentPath   父部门路径，例如 {@code /1/5/}
     * @param departmentId 自身主键
     * @return 子部门路径，例如 {@code /1/5/12/}
     */
    public static DepartmentPath childOf(DepartmentPath parentPath, long departmentId) {
        return new DepartmentPath(parentPath.value() + departmentId + "/");
    }

    /**
     * 把路径中的旧前缀替换为新前缀，用于部门移动后重建子树路径。
     *
     * @param oldPrefix 原子树前缀（被移动部门的原路径）
     * @param newPrefix 新子树前缀（被移动部门的新路径）
     * @return 重建后的路径
     * @throws NexoraException 当前路径不以旧前缀开头（说明子树数据已不一致）
     */
    public DepartmentPath replacePrefix(DepartmentPath oldPrefix, DepartmentPath newPrefix) {
        if (!value.startsWith(oldPrefix.value())) {
            throw new NexoraException(
                    OrganizationErrorCode.DEPARTMENT_PATH_INVALID,
                    "路径 " + value + " 不以 " + oldPrefix.value() + " 开头，子树重建已中止");
        }
        return new DepartmentPath(newPrefix.value() + value.substring(oldPrefix.value().length()));
    }

    @Override
    public String toString() {
        return value;
    }
}

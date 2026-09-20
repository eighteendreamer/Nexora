package com.nexora.project.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.regex.Pattern;

/**
 * 部门引用（部门标识 + 物化路径快照）。
 *
 * <p>两个组件必须同时存在：库层 {@code ck_project_member_department_pair}
 * 要求 {@code (department_id IS NULL) = (department_path IS NULL)}，
 * 值对象把这个「要么都有、要么都没有」的约束提到了类型层面——
 * 用一个可为 {@code null} 的 {@code DepartmentRef} 字段表达「没有部门快照」，
 * 而不是两个各自可空的列（后者允许出现「只有 id 没有 path」的中间态）。
 *
 * <p><strong>{@code path} 的格式是「首尾都带斜杠」</strong>，形如 {@code /1/5/}
 * （来自 M02 的 {@code EmployeeSnapshot.primaryDepartmentPath}）。这不是美学选择，而是前缀匹配正确性的前提：
 *
 * <pre>
 * 部门 5 的 path = '/1/5/'，部门 50 的 path = '/1/50/'
 *   ❌ path 前缀 '/1/5'  → 同时匹配 '/1/5/' 与 '/1/50/'（跨部门越权）
 *   ✅ path 前缀 '/1/5/' → 只匹配 '/1/5/' 与其子树 '/1/5/9/'
 * </pre>
 *
 * <p>因此本值对象<strong>保证 {@code path} 以 {@code /} 结尾</strong>，
 * 调用方直接把 {@code path()} 当 LIKE 前缀使用即可，不需要（也不应该）在 SQL 里拼尾斜杠
 * ——把规则留在 Java 里可以写单测，留在 SQL 里只能靠集成测试。
 *
 * <p><strong>路径不可用时没有快照，而不是「只有 id 的快照」</strong>：M02 的
 * {@code EmployeeSnapshot} 同时给出 {@code primaryDepartmentId} 与
 * {@code primaryDepartmentPath}，但路径可能在部门已不可解析时缺失。
 * 这时 {@link #of(Long, String)} 返回 {@code null}（表示「没有部门快照」），
 * 让成员表的 {@code department_id / department_path} 两列<strong>一起为 NULL</strong>——
 * 库层 {@code ck_project_member_department_pair} 要求两者同生同灭，
 * 而「有 id 没有 path」的中间态会让部门子树过滤静默失效。
 *
 * @param departmentId 部门标识，必须为正数
 * @param path         物化路径，形如 {@code /1/5/}（首尾都带斜杠）
 */
public record DepartmentRef(long departmentId, String path) {

    /** 物化路径格式：由若干「数字 + 斜杠」组成，因此首尾都带斜杠。 */
    private static final Pattern PATH_FORMAT = Pattern.compile("^/(\\d+/)+$");

    /**
     * 构造部门引用并校验。
     *
     * @param departmentId 部门标识
     * @param path         物化路径
     * @throws NexoraException 部门标识非正数，或路径不匹配 {@code ^/(\d+/)+$}
     */
    public DepartmentRef {
        if (departmentId <= 0) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "部门标识必须为正数，实际：" + departmentId);
        }
        if (path == null || !PATH_FORMAT.matcher(path).matches()) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "部门物化路径须匹配 " + PATH_FORMAT.pattern() + "（首尾都带斜杠），实际：" + path);
        }
    }

    /**
     * 由 M02 的部门快照构造（部门标识与物化路径<strong>缺一不可</strong>）。
     *
     * @param departmentId 部门标识，可为 {@code null}
     * @param path         物化路径，可为 {@code null}
     * @return 部门引用；任一参数缺失时返回 {@code null}（表示「没有部门快照」）
     * @throws NexoraException 两个参数都有值但路径格式非法
     */
    public static DepartmentRef of(Long departmentId, String path) {
        if (departmentId == null || path == null || path.isBlank()) {
            return null;
        }
        return new DepartmentRef(departmentId, path);
    }

    /**
     * 本部门路径是否包含指定部门（含自身）。
     *
     * <p>用于「某成员是否属于部门 X 及其子树」这类内存判定（例如单元测试与调试），
     * <strong>不用于替换 SQL 里的前缀匹配</strong>——列表查询的可见性过滤必须在 SQL 里完成
     * （{@code 05-permission-matrix.md} §7.5 规则 1：在 Java 里过滤会让分页的 {@code total} 失真）。
     *
     * @param candidateDepartmentId 候选部门标识
     * @return 在子树内（含自身）返回 {@code true}
     */
    public boolean contains(long candidateDepartmentId) {
        return path.contains("/" + candidateDepartmentId + "/");
    }
}

package com.nexora.project.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.List;

/**
 * 项目可见性条件。
 *
 * <p>把 M03 的数据范围快照翻译成<strong>可断言的值对象</strong>，供仓储拼查询条件。
 * 用值对象而不是「拼一个 SQL 片段」的理由见 {@link VisibilityMode}。
 *
 * <p><strong>各模式与列表的对应关系由构造器保证</strong>，调用方不需要（也无法）构造出
 * 自相矛盾的组合：
 *
 * <table border="1">
 *   <caption>模式与列表的对应关系</caption>
 *   <tr><th>模式</th><th>要求</th></tr>
 *   <tr><td>{@code ORGANIZATION}</td><td>{@code organizationIds} 非空
 *       —— 空集合在上游已被翻译为 {@code ALL}（决策 D8）</td></tr>
 *   <tr><td>{@code DEPARTMENT}</td><td>{@code departmentIds} 非空
 *       —— 空集合在上游已被翻译为 {@code NONE}</td></tr>
 *   <tr><td>{@code DEPARTMENT_PATH}</td><td>{@code departmentPaths} 非空，且
 *       <strong>每个元素以 {@code /} 结尾</strong>（决策 D82）</td></tr>
 *   <tr><td>{@code SELF}</td><td>{@code selfUserId} 非空</td></tr>
 *   <tr><td>{@code ALL} / {@code NONE}</td><td>不携带列表</td></tr>
 * </table>
 *
 * <p><strong>为什么 {@code departmentPaths} 的尾斜杠在构造器里强制</strong>：
 * 前缀 {@code /1/5} 会同时匹配 {@code /1/5/} 与 {@code /1/50/}——部门 50 的人被当成
 * 部门 5 的子树，属<strong>跨部门越权</strong>，而这类错误在测试里几乎看不出来
 * （只有当租户恰好有编号相邻的部门时才暴露）。把规则钉在构造器上，
 * 就不需要依赖「每个调用点都记得加斜杠」。
 *
 * @param mode            可见性模式
 * @param organizationIds 企业标识列表（{@code ORGANIZATION} 模式使用）
 * @param departmentIds   部门标识列表（{@code DEPARTMENT} 模式使用）
 * @param departmentPaths 部门路径前缀列表（{@code DEPARTMENT_PATH} 模式使用，元素以 {@code /} 结尾）
 * @param selfUserId      本人账号标识（{@code SELF} 模式使用，IAM 用户主键的字符串形式）
 */
public record ProjectVisibility(
        VisibilityMode mode,
        List<Long> organizationIds,
        List<Long> departmentIds,
        List<String> departmentPaths,
        String selfUserId) {

    /**
     * 构造可见性条件并校验模式与列表的对应关系。
     *
     * @throws NexoraException 模式为空、所需列表为空，或路径前缀不以 {@code /} 结尾
     */
    public ProjectVisibility {
        if (mode == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "可见性模式不能为空");
        }
        organizationIds = organizationIds == null ? List.of() : List.copyOf(organizationIds);
        departmentIds = departmentIds == null ? List.of() : List.copyOf(departmentIds);
        departmentPaths = departmentPaths == null ? List.of() : List.copyOf(departmentPaths);

        switch (mode) {
            case ORGANIZATION -> {
                if (organizationIds.isEmpty()) {
                    throw new NexoraException(
                            ErrorCode.BAD_REQUEST,
                            "ORGANIZATION 模式必须携带企业列表（空集合应翻译为 ALL）");
                }
            }
            case DEPARTMENT -> {
                if (departmentIds.isEmpty()) {
                    throw new NexoraException(
                            ErrorCode.BAD_REQUEST,
                            "DEPARTMENT 模式必须携带部门列表（空集合应翻译为 NONE）");
                }
            }
            case DEPARTMENT_PATH -> assertPathPrefixes(departmentPaths);
            case SELF -> {
                if (selfUserId == null || selfUserId.isBlank()) {
                    throw new NexoraException(
                            ErrorCode.BAD_REQUEST, "SELF 模式必须携带本人账号标识");
                }
            }
            case ALL, NONE -> {
                // 不携带任何列表，无需校验
            }
            default -> throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "未知的可见性模式：" + mode);
        }
    }

    /**
     * 本租户全部项目（无附加条件）。
     *
     * @return 可见性条件
     */
    public static ProjectVisibility all() {
        return new ProjectVisibility(VisibilityMode.ALL, null, null, null, null);
    }

    /**
     * 不可见任何项目（{@code 1 = 0}）。
     *
     * @return 可见性条件
     */
    public static ProjectVisibility none() {
        return new ProjectVisibility(VisibilityMode.NONE, null, null, null, null);
    }

    /**
     * 按企业过滤。
     *
     * @param organizationIds 企业标识列表，不可为空
     * @return 可见性条件
     */
    public static ProjectVisibility organization(List<Long> organizationIds) {
        return new ProjectVisibility(VisibilityMode.ORGANIZATION, organizationIds, null, null, null);
    }

    /**
     * 按精确部门过滤。
     *
     * @param departmentIds 部门标识列表，不可为空
     * @return 可见性条件
     */
    public static ProjectVisibility departments(List<Long> departmentIds) {
        return new ProjectVisibility(VisibilityMode.DEPARTMENT, null, departmentIds, null, null);
    }

    /**
     * 按部门子树（路径前缀）过滤。
     *
     * @param departmentPaths 路径前缀列表，元素须以 {@code /} 结尾
     * @return 可见性条件
     */
    public static ProjectVisibility departmentPaths(List<String> departmentPaths) {
        return new ProjectVisibility(VisibilityMode.DEPARTMENT_PATH, null, null, departmentPaths, null);
    }

    /**
     * 按本人过滤（成员 / 负责人 / 创建者）。
     *
     * @param selfUserId 本人账号标识（IAM 用户主键的字符串形式）
     * @return 可见性条件
     */
    public static ProjectVisibility self(String selfUserId) {
        return new ProjectVisibility(VisibilityMode.SELF, null, null, null, selfUserId);
    }

    /**
     * 是否不受限（可见本租户全部项目）。
     *
     * @return {@code ALL} 模式返回 {@code true}
     */
    public boolean unrestricted() {
        return mode == VisibilityMode.ALL;
    }

    /**
     * 是否看不见任何项目。
     *
     * @return {@code NONE} 模式返回 {@code true}
     */
    public boolean allowsNothing() {
        return mode == VisibilityMode.NONE;
    }

    /**
     * 断言路径前缀都以 {@code /} 结尾。
     *
     * @param paths 路径前缀列表
     */
    private static void assertPathPrefixes(List<String> paths) {
        if (paths.isEmpty()) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "DEPARTMENT_PATH 模式必须携带路径前缀列表");
        }
        for (String path : paths) {
            if (path == null || !path.endsWith("/")) {
                // 不带尾斜杠的前缀会误匹配相邻编号的部门（'/1/5' 命中 '/1/50/'），属越权
                throw new NexoraException(
                        ErrorCode.BAD_REQUEST,
                        "部门路径前缀必须以 '/' 结尾，否则会误匹配相邻编号的部门：" + path);
            }
        }
    }
}

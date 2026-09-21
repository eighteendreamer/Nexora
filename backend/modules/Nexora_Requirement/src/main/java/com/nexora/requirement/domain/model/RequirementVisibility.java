package com.nexora.requirement.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.List;

/**
 * 需求可见性条件（<strong>由 M06 给出，M07 不自己算</strong>）。
 *
 * <p>它是 M06 的 {@code VisibleProjects}（{@code unrestricted} / {@code projectIds} /
 * {@code truncated}）加上「当前操作人的两个标识」后的查询条件载体。
 *
 * <p><strong>三种形态必须都实现</strong>（{@code 02-domain-model.md} §10.2）：
 *
 * <table border="1">
 *   <caption>三分支</caption>
 *   <tr><th>分支</th><th>条件</th><th>SQL 形状</th><th>是否需要 degradations</th></tr>
 *   <tr><td>A</td><td>{@code unrestricted = true}</td>
 *       <td>不加项目过滤</td><td>否</td></tr>
 *   <tr><td>B</td><td>有可见项目集合</td>
 *       <td>{@code project_id IN (...) OR created_by = ? OR owner_employee_id = ?}</td>
 *       <td>否</td></tr>
 *   <tr><td>C</td><td>{@code truncated = true}</td>
 *       <td>降级为「我相关的」（去掉项目分支）</td><td><strong>是</strong></td></tr>
 * </table>
 *
 * <p><strong>分支 B 的两个 {@code OR} 分支为什么必须存在</strong>：
 *
 * <table border="1">
 *   <caption>缺失的后果</caption>
 *   <tr><th>分支</th><th>若缺失会怎样</th></tr>
 *   <tr><td>{@code created_by = selfUserId}</td>
 *       <td>「我提的草稿还没选项目」在列表里消失——用户会以为自己刚提的需求丢了</td></tr>
 *   <tr><td>{@code owner_employee_id = selfEmployeeId}</td>
 *       <td>「我是负责人但不在项目里」（跨部门协作）的需求消失</td></tr>
 * </table>
 *
 * <p><strong>{@code selfEmployeeId} 为 {@code null} 时必须跳过该分支</strong>：
 * 不能把 {@code owner_employee_id = NULL} 写进条件——SQL 的三值逻辑下它恒为
 * {@code UNKNOWN}，会让整个 {@code OR} <strong>部分失效</strong>
 * （{@code OR} 里只要有一个 {@code TRUE} 就通过，但 {@code UNKNOWN} 不等于 {@code TRUE}）。
 * 这是 M06 的 {@code SELF} 数据范围踩过的同一处细节，M07 直接复用该结论。
 *
 * <p><strong>可见性过滤必须在 SQL 里完成</strong>（规则 1）：禁止「先查全量再在 Java 里
 * {@code if (!visible)}」——那会让分页的 {@code total} 与条目数不一致、
 * 在两次调用之间产生「项目被转走」的窗口，而且极易漏写。
 *
 * @param unrestricted   {@code true} 表示不加项目过滤（数据范围 {@code ALL}）
 * @param projectIds     可见项目 id（{@code unrestricted = false} 时有效）
 * @param truncated      {@code true} 表示可见项目数超过上限、集合不完整（分支 C，必须降级）
 * @param selfUserId     当前账号标识（用于「我提的」分支），可为 {@code null}
 * @param selfEmployeeId 当前员工标识（用于「我负责的」分支），可为 {@code null}
 */
public record RequirementVisibility(
        boolean unrestricted,
        List<Long> projectIds,
        boolean truncated,
        String selfUserId,
        Long selfEmployeeId) {

    /**
     * 构造可见性条件并校验形态一致。
     *
     * <p>「受限且项目集合为空」是<strong>合法</strong>形态：它表示「本项目集合内没有可见项目」，
     * 仓储侧生成 {@code 1 = 0}。失败方向指向更严（看不见），不是更宽。
     *
     * @throws NexoraException 不受限却携带了项目集合 / 截断标记，或项目 id 非正数
     */
    public RequirementVisibility {
        projectIds = projectIds == null ? List.of() : List.copyOf(projectIds);
        if (unrestricted && (!projectIds.isEmpty() || truncated)) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "不受限的可见性不应携带项目集合或截断标记"
                            + "（M06 的 VisibleProjects 已保证形态互斥）");
        }
        for (Long projectId : projectIds) {
            if (projectId == null || projectId <= 0) {
                throw new NexoraException(
                        ErrorCode.BAD_REQUEST, "可见项目 id 必须为正数：" + projectId);
            }
        }
    }

    /**
     * 不受限：本租户全部需求（数据范围 {@code ALL}）。
     *
     * @param selfUserId     当前账号标识，可为 {@code null}
     * @param selfEmployeeId 当前员工标识，可为 {@code null}
     * @return 可见性条件
     */
    public static RequirementVisibility unrestricted(String selfUserId, Long selfEmployeeId) {
        return new RequirementVisibility(true, List.of(), false, selfUserId, selfEmployeeId);
    }

    /**
     * 受限：可见项目集合 + 「我相关的」两个分支（分支 B）。
     *
     * @param projectIds     可见项目 id
     * @param selfUserId     当前账号标识，可为 {@code null}
     * @param selfEmployeeId 当前员工标识，可为 {@code null}
     * @return 可见性条件
     */
    public static RequirementVisibility ofProjects(
            List<Long> projectIds, String selfUserId, Long selfEmployeeId) {
        return new RequirementVisibility(false, projectIds, false, selfUserId, selfEmployeeId);
    }

    /**
     * 降级：可见项目过多（{@code truncated}），只保留「我相关的」（分支 C）。
     *
     * <p>调用方<strong>必须</strong>在响应里带 {@code degradations}。
     *
     * @param selfUserId     当前账号标识，可为 {@code null}
     * @param selfEmployeeId 当前员工标识，可为 {@code null}
     * @return 可见性条件
     */
    public static RequirementVisibility truncatedToSelf(String selfUserId, Long selfEmployeeId) {
        return new RequirementVisibility(false, List.of(), true, selfUserId, selfEmployeeId);
    }

    /**
     * 不可见任何需求。
     *
     * <p>用 {@code selfUserId = null} 表示「没有任何『我相关的』分支」，
     * 仓储侧会生成 {@code 1 = 0}。
     *
     * @return 不可见的可见性条件
     */
    public static RequirementVisibility none() {
        return new RequirementVisibility(false, List.of(), false, null, null);
    }

    /**
     * 是否需要「我提的」分支。
     *
     * @return 账号标识非空返回 {@code true}
     */
    public boolean matchesSelfUser() {
        return selfUserId != null && !selfUserId.isBlank();
    }

    /**
     * 是否需要「我负责的」分支。
     *
     * <p>返回 {@code false} 时仓储<strong>必须跳过</strong>该分支——
     * 把 {@code owner_employee_id = NULL} 写进条件会让整个 {@code OR} 部分失效。
     *
     * @return 员工标识非空返回 {@code true}
     */
    public boolean matchesSelfEmployee() {
        return selfEmployeeId != null;
    }
}

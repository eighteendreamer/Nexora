package com.nexora.task.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.List;

/**
 * 任务可见性条件（<strong>由 M06 给出，M08 不自己算</strong>，
 * 照抄 M07 的 {@code RequirementVisibility}）。
 *
 * <p>它是 M06 的 {@code VisibleProjects}（{@code unrestricted} / {@code projectIds} /
 * {@code truncated}）加上「当前操作人的两个标识」后的查询条件载体。
 *
 * <p><strong>三种形态必须都实现</strong>：
 *
 * <table border="1">
 *   <caption>三分支</caption>
 *   <tr><th>分支</th><th>条件</th><th>SQL 形状</th><th>是否需要 degradations</th></tr>
 *   <tr><td>A</td><td>{@code unrestricted = true}</td>
 *       <td>不加项目过滤</td><td>否</td></tr>
 *   <tr><td>B</td><td>有可见项目集合</td>
 *       <td>{@code project_id IN (...) OR assignee_employee_id = ? OR reporter_employee_id = ?}</td>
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
 *   <tr><td>{@code reporter_employee_id = selfEmployeeId}</td>
 *       <td>「我提的 Bug 但我不在项目里」在列表里消失——
 *           用户会以为自己刚提的缺陷丢了</td></tr>
 *   <tr><td>{@code assignee_employee_id = selfEmployeeId}</td>
 *       <td>「我是负责人但不在项目里」（跨部门协作）的任务消失</td></tr>
 * </table>
 *
 * <p><strong>M08 用 {@code reporter} 而不是 M07 的 {@code created_by}</strong>：
 * M07 的草稿没有项目、靠 {@code created_by}（账号标识）兜底；
 * M08 的 {@code project_id} 恒非空，而 {@code reporter_employee_id} 是
 * <strong>员工标识</strong>——「我提的」在 M08 的语义是「我报告的」，
 * 用员工标识比账号标识更贴合（{@code 02-domain-model.md} §2.1）。
 *
 * <p><strong>{@code selfEmployeeId} 为 {@code null} 时必须跳过该分支</strong>：
 * 不能把 {@code assignee_employee_id = NULL} 写进条件——SQL 的三值逻辑下它恒为
 * {@code UNKNOWN}，会让整个 {@code OR} <strong>部分失效</strong>。
 *
 * <p><strong>可见性过滤必须在 SQL 里完成</strong>：禁止「先查全量再在 Java 里
 * {@code if (!visible)}」——那会让分页的 {@code total} 与条目数不一致、
 * 在两次调用之间产生「项目被转走」的窗口，而且极易漏写。
 *
 * @param unrestricted   {@code true} 表示不加项目过滤（数据范围 {@code ALL}）
 * @param projectIds     可见项目 id（{@code unrestricted = false} 时有效）
 * @param truncated      {@code true} 表示可见项目数超过上限、集合不完整（分支 C，必须降级）
 * @param selfEmployeeId 当前员工标识（用于「我负责的 / 我提的」两个分支），可为 {@code null}
 */
public record TaskVisibility(
        boolean unrestricted,
        List<Long> projectIds,
        boolean truncated,
        Long selfEmployeeId) {

    /**
     * 构造可见性条件并校验形态一致。
     *
     * <p>「受限且项目集合为空」是<strong>合法</strong>形态：它表示「本项目集合内没有
     * 可见项目」，仓储侧生成 {@code 1 = 0}。失败方向指向更严（看不见），不是更宽。
     *
     * @throws NexoraException 不受限却携带了项目集合 / 截断标记，或项目 id 非正数
     */
    public TaskVisibility {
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
     * 不受限：本租户全部任务（数据范围 {@code ALL}）。
     *
     * @param selfEmployeeId 当前员工标识，可为 {@code null}
     * @return 可见性条件
     */
    public static TaskVisibility unrestricted(Long selfEmployeeId) {
        return new TaskVisibility(true, List.of(), false, selfEmployeeId);
    }

    /**
     * 受限：可见项目集合 + 「我相关的」两个分支（分支 B）。
     *
     * @param projectIds     可见项目 id
     * @param selfEmployeeId 当前员工标识，可为 {@code null}
     * @return 可见性条件
     */
    public static TaskVisibility ofProjects(List<Long> projectIds, Long selfEmployeeId) {
        return new TaskVisibility(false, projectIds, false, selfEmployeeId);
    }

    /**
     * 降级：可见项目过多（{@code truncated}），只保留「我相关的」（分支 C）。
     *
     * <p>调用方<strong>必须</strong>在响应里带 {@code degradations}。
     *
     * @param selfEmployeeId 当前员工标识，可为 {@code null}
     * @return 可见性条件
     */
    public static TaskVisibility truncatedToSelf(Long selfEmployeeId) {
        return new TaskVisibility(false, List.of(), true, selfEmployeeId);
    }

    /**
     * 不可见任何任务。
     *
     * <p>用 {@code selfEmployeeId = null} 表示「没有任何『我相关的』分支」，
     * 仓储侧会生成 {@code 1 = 0}。
     *
     * @return 不可见的可见性条件
     */
    public static TaskVisibility none() {
        return new TaskVisibility(false, List.of(), false, null);
    }

    /**
     * 是否需要「我负责的 / 我提的」分支。
     *
     * <p>返回 {@code false} 时仓储<strong>必须跳过</strong>该分支——
     * 把 {@code assignee_employee_id = NULL} 写进条件会让整个 {@code OR} 部分失效。
     *
     * @return 员工标识非空返回 {@code true}
     */
    public boolean matchesSelfEmployee() {
        return selfEmployeeId != null;
    }
}

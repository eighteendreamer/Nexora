package com.nexora.project.api;

import java.util.List;

/**
 * 某主体可见的项目范围（跨模块契约）。
 *
 * <p>对应 {@code Nexora_Requirement/01-module-design.md} §4.1.3。它是
 * {@link ProjectVisibilityFacade#visibleProjects(long, long, int)} 的返回值，
 * 也是 M07 / M08 / M09 判定「需求 / 任务 / 缺陷属于可见项目」的唯一输入。
 *
 * <p><strong>为什么不是「一个 id 列表」这么简单</strong>：数据范围为 {@code ALL}
 * 的租户管理员可见<strong>本租户全部项目</strong>，把它展开成一个可能上万条的
 * {@code IN (...)} 既慢又无意义。因此用 {@code unrestricted} 表达「不加项目过滤」，
 * 让调用方<strong>不</strong>拼 {@code project_id IN (...)}。
 *
 * <table border="1">
 *   <caption>三种形态</caption>
 *   <tr><th>形态</th><th>{@code unrestricted}</th><th>{@code projectIds}</th>
 *       <th>{@code truncated}</th><th>调用方应生成的条件</th></tr>
 *   <tr><td>不受限（{@code ALL}）</td><td>{@code true}</td><td>空</td><td>{@code false}</td>
 *       <td>不加项目条件</td></tr>
 *   <tr><td>受限（可见项目有限）</td><td>{@code false}</td><td>可见 id</td>
 *       <td>{@code false}</td><td>{@code project_id IN (:ids)}</td></tr>
 *   <tr><td>受限且被截断</td><td>{@code false}</td><td>前 {@code limit} 个 id</td>
 *       <td>{@code true}</td><td>降级为「我相关的」并提示用户</td></tr>
 * </table>
 *
 * <p><strong>{@code truncated = true} 时调用方必须降级，而不是当作完整集合</strong>：
 * 集合不完整意味着「有些可见项目没被包含」，静默使用会漏数据且不报错。
 * 与「空集合」的语义不同——空集合是<strong>正常结果</strong>
 * （数据范围是 {@code SELF}，或 {@code DEPARTMENT} 但不在任何项目里）。
 *
 * @param unrestricted {@code true} 表示数据范围为 {@code ALL}——
 *                     调用方<strong>不要</strong>加项目过滤条件，等价于「本租户全部项目」
 * @param projectIds   可见项目 id（{@code unrestricted = false} 时有效，已按 limit 截断）
 * @param truncated    {@code true} 表示可见项目数超过 {@code limit}，集合不完整
 */
public record VisibleProjects(boolean unrestricted, List<Long> projectIds, boolean truncated) {

    /**
     * 归一化集合：{@code null} 视为空，并做防御性拷贝。
     *
     * <p>跨模块返回值必须不可变，否则调用方改动它会污染「可见范围」这一判定结果。
     */
    public VisibleProjects {
        projectIds = projectIds == null ? List.of() : List.copyOf(projectIds);
    }

    /**
     * 不受限范围（数据范围为 {@code ALL}，等价于「本租户全部项目」）。
     *
     * <p>命名与 {@code ProjectVisibility.all()} 对齐，且刻意<strong>不</strong>叫
     * {@code unrestricted()}——那会与记录组件访问器同名同参，Java 不允许。
     *
     * @return 不受限的可见范围
     */
    public static VisibleProjects all() {
        return new VisibleProjects(true, List.of(), false);
    }

    /**
     * 可见范围为空（数据范围为 {@code SELF} 且不在任何项目，或 {@code NONE}）。
     *
     * <p>与「不受限」相对：这是<strong>正常结果</strong>，不是降级。
     *
     * @return 空的可见范围
     */
    public static VisibleProjects none() {
        return new VisibleProjects(false, List.of(), false);
    }
}

package com.nexora.task.api;

import java.time.Instant;
import java.time.LocalDate;

/**
 * 任务只读快照（跨模块契约）。
 *
 * <p>对应 {@code 04-api-contract.md} §13.2。供 M09（用例覆盖）/ M13（报表）/
 * M19（通知）引用任务，是<strong>本模块唯一对外暴露的任务数据形态</strong>——
 * 领域聚合 {@code domain.model.Task} 不出模块。
 *
 * <p><strong>刻意不含的字段</strong>（逐条照抄 M07 的 {@code RequirementSnapshot}
 * 的判断）：
 *
 * <table border="1">
 *   <caption>为什么不带这些字段</caption>
 *   <tr><th>字段</th><th>理由</th></tr>
 *   <tr><td>{@code description}</td>
 *       <td>长文本（上限 20000 字符）会让快照变成实体搬运。调用方需要的是
 *           「标识 + 标题 + 状态 + 项目」</td></tr>
 *   <tr><td>自定义字段取值</td>
 *       <td>权威在 M04，需要的一方走 M04 的 {@code CustomFieldFacade}。
 *           M08 代理会多一条<strong>无权限校验</strong>的读路径</td></tr>
 *   <tr><td>{@code cancelledReason} / {@code reopenReason}</td>
 *       <td>可能含对个人的评价（{@code 01-module-design.md} §10）。
 *           需要全文的一方回查详情接口——那里会走可见性校验</td></tr>
 *   <tr><td>{@code path} / {@code depth}</td>
 *       <td>物化路径是<strong>本模块的实现细节</strong>（两步插入、移动时的子树
 *           批量更新）。暴露它会让调用方开始依赖路径格式，
 *           从而把「本模块换一种树实现」变成「跨模块破坏性变更」。
 *           需要层级的一方用 {@code parentId} 自行组装</td></tr>
 *   <tr><td>评论 / 附件 / 工时计数</td>
 *       <td>派生数据会随调用时机漂移，且会让快照的查询变重</td></tr>
 *   <tr><td>{@code labelIds} / {@code requirementIds}</td>
 *       <td>关联是<strong>另一张表</strong>；快照带集合会让它的查询变重。
 *           需要的一方用 {@link TaskQueryFacade#findByRequirement} 反查</td></tr>
 * </table>
 *
 * <p><strong>{@code status} 与 {@code taskType} 为什么用 {@code String}</strong>
 * （与 M06 的 D61、M07 同一决策）：任务状态是<strong>演进中的概念</strong>，
 * 而「M09 因为 M08 加了一个状态值而编译失败」是不必要的耦合。
 * <strong>调用方必须自行处理未知值</strong>——若用 {@code switch} 则要写 {@code default}，
 * 并选一个安全方向（安全方向是「当作不可写」，见
 * {@link TaskQueryFacade#isTaskWritable}）。
 *
 * <p><strong>已知取值清单</strong>（只是清单，不是契约）：
 *
 * <table border="1">
 *   <caption>枚举取值</caption>
 *   <tr><th>字段</th><th>已知取值</th></tr>
 *   <tr><td>{@code status}</td>
 *       <td>{@code TODO} / {@code IN_PROGRESS} / {@code REVIEW} / {@code DONE} /
 *           {@code CANCELLED} / {@code REOPENED} / {@code VERIFIED}</td></tr>
 *   <tr><td>{@code taskType}</td>
 *       <td>{@code TASK} / {@code BUG} / {@code INCIDENT} / {@code IMPROVEMENT} /
 *           {@code TECHNICAL_DEBT}</td></tr>
 * </table>
 *
 * <p><strong>日期字段为什么用 {@code String}</strong>：跨模块快照的字段类型越简单越好。
 * 用 {@code LocalDate} 会迫使调用方引入同样的类型约定（与 M06 / M07 同理）。
 * 因此这里用 ISO-8601 字符串。
 *
 * @param id                 任务标识
 * @param tenantId           租户标识
 * @param projectId          所属项目标识（<strong>恒非空</strong>，任务必然属于一个项目）
 * @param code               任务编码（{@code TASK} + 6 位零填充，租户内唯一）
 * @param title              任务标题
 * @param status             状态（7 个已知取值，见上表；调用方须处理未知值）
 * @param taskType           任务类型（5 个已知取值，见上表；调用方须处理未知值）
 * @param parentId           父任务标识，{@code null} 表示根任务
 * @param assigneeEmployeeId 负责人员工标识，可为 {@code null}
 * @param cycleId            迭代标识，可为 {@code null}
 * @param dueDate            计划完成日期（ISO-8601 date），可为 {@code null}
 * @param createdAt          创建时间（ISO-8601）
 * @param updatedAt          更新时间（ISO-8601）
 */
public record TaskSnapshot(
        long id,
        long tenantId,
        long projectId,
        String code,
        String title,
        String status,
        String taskType,
        Long parentId,
        Long assigneeEmployeeId,
        Long cycleId,
        String dueDate,
        String createdAt,
        String updatedAt) {

    /**
     * 把可空日期转成 ISO-8601 字符串。
     *
     * <p>集中在这里而不是让每个调用点各写一次：{@code null} 与空字符串在
     * 跨模块契约里必须只有一种表达（{@code null}），否则调用方要判两种。
     * 与 M06 的 {@code ProjectSnapshot.iso}、M07 的 {@code RequirementSnapshot.iso}
     * 同名同义，方便三个模块的调用方共用直觉。
     *
     * @param date 日期，可为 {@code null}
     * @return ISO-8601 字符串，入参为 {@code null} 时返回 {@code null}
     */
    public static String iso(LocalDate date) {
        return date == null ? null : date.toString();
    }

    /**
     * 把可空时间转成 ISO-8601 字符串。
     *
     * @param instant 时间，可为 {@code null}
     * @return ISO-8601 字符串，入参为 {@code null} 时返回 {@code null}
     */
    public static String iso(Instant instant) {
        return instant == null ? null : instant.toString();
    }
}

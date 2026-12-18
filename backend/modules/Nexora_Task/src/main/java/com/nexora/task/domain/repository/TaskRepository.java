package com.nexora.task.domain.repository;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.task.domain.model.Task;
import com.nexora.task.domain.model.TaskPath;
import com.nexora.task.domain.model.TaskQuery;
import com.nexora.task.domain.model.TaskStatus;
import com.nexora.task.domain.model.TaskVisibility;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 任务仓储。
 *
 * <p><strong>所有方法显式带 {@code tenantId}</strong>，不提供「不带租户查全部」的重载——
 * 否则调用方很容易写出跨租户查询，而这类越权<strong>不会报错</strong>，
 * 只会静默读到别人的数据（与 M04 / M05 / M06 / M07 的约定一致）。
 *
 * <p><strong>列表查询额外强制 {@link TaskVisibility}</strong>：可见性是任务查询的
 * <strong>必经条件</strong>，把它做成参数而不是「可选条件」，可以让「忘了带可见性」
 * 在编译期就失败。
 *
 * <p><strong>可见性过滤必须在 SQL 里完成</strong>：禁止「先查全量再在 Java 里
 * {@code if (!visible)}」——那会让分页的 {@code total} 与条目数不一致、
 * 在两次调用之间产生「项目被转走」的窗口，而且极易漏写。
 *
 * <p><strong>刻意不提供的方法</strong>：
 * <ul>
 *   <li>{@code delete(...)}：本模块<strong>不提供物理删除</strong>，只提供
 *       {@code CANCELLED}。清理只能通过取消 + 未来的人工数据治理。</li>
 *   <li>{@code findAll()}：任何「查全部任务」的方法都不该存在。</li>
 * </ul>
 *
 * <p><strong>与 {@code 02-domain-model.md} §11 的两处签名差异</strong>（已记入实现报告）：
 * <ol>
 *   <li>{@code insert} <strong>不额外接收 {@code code} 参数</strong>——{@code code}
 *       已经是 {@link Task} 的一个组件，再传一次就是第二个真相来源
 *       （与 M07 的 {@code RequirementRepository.insert(Requirement)} 一致）。</li>
 *   <li>{@link #moveSubtree} <strong>多一个 {@code excludeId}</strong>——
 *       {@code 03-database-design.md} §8.2 的 SQL 里就有 {@code AND id <> ?}，
 *       被移动节点自身由 {@link #update} 单独更新（带乐观锁）。</li>
 * </ol>
 */
public interface TaskRepository {

    /**
     * 插入任务（<strong>两步</strong>：先插入拿 id，再回填 {@code path}）。
     *
     * <p>实现必须：① 以 {@code path = '/0/'} 占位插入并 {@code RETURNING id}；
     * ② 在同一事务内回填真实路径（根为 {@code /id/}，子为父路径 + id + {@code /}）；
     * ③ 返回<strong>回填后</strong>的聚合（调用方需要 id 与真实路径）。
     *
     * <p><strong>为什么返回 {@link Task} 而不是 {@code void}</strong>：
     * 聚合是不可变 record，id 由数据库序列生成，若 {@code insert} 不返回，
     * 调用方就拿不到新任务的 id 与 {@code path}，创建接口无法返回结果。
     *
     * @param task 任务（{@code id} 为空、{@code path} 为占位值）
     * @return 回填了 id 与 path 的任务
     */
    Task insert(Task task);

    /**
     * 乐观锁更新。
     *
     * <p>SQL 形如 {@code UPDATE ... SET version = version + 1 WHERE id = ? AND tenant_id = ?
     * AND version = ?}。<strong>版本递增由库层完成</strong>，聚合携带的 {@code version}
     * 是加载时的值——若在 Java 里先递增，事务回滚后内存与库就不一致了。
     *
     * <p><strong>必须写 {@code null} 字段</strong>（{@code ignoreNulls = false}）：
     * {@code reopen} 要清空 {@code completed_at}、{@code move} 要把 {@code parent_id}
     * 置空。跳过 null 字段会让这些「清空」变成静默无效操作。
     *
     * @param task            任务（携带新状态）
     * @param expectedVersion 期望版本（加载时读到的值）
     * @return 更新成功返回 {@code true}；版本不匹配返回 {@code false}
     *         （调用方映射为 {@code TASK_VERSION_CONFLICT}）
     */
    boolean update(Task task, long expectedVersion);

    /**
     * 批量前缀替换（移动任务时更新全部后代）。
     *
     * <p>实现必须带<strong>尾斜杠</strong>：{@code WHERE path LIKE :oldPrefix || '%'}，
     * 其中前缀形如 {@code '/12/45/'}。不带尾斜杠（{@code '/12/45%'}）会误伤
     * {@code '/12/450/'} 的子树——<strong>把无关任务的 path 改坏</strong>，
     * 而这类损坏<strong>不报错</strong>，只在后续查询时表现为「某些任务从树里消失了」。
     *
     * <p>实现必须<strong>同时递增 {@code version}</strong>：这是批量写，
     * 若不递增，一个并发的「改这个子任务标题」请求会带着旧的 {@code version}
     * 更新成功（<strong>乐观锁失效</strong>）。
     *
     * <p>实现必须<strong>排除被移动的节点自己</strong>（{@code id <> :excludeId}）——
     * 它的 {@code parentId} 与 {@code path} 由 {@link #update} 单独更新。
     *
     * <p><strong>不要用 {@code replace(path, oldPrefix, newPrefix)}</strong>：
     * {@code replace} 会替换<strong>所有</strong>出现，而前缀拼接是精确的。
     *
     * @param tenantId   租户标识
     * @param oldPrefix  旧前缀（带尾斜杠，由 {@code TaskPath.subtreePrefix()} 给出）
     * @param newPrefix  新前缀（带尾斜杠）
     * @param depthDelta 深度增量（{@code newDepth - oldDepth}，所有后代加同一增量）
     * @param excludeId  被移动节点自身的 id（不参与批量更新）
     * @return 受影响行数（即「被一并移动的后代数」）
     */
    int moveSubtree(
            long tenantId, TaskPath oldPrefix, TaskPath newPrefix, int depthDelta, long excludeId);

    /**
     * 按标识查询，并施加可见性过滤。
     *
     * <p>写操作也复用它：这样「可见性 → 项目可写 → 项目角色 → 状态机」的判定顺序
     * 天然成立，不会出现「先判角色后判可见性」而泄露存在性的问题。
     *
     * @param tenantId   租户标识
     * @param taskId     任务标识
     * @param visibility 可见性条件，不可为空
     * @return 任务，不存在或不在可见范围内时为空
     */
    Optional<Task> findByIdVisible(long tenantId, long taskId, TaskVisibility visibility);

    /**
     * 按可见性 + 条件分页查询（默认 {@code updated_at DESC}）。
     *
     * <p>返回的 {@link PageSlice#total()} 必须与<strong>同一组条件</strong>的计数一致，
     * 否则分页的 {@code total} 与实际条目数会不一致。
     *
     * <p><strong>★ 计数与列表各自新建 wrapper</strong>（M05 的 O-26 教训）：
     * {@code selectCountByQuery} 会临时改写查询列，但<strong>保留 ORDER BY</strong>——
     * PostgreSQL 拒绝 {@code SELECT COUNT(*) ... ORDER BY}。复用带排序的 wrapper
     * 会让列表接口直接 500。
     *
     * @param tenantId   租户标识
     * @param query      查询条件（含分页），不可为空
     * @param visibility 可见性条件，不可为空
     * @return 任务分页
     */
    PageSlice<Task> listVisible(long tenantId, TaskQuery query, TaskVisibility visibility);

    /**
     * 子树（按物化路径前缀）。
     *
     * @param tenantId    租户标识
     * @param pathPrefix  子树前缀（<strong>必须带尾斜杠</strong>，形如 {@code '/12/45/'}）
     * @param includeSelf 是否包含自身（{@code false} 时只返回后代）
     * @return 子树成员（按 {@code path} 升序，保证父子相邻）
     */
    List<Task> findSubtree(long tenantId, String pathPrefix, boolean includeSelf);

    /**
     * 直接子任务。
     *
     * @param tenantId 租户标识
     * @param parentId 父任务标识
     * @return 子任务列表
     */
    List<Task> findChildren(long tenantId, long parentId);

    /**
     * 直接子任务计数。
     *
     * <p>刻意<strong>不</strong>在任务表上放 {@code child_count} 冗余列：
     * 派生计数会与真实数据漂移，且需要跨聚合事务更新。
     *
     * <p><strong>计数不得复用带 ORDER BY 的 wrapper</strong>（M05 的 O-26）。
     *
     * @param tenantId 租户标识
     * @param parentId 父任务标识
     * @return 子任务数
     */
    int countChildren(long tenantId, long parentId);

    /**
     * 子树高度（自己到最远后代的边数；没有后代为 0）。
     *
     * <p>供 {@code TaskHierarchyPolicy.checkMove} 的「移动后子树最深层是否超限」
     * 判定使用。只检查被移动节点本身的深度<strong>不够</strong>：它的后代会被一并下移，
     * 可能出现「自己没超但最深的后代超了」——而手工测试通常只建一层，看不出来。
     *
     * @param tenantId 租户标识
     * @param rootPath 子树根路径（必须带尾斜杠）
     * @return 子树高度
     */
    int subtreeHeight(long tenantId, TaskPath rootPath);

    /**
     * 编码是否已存在（<strong>同项目内</strong>）。
     *
     * <p>应用层的检查只为给出可读的冲突信息；<strong>真正的唯一性由库层
     * {@code uk_task_code} 保证</strong>——并发创建时「先查后插」会漏。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @param code      任务编码
     * @return 已存在返回 {@code true}
     */
    boolean existsByProjectAndCode(long tenantId, long projectId, String code);

    /**
     * 某项目内某状态的任务数。
     *
     * <p><strong>★ 本方法只建一个不带 ORDER BY 的 wrapper</strong>（M05 的 O-26 教训）：
     * 计数查询加上 {@code ORDER BY} 会被 PostgreSQL 拒绝。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @param status    状态；{@code null} 表示不限
     * @return 任务数
     */
    long countByProject(long tenantId, long projectId, TaskStatus status);

    /** 项目概览统计，查询在数据库侧完成且不受分页影响。 */
    TaskOverviewRows overviewByProject(long tenantId, long projectId);

    /** 项目概览统计的数据库投影。 */
    record TaskOverviewRows(long total, long completed, long overdue, List<AssigneeOverviewRow> assignees) {}

    /** 负责人聚合行。 */
    record AssigneeOverviewRow(Long employeeId, long total, long completed, long overdue) {}

    // ── 跨模块（api 包用，**不做可见性过滤**）────────────────────────────

    /**
     * 按标识查询（<strong>不做可见性过滤</strong>）。
     *
     * <p>供 {@code com.nexora.task.api} 的调用方（M09 / M13）使用：
     * 「这个任务属于哪个项目」是<strong>内部调用</strong>，不是用户请求。
     * 可见性是入口（HTTP 层）的职责，不是 Facade 的职责。
     *
     * @param tenantId 租户标识
     * @param taskId   任务标识
     * @return 任务，不存在时为空
     */
    Optional<Task> findById(long tenantId, long taskId);

    /**
     * 批量按标识查询（<strong>不做可见性过滤</strong>，避免调用方 N+1）。
     *
     * @param tenantId 租户标识
     * @param taskIds  任务标识集合，不可为空
     * @return 任务列表（顺序不保证，缺失的标识被忽略）
     */
    List<Task> findAllByIds(long tenantId, Collection<Long> taskIds);
}

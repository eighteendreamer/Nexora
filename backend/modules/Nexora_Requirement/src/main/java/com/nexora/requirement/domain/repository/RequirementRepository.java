package com.nexora.requirement.domain.repository;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.requirement.domain.model.Requirement;
import com.nexora.requirement.domain.model.RequirementPath;
import com.nexora.requirement.domain.model.RequirementQuery;
import com.nexora.requirement.domain.model.RequirementStatus;
import com.nexora.requirement.domain.model.RequirementVisibility;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 需求仓储。
 *
 * <p><strong>所有方法显式带 {@code tenantId}</strong>，不提供「不带租户查全部」的重载——
 * 否则调用方很容易写出跨租户查询，而这类越权<strong>不会报错</strong>，
 * 只会静默读到别人的数据。这与 M04 / M05 / M06 的约定一致。
 *
 * <p><strong>列表查询额外强制 {@link RequirementVisibility}</strong>：可见性是需求查询的
 * <strong>必经条件</strong>，把它做成参数而不是「可选条件」，可以让「忘了带可见性」
 * 在编译期就失败。同理，本接口<strong>不提供不带可见性的 {@code findById}</strong>——
 * 只有 {@link #findByIdVisible}（与 M06 的规则 2 一致）。
 *
 * <p><strong>可见性过滤必须在 SQL 里完成</strong>（规则 1）：禁止「先查全量再在 Java 里
 * {@code if (!visible)}」——那会让分页的 {@code total} 与条目数不一致、
 * 在两次调用之间产生「项目被转走」的窗口，而且极易漏写。
 *
 * <p><strong>刻意不提供的方法</strong>：
 * <ul>
 *   <li>{@code delete(...)}：本模块<strong>不提供物理删除</strong>（决策 D27），
 *       只提供 {@code CANCELLED}。清理只能通过取消 + 未来的人工数据治理。</li>
 *   <li>{@code findAll()}：任何「查全部需求」的方法都不该存在。</li>
 * </ul>
 */
public interface RequirementRepository {

    /**
     * 插入需求（<strong>两步</strong>：先插入拿 id，再回填 {@code path}，决策 D53）。
     *
     * <p>实现必须：① 以 {@code path = '/0/'} 占位插入并 {@code RETURNING id}；
     * ② 在同一事务内回填真实路径（根为 {@code /id/}，子为父路径 + id + {@code /}）；
     * ③ 返回<strong>回填后</strong>的聚合（调用方需要 id 与真实路径）。
     *
     * <p><strong>为什么返回 {@code Requirement} 而不是 {@code void}</strong>：
     * 聚合是不可变 record，id 由数据库序列生成，若 {@code insert} 不返回，
     * 调用方就拿不到新需求的 id 与 {@code path}，创建接口无法返回结果。
     * 回填后的聚合通过 {@code Requirement.withPersistedIdentity} 重新执行全部不变式校验。
     *
     * @param requirement 需求（{@code id} 为空、{@code path} 为占位值）
     * @return 回填了 id 与 path 的需求
     */
    Requirement insert(Requirement requirement);

    /**
     * 乐观锁更新。
     *
     * <p>SQL 形如 {@code UPDATE ... SET version = version + 1 WHERE id = ? AND tenant_id = ?
     * AND version = ?}。<strong>版本递增由库层完成</strong>，聚合携带的 {@code version}
     * 是加载时的值——若在 Java 里先递增，事务回滚后内存与库就不一致了。
     *
     * @param requirement     需求（携带新状态）
     * @param expectedVersion 期望版本（加载时读到的值）
     * @return 更新成功返回 {@code true}；版本不匹配返回 {@code false}
     *         （调用方映射为 {@code REQUIREMENT_CONCURRENT_MODIFICATION}）
     */
    boolean update(Requirement requirement, long expectedVersion);

    /**
     * 批量前缀替换（移动需求时更新全部后代）。
     *
     * <p>实现必须带<strong>尾斜杠</strong>：{@code WHERE path LIKE :oldPrefix || '%'}，
     * 其中前缀形如 {@code '/12/45/'}。不带尾斜杠（{@code '/12/45%'}）会误伤
     * {@code '/12/450/'} 的子树——<strong>把无关需求的 path 改坏</strong>，
     * 而这类损坏<strong>不报错</strong>，只在后续查询时表现为「某些需求从树里消失了」。
     *
     * <p>实现必须<strong>同时递增 {@code version}</strong>：这是批量写，
     * 若不递增，一个并发的「改这个子需求标题」请求会带着旧的 {@code version} 更新成功
     * （<strong>乐观锁失效</strong>）。
     *
     * <p>实现必须<strong>排除被移动的节点自己</strong>（{@code id <> :excludeId}）——
     * 它的 {@code parentId} 与 {@code path} 由 {@code RequirementRepository.update} 单独更新。
     *
     * <p><strong>不要用 {@code replace(path, oldPrefix, newPrefix)}</strong>：
     * {@code replace} 会替换<strong>所有</strong>出现，而前缀拼接是精确的。
     *
     * @param tenantId   租户标识
     * @param oldPrefix  旧前缀（带尾斜杠，由 {@code RequirementPath.subtreePrefix()} 给出）
     * @param newPrefix  新前缀（带尾斜杠）
     * @param depthDelta 深度增量（{@code newDepth - oldDepth}，所有后代加同一增量）
     * @param excludeId  被移动节点自身的 id（不参与批量更新）
     * @return 受影响行数（即「被一并移动的后代数」，用于让批量副作用可见）
     */
    int updatePathPrefix(
            long tenantId, String oldPrefix, String newPrefix, int depthDelta, long excludeId);

    /**
     * 批量改状态（级联取消时使用）。
     *
     * <p>只更新处于 {@code from} 状态的行——这是<strong>幂等且安全</strong>的：
     * 并发下已被别人改成终态的行不会被覆盖。
     *
     * @param tenantId 租户标识
     * @param ids      目标 id 集合，不可为空
     * @param from     期望的当前状态
     * @param to       目标状态
     * @param at       状态时间戳（{@code cancelledAt}）
     * @return 受影响行数
     */
    int updateStatusBatch(
            long tenantId, Collection<Long> ids, RequirementStatus from, RequirementStatus to,
            Instant at);

    /**
     * 按标识查询，并施加可见性过滤。
     *
     * <p>写操作也复用它：这样「可见性 → 项目可写 → 项目角色 → 状态」的判定顺序天然成立，
     * 不会出现「先判角色后判可见性」而泄露存在性的问题。
     *
     * @param tenantId   租户标识
     * @param id         需求标识
     * @param visibility 可见性条件，不可为空
     * @return 需求，不存在或不在可见范围内时为空
     */
    Optional<Requirement> findByIdVisible(long tenantId, long id, RequirementVisibility visibility);

    /**
     * 按可见性 + 条件分页查询（默认 {@code updated_at DESC}）。
     *
     * <p>返回的 {@link PageSlice#total()} 必须与<strong>同一组条件</strong>的计数一致，
     * 否则分页的 {@code total} 与实际条目数会不一致。
     *
     * @param tenantId   租户标识
     * @param query      查询条件（含分页），不可为空
     * @param visibility 可见性条件，不可为空
     * @return 需求分页
     */
    PageSlice<Requirement> listVisible(
            long tenantId, RequirementQuery query, RequirementVisibility visibility);

    /**
     * 子树（按物化路径前缀）。
     *
     * @param tenantId    租户标识
     * @param pathPrefix  子树前缀（<strong>必须带尾斜杠</strong>，形如 {@code '/12/45/'}）
     * @param includeSelf 是否包含自身（{@code false} 时只返回后代）
     * @return 子树成员（按 {@code path} 升序，保证父子相邻）
     */
    List<Requirement> findSubtree(long tenantId, String pathPrefix, boolean includeSelf);

    /**
     * 直接子需求。
     *
     * @param tenantId 租户标识
     * @param parentId 父需求标识
     * @return 子需求列表
     */
    List<Requirement> findChildren(long tenantId, long parentId);

    /**
     * 直接子需求计数（用于上限校验）。
     *
     * <p>刻意<strong>不</strong>在需求表上放 {@code child_count} 冗余列：
     * 派生计数会与真实数据漂移，且需要跨聚合事务更新（{@code 03-database-design.md} §3.2）。
     *
     * @param tenantId 租户标识
     * @param parentId 父需求标识
     * @return 子需求数
     */
    int countChildren(long tenantId, long parentId);

    /**
     * 按父需求批量统计直接子需求数（单次 {@code GROUP BY parent_id}，消除列表页 N+1）。
     *
     * @param tenantId  租户标识
     * @param parentIds 父需求标识集合，为空时返回空映射
     * @return 父需求标识 → 直接子需求数
     */
    Map<Long, Integer> countChildrenByParents(long tenantId, Collection<Long> parentIds);

    /**
     * 未终态的直接子需求（完成父需求前的校验用）。
     *
     * @param tenantId 租户标识
     * @param parentId 父需求标识
     * @return 状态既不是 {@code DONE} 也不是 {@code CANCELLED} 的子需求
     */
    List<Requirement> findNotDoneChildren(long tenantId, long parentId);

    /**
     * 子树高度（自己到最远后代的边数；没有后代为 0）。
     *
     * <p>供 {@code RequirementHierarchyPolicy.checkMove} 的「移动后子树最深层是否超限」
     * 判定使用。只检查被移动节点本身的深度<strong>不够</strong>：它的后代会被一并下移，
     * 可能出现「自己没超但最深的后代超了」——而手工测试通常只建一层，看不出来。
     *
     * @param tenantId 租户标识
     * @param rootPath 子树根路径（必须带尾斜杠）
     * @return 子树高度
     */
    int subtreeHeight(long tenantId, RequirementPath rootPath);

    /**
     * 编码是否已存在。
     *
     * <p>应用层的检查只为给出可读的冲突信息；<strong>真正的唯一性由库层
     * {@code uk_requirement_code} 保证</strong>——并发创建时「先查后插」会漏。
     *
     * @param tenantId 租户标识
     * @param code     需求编码
     * @return 已存在返回 {@code true}
     */
    boolean existsByCode(long tenantId, String code);

    // ── 跨模块（api 包用，**不做可见性过滤**）────────────────────────────

    /**
     * 按标识查询（<strong>不做可见性过滤</strong>）。
     *
     * <p>供 {@code com.nexora.requirement.api} 的调用方（M08 / M09）使用：
     * 「这个任务属于哪条需求」是<strong>内部调用</strong>，不是用户请求——
     * 调用方可能没有需求权限，且事件处理等场景没有当前用户。
     * 可见性是入口（HTTP 层）的职责，不是 Facade 的职责（与 M06 同一原则）。
     *
     * @param tenantId 租户标识
     * @param id       需求标识
     * @return 需求，不存在时为空
     */
    Optional<Requirement> findById(long tenantId, long id);

    /**
     * 批量按标识查询（<strong>不做可见性过滤</strong>，避免调用方 N+1）。
     *
     * @param tenantId 租户标识
     * @param ids      需求标识集合，不可为空
     * @return 需求列表（顺序不保证，缺失的标识被忽略）
     */
    List<Requirement> findAllByIds(long tenantId, Collection<Long> ids);
}

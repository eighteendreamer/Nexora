package com.nexora.testcase.domain.repository;

import com.nexora.testcase.domain.model.SuitePath;
import com.nexora.testcase.domain.model.TestSuite;
import java.util.List;
import java.util.Optional;

/**
 * 测试套件仓储（树结构）。
 *
 * <p><strong>所有方法显式带 {@code tenantId}</strong>：不提供「不带租户查全部」的重载——
 * 否则调用方很容易写出跨租户查询，而这类越权<strong>不会报错</strong>，
 * 只会静默读到别人的数据。
 *
 * <p><strong>树的操作只有两条批量路径</strong>：
 * {@link #findSubtree}（读）与 {@link #updatePathPrefix}（写）。
 * 除此之外的一切都按<strong>单行</strong>处理——这与「每个套件是独立聚合」
 * （{@code 02-domain-model.md} §5）一致。
 *
 * <p><strong>刻意不提供的方法</strong>：
 * <ul>
 *   <li>{@code deleteSubtree(...)}：删除套件是<strong>两步走</strong>
 *       （先把用例退回未分组，再删套件），见 {@link #deleteById} 的说明——
 *       把它藏进一个「看起来很省事」的批量方法里，会让
 *       {@code deletion-impact} 的预览与实际删除<strong>走两条不同的代码路径</strong>。</li>
 *   <li>{@code findAll()}：任何「查全部套件」的方法都不该存在。</li>
 * </ul>
 */
public interface TestSuiteRepository {

    /**
     * 插入套件（<strong>两步</strong>：先插入拿 id，再回填 {@code path}）。
     *
     * <p>实现必须：① 以 {@code path = '/0/'} 占位插入并 {@code RETURNING id}；
     * ② 在同一事务内回填真实路径（根为 {@code /id/}，子为父路径 + id + {@code /}）；
     * ③ 返回<strong>回填后</strong>的聚合（调用方需要 id 与真实路径）。
     *
     * <p><strong>为什么必须两步</strong>：物化路径里含自身 id，而 id 由数据库序列生成——
     * 插入前拿不到它。<strong>不能改用「先查 max(id) + 1」</strong>（并发下会重复）。
     *
     * @param suite 套件（{@code id} 为空、{@code path} 为占位值）
     * @return 回填了 id 与 path 的套件
     */
    TestSuite insert(TestSuite suite);

    /**
     * 按乐观锁更新<strong>单行</strong>。
     *
     * <p>⚠️ 与 {@code TestCaseRepository.updateWithVersion} 同一纪律：
     * 新版本 = {@code suite.version() + 1}，<strong>递增只能有一处定义</strong>；
     * 且必须校验 {@code id} 非空（{@code eq(null)} 会被静默忽略）。
     *
     * @param suite 套件（其 {@code version} 是期望的旧版本）
     * @return 更新后的套件；版本不匹配时为空
     */
    Optional<TestSuite> updateWithVersion(TestSuite suite);

    /**
     * 批量前缀替换（<strong>移动套件时更新全部后代</strong>）。
     *
     * <p>实现必须带<strong>尾斜杠</strong>：{@code WHERE path LIKE :oldPrefix || '%'}，
     * 其中前缀形如 {@code '/12/45/'}。不带尾斜杠（{@code '/12/45%'}）会误伤
     * {@code '/12/450/'} 的子树——<strong>把无关套件的 path 改坏</strong>，
     * 而这类损坏<strong>不报错</strong>，只在后续查询时表现为「某些套件从树里消失了」。
     *
     * <p>实现必须<strong>同时递增 {@code version}</strong>：这是批量写，
     * 若不递增，一个并发的「改这个子套件名称」请求会带着旧的 {@code version}
     * 更新成功（<strong>乐观锁失效</strong>）。
     *
     * <p>实现必须<strong>排除被移动的节点自己</strong>（{@code id <> :excludeId}）——
     * 它的 {@code parent_id} 与 {@code path} 由 {@link #updateWithVersion} 单独更新。
     *
     * <p><strong>不要用 {@code replace(path, oldPrefix, newPrefix)}</strong>：
     * {@code replace} 会替换<strong>所有</strong>出现，而前缀拼接是精确的。
     *
     * @param tenantId   租户标识
     * @param oldPrefix  旧前缀（带尾斜杠，由 {@code SuitePath.descendantPrefix()} 给出）
     * @param newPrefix  新前缀（带尾斜杠）
     * @param depthDelta 深度增量（{@code newDepth - oldDepth}，所有后代加同一增量）
     * @param excludeId  被移动节点自身的 id（不参与批量更新）
     * @return 受影响行数（即「被一并移动的后代数」，用于让批量副作用可见）
     */
    int updatePathPrefix(
            long tenantId, String oldPrefix, String newPrefix, int depthDelta, long excludeId);

    /**
     * 按标识查（带租户过滤）。
     *
     * @param tenantId 租户标识
     * @param id       套件标识
     * @return 套件，不存在时为空
     */
    Optional<TestSuite> findById(long tenantId, long id);

    /**
     * 子树（按物化路径前缀）。
     *
     * @param tenantId    租户标识
     * @param pathPrefix  子树前缀（<strong>必须带尾斜杠</strong>，形如 {@code '/12/45/'}）
     * @param includeSelf 是否包含自身（{@code false} 时只返回后代）
     * @return 子树成员（按 {@code path} 升序，保证父子相邻）
     */
    List<TestSuite> findSubtree(long tenantId, String pathPrefix, boolean includeSelf);

    /**
     * 直接子套件（按 {@code sort_order} 升序）。
     *
     * @param tenantId 租户标识
     * @param parentId 父套件标识
     * @return 子套件列表
     */
    List<TestSuite> findChildren(long tenantId, long parentId);

    /**
     * 列出某测试项目下的全部套件（树的原始数据，由应用层组装成树）。
     *
     * <p><strong>返回平铺列表而不是树对象</strong>：树是<strong>视图</strong>，
     * 组装规则（如何排序、如何截断）属于应用层；仓储只负责取数。
     *
     * @param tenantId      租户标识
     * @param testProjectId 测试项目标识
     * @return 全部套件（按 {@code path} 升序）
     */
    List<TestSuite> listByTestProject(long tenantId, long testProjectId);

    /**
     * 子树高度（自己到最远后代的边数；没有后代为 0）。
     *
     * <p>供 {@code TestSuiteHierarchyPolicy.checkMove} 的
     * 「移动后子树最深层是否超限」判定使用。只检查被移动节点本身的深度
     * <strong>不够</strong>：它的后代会被一并下移，可能出现
     * 「自己没超但最深的后代超了」——而手工测试通常只建一层，看不出来。
     *
     * @param tenantId 租户标识
     * @param rootPath 子树根路径（必须带尾斜杠）
     * @return 子树高度
     */
    int subtreeHeight(long tenantId, SuitePath rootPath);

    /**
     * 子树**节点数，含子树根自己**。
     *
     * <p>供 {@code TestSuiteHierarchyPolicy.checkMove} 的「子树规模上限」判定使用
     * （{@code 09-test-plan} 用例 45）：移动要批量重写整棵子树的 {@code path} / {@code depth}，
     * 上万节点时那条 UPDATE 会长时间持锁（{@code 03-database-design.md} §11.1）。
     *
     * <p>⚠️ <strong>口径是「含自己」</strong> —— 与 {@link #subtreeHeight} 不同
     * （那个是「自己到最远后代的边数」，无后代为 0）。两者答的是不同问题：
     * 高度回答「会不会超树深」，节点数回答「这条 UPDATE 要改多少行」。
     *
     * @param tenantId 租户标识
     * @param rootPath 子树根路径（必须带尾斜杠）
     * @return 子树节点数（至少 1 —— 根自己）
     */
    int subtreeSize(long tenantId, SuitePath rootPath);

    /**
     * 同级最大 {@code sort_order}（同级为空时返回 0）。
     *
     * <p>供「新套件的排序值 = 同级最大 + 10」使用
     * （{@code TestSuite.nextSortOrder}）。
     *
     * @param tenantId 租户标识
     * @param parentId 父套件标识；{@code null} 表示根层级
     * @return 最大排序值
     */
    int maxSortOrder(long tenantId, Long parentId);

    /**
     * 同级（同一父下）是否已存在同名套件（<strong>排除自身</strong>）。
     *
     * <p>供 {@code TestSuiteHierarchyPolicy} 的第 ⑥ 项校验使用。
     * 库层有 {@code uk_test_suite_root_name}（根层级）与
     * {@code uk_test_suite_sibling_name}（非根）兜底，但库层拒绝会变成
     * 「数据库约束违反」的 500，而不是可读的 409。
     *
     * @param tenantId  租户标识
     * @param parentId  父套件标识；{@code null} 表示根层级
     * @param name      名称
     * @param excludeId 要排除的套件标识（重命名时传自身；新建时传 {@code null}）
     * @return 存在返回 {@code true}
     */
    boolean existsSiblingName(long tenantId, Long parentId, String name, Long excludeId);

    /**
     * 某套件（含子树）下的用例数（<strong>删除套件前的确认提示需要它</strong>）。
     *
     * <p>⚠️ <strong>它与 {@link #deleteById} 必须使用同一套「子树」定义</strong>
     * （都是带尾斜杠的前缀匹配）。两者若用了不同的定义，
     * 用户会看到「将删除 5 个用例」而实际删了 7 个——
     * 而这是<strong>不可逆操作</strong>（{@code 01-module-design.md} §9 的判据：
     * 降级的底线是「不可逆操作不能在没有完整信息时执行」）。
     *
     * @param tenantId 租户标识
     * @param suiteId  套件标识
     * @return 用例数（含子套件下的）
     */
    long countCasesInSubtree(long tenantId, long suiteId);

    /**
     * 删除单个套件行（<strong>不含子树</strong>）。
     *
     * <p>⚠️ <strong>删除套件是「两步走」，顺序不能反</strong>
     * （{@code 03-database-design.md} §3.3，已在真实 PG 18 实测）：
     * <ol>
     *   <li>先调 {@code TestCaseRepository.detachFromSuite} 把该套件下的用例
     *       退回「未分组」（{@code test_suite_id = NULL}）；</li>
     *   <li>再删套件行。</li>
     * </ol>
     * 顺序颠倒会被 {@code fk_test_case_suite} 挡住——<strong>那是好的</strong>
     * （数据不会坏），但报出来的是外键错误而不是可读提示。
     *
     * <p><strong>为什么不写 {@code ON DELETE SET NULL}</strong>：外键写
     * {@code SET NULL} 会把 {@code (test_suite_id, test_project_id)} 这个
     * <strong>复合外键</strong>的一半置空——而 PostgreSQL 的
     * {@code MATCH SIMPLE} 语义下这会<strong>绕过另一半的约束</strong>，
     * 于是「用例属于另一个测试项目的套件」这类脏数据可以静默产生。
     * 用两步走的代价是「调用方要记得顺序」，收益是<strong>约束保持有效</strong>。
     *
     * <p>⚠️ <strong>本方法不删子树</strong>。删除「套件及其子树」由应用层
     * 递归调用本方法（或按 {@code path} 批量删除），
     * 且<strong>必须先算完 {@code deletion-impact}</strong>。
     *
     * @param tenantId 租户标识
     * @param id       套件标识
     * @return 删除的行数（0 表示不存在或不属于该租户）
     */
    int deleteById(long tenantId, long id);
}

package com.nexora.testcase.domain.repository;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 用例 ↔ 项目标签 的关联仓储（<strong>多对多中间表</strong>）。
 *
 * <p>依据 {@code 02-domain-model.md} §9.2。
 *
 * <p><strong>三条规则</strong>（照抄 M08 的 {@code TaskLabelRepository}）：
 * <ol>
 *   <li><strong>整体替换</strong>（{@link #replaceAll}，传完整 {@code labelIds} 列表）</li>
 *   <li><strong>写时校验</strong>：每个 {@code labelId} 必须<strong>属于用例的项目</strong>
 *       （经 M06 的 {@code ProjectQueryFacade.labelsOf}）——
 *       这一步<strong>不在本仓储里做</strong>（它是跨模块调用），
 *       由命令服务在调用 {@link #replaceAll} 之前完成</li>
 *   <li><strong>数量上限 20</strong>（在聚合 / 命令服务层校验）</li>
 * </ol>
 *
 * <p><strong>只存 {@code labelId}，不存 {@code code}</strong>（§9.3）：
 * {@code code} 会变（M06 允许改标签的 {@code code}），
 * 存 {@code code} 会在改 code 之后产生<strong>静默的悬空引用</strong>。
 * 展示时用 {@code labelId} 去 M06 解析。
 *
 * <p>⚠️ <strong>代价如实登记</strong>：标签被<strong>删除</strong>后，
 * {@code test_case_tag} 里的行<strong>会悬空</strong>。
 * 处置：运维巡检（{@link #findOrphanLabelIds}）+ 界面降级显示
 * （引用不存在时显示「标签已删除」）。M09 <strong>不订阅</strong>
 * {@code ProjectLabelChangedEvent}，因此这是唯一的防线——
 * 而它是<strong>够的</strong>，因为悬空引用<strong>不影响用例本身的可读性</strong>。
 */
public interface TestCaseTagRepository {

    /**
     * 整体替换某用例的标签集合（<strong>唯一写方法</strong>）。
     *
     * <p>实现必须：① 删除该用例的全部旧关联行；② 按 {@code labelIds} 插入新行；
     * ③ 两步在<strong>同一事务内</strong>完成。
     *
     * <p>⚠️ <strong>空集合必须执行 DELETE 而不是直接返回</strong>——
     * 「把标签全部清空」是一个合法请求，若实现把空集合当成「没有变化」跳过，
     * 用户会发现<strong>标签删不掉且不报错</strong>。
     *
     * <p>⚠️ <strong>调用方必须先去重</strong>：{@code (test_case_id, label_id)}
     * 是复合主键，重复的 {@code labelId} 会让 INSERT 报主键冲突
     * （而用户看到的会是「保存失败」这种没有信息量的错误）。
     * 去重是「规范化」的一部分，属于应用层；但仓储<strong>不得依赖</strong>
     * 调用方一定做了这件事——建议实现里用 {@code DISTINCT} 或
     * {@code ON CONFLICT DO NOTHING} 兜底。
     *
     * @param tenantId   租户标识
     * @param testCaseId 用例标识
     * @param labelIds   新的标签标识集合（可为空 = 清空）
     * @return 写入的行数
     */
    int replaceAll(long tenantId, long testCaseId, Collection<Long> labelIds);

    /**
     * 列出某用例的标签标识。
     *
     * <p>返回 {@code labelId} 而不是标签对象——标签的定义在 M06，
     * 本模块<strong>不得</strong>缓存它（硬约束 1：模块只通过 Facade 通信）。
     *
     * @param tenantId   租户标识
     * @param testCaseId 用例标识
     * @return 标签标识列表
     */
    List<Long> findLabelIds(long tenantId, long testCaseId);

    /**
     * 批量列出多个用例的标签（<strong>避免列表页 N+1</strong>）。
     *
     * @param tenantId    租户标识
     * @param testCaseIds 用例标识集合，不可为空
     * @return 用例标识 → 标签标识列表
     */
    Map<Long, List<Long>> findLabelIdsByTestCases(
            long tenantId, Collection<Long> testCaseIds);

    /**
     * 反查某标签下有哪些用例（供 M06 删除标签前的影响预览使用）。
     *
     * @param tenantId 租户标识
     * @param labelId  标签标识
     * @return 用例标识列表
     */
    List<Long> findTestCaseIdsByLabel(long tenantId, long labelId);

    /**
     * 删除某用例的全部标签关联（<strong>运维数据治理用</strong>）。
     *
     * <p>⚠️ 正常业务路径<strong>不需要</strong>它——清空标签用
     * {@code replaceAll(tenantId, testCaseId, List.of())}。
     *
     * @param tenantId   租户标识
     * @param testCaseId 用例标识
     * @return 删除的行数
     */
    int deleteByTestCase(long tenantId, long testCaseId);

    /**
     * 孤儿行巡检：找出指向<strong>已不存在的 M06 标签</strong>的关联
     * （{@code 03-database-design.md} §11，照抄 M08 §11.3）。
     *
     * <p>⚠️ <strong>本方法需要跨模块读 M06 的表</strong>——
     * 这与硬约束 1 冲突。因此它<strong>不是常规查询</strong>：
     * 它是<strong>运维巡检</strong>，运行在数据治理脚本里，
     * 而不是在应用请求路径上。实现应放在
     * {@code adapter/output/persistence} 的一个专门的
     * {@code TagOrphanInspector} 里，并在 Javadoc 里写明这一点。
     *
     * @param tenantId 租户标识
     * @param limit    最多返回多少条
     * @return 孤儿关联的标签标识（去重）
     */
    List<Long> findOrphanLabelIds(long tenantId, int limit);
}

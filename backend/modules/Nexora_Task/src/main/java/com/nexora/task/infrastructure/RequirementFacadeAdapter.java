package com.nexora.task.infrastructure;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.Degradation;
import com.nexora.core.common.response.DegradationCollector;
import com.nexora.requirement.api.RequirementQueryFacade;
import com.nexora.requirement.api.RequirementSnapshot;
import com.nexora.task.api.TaskApiErrorCode;
import com.nexora.task.domain.TaskErrorCode;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

/**
 * M07 需求门面的适配器：<strong>可选依赖 + 分场景降级</strong>。
 *
 * <p>对应 {@code 04-api-contract.md} §1.7 的降级清单第 5 条与 §8.1。
 *
 * <table border="1">
 *   <caption>写拒绝、读降级</caption>
 *   <tr><th>方法族</th><th>M07 不可用时</th><th>理由</th></tr>
 *   <tr><td>{@code require*}</td>
 *       <td>抛 {@code TASK_API_DEPENDENCY_MISSING}（503）</td>
 *       <td><strong>写需要真实校验</strong>：拿不到「需求是否存在 / 是否可写 / 是否同项目」
 *           就不能建立关联。放行等于把不可校验的关联写进库</td></tr>
 *   <tr><td>{@code findAllByIdsQuietly}</td>
 *       <td>返回空列表 + WARN 日志</td>
 *       <td><strong>读只是显示</strong>：关联需求解析不出来时对应区块为空 + {@code degradations}，
 *           而不是让「需求模块挂了」升级为「任务详情打不开」</td></tr>
 * </table>
 *
 * <p><strong>「不可用」有两种（2026-10-29 补齐第二种）</strong>：
 *
 * <ol>
 *   <li>门面 Bean <strong>缺失</strong>——装配期事实，由 {@link #available()} 判定；</li>
 *   <li>门面存在但<strong>调用抛 {@code DataAccessException}</strong>——运行期事实。</li>
 * </ol>
 *
 * <p>此前只处理第一种：M07 的 {@code RequirementQueryFacadeImpl} 只在
 * {@code IllegalArgumentException} 上做翻译，<strong>不捕获数据访问异常</strong>，
 * 读库失败时把它原样抛给调用方。于是第二种失败会一路冒到全局处理器变成
 * <strong>500</strong>，而契约 §1.7 第 5 条要求<strong>读降级 / 写拒绝</strong>。
 *
 * <p><strong>写路径上 {@code isRequirementWritable} 的失败方向尤其要小心</strong>：
 * 它在 {@code TaskLinkCommandService} 里被塞进 {@code TaskLinkPolicy.RequirementRef}
 * 的「只读」标志位。若失败时返回 {@code false}，{@code requireLinkable} 会报
 * <strong>409「需求只读」</strong>——用户会去找需求负责人解锁，而真相是需求模块挂了。
 *
 * <p><strong>为什么关联需求的「可见性」不在本模块判定</strong>：契约 §8.2 的校验清单里
 * 第 1 条是「需求存在且<strong>可见</strong>」。但 M07 的 {@code RequirementQueryFacade}
 * <strong>不做可见性过滤</strong>（其 Javadoc 明写：可见性是入口的职责）。
 * 因此本模块的「可见」只能通过「门面返回了这条需求」来表达——
 * 拿不到就当作不可见（fail-closed）。这与 M06 的可见性判定是两条独立路径，
 * 因为需求可见性由 M07 自己的规则决定，M08 不该复制它。
 */
@Component("taskRequirementFacadeAdapter")
public class RequirementFacadeAdapter {

    private static final Logger log = LoggerFactory.getLogger(RequirementFacadeAdapter.class);

    /** 降级来源标识。 */
    private static final String DEPENDENCY = "requirement";

    /** 降级影响标识：依赖整体不可用。 */
    private static final String IMPACT_UNAVAILABLE = "DEPENDENCY_UNAVAILABLE";

    /**
     * 降级影响标识：本次读取关联需求失败（运行期）。
     *
     * <p>必须与 {@link #IMPACT_UNAVAILABLE} <strong>不同</strong>：降级收集按
     * {@code dependency + impact} 去重，共用一个值会让「模块整体缺席」与
     * 「这一次查询失败」互相吞并，最终留下哪条取决于调用顺序。
     */
    private static final String IMPACT_REQUIREMENT_READ_FAILED = "REQUIREMENT_READ_FAILED";

    private final ObjectProvider<RequirementQueryFacade> facadeProvider;

    /**
     * 构造适配器。
     *
     * @param facadeProvider M07 需求查询门面（可选依赖）
     */
    public RequirementFacadeAdapter(ObjectProvider<RequirementQueryFacade> facadeProvider) {
        this.facadeProvider = facadeProvider;
    }

    /**
     * 需求模块不可用造成的降级记录（可用时为空列表）。
     *
     * <p>它把<strong>「模块挂了」与「本来就没有关联需求」</strong>分开：
     * 前者进 {@code degradations}，后者什么都不记。
     *
     * @return 降级记录；需求模块可用且本次无调用失败时为空列表
     */
    public List<Degradation> degradations() {
        List<Degradation> declared = available()
                ? List.of()
                : List.of(Degradation.of(
                        DEPENDENCY,
                        IMPACT_UNAVAILABLE,
                        "需求模块当前不可用，任务的关联需求暂时无法解析"));
        // 合并运行期调用失败：门面在但某次读抛了数据访问异常时，读路径降级为空，
        // 只按 Bean 判断会让前端看到空关联区却不知道为什么。
        // ⚠️ 必须按 dependency 过滤：本方法是逐个适配器拼接的，
        //    返回整个请求的记录会让同一条降级出现 N 次（2026-10-28 集成实测）。
        return DegradationCollector.merge(DEPENDENCY, declared);
    }

    /**
     * 需求门面是否可用。
     *
     * @return 可用返回 {@code true}
     */
    public boolean available() {
        return facadeProvider.getIfAvailable() != null;
    }

    /**
     * 断言需求门面可用（写路径的前置）。
     *
     * @throws NexoraException 需求模块不可用（503）
     */
    public void requireAvailable() {
        if (!available()) {
            throw new NexoraException(
                    TaskApiErrorCode.API_DEPENDENCY_MISSING,
                    "需求模块不可用，无法校验关联需求，已拒绝该写操作");
        }
    }

    /**
     * 批量查需求快照（写路径校验用，不可用时抛 503）。
     *
     * <p>一次批量调用而不是逐个：关联需求一屏可能有几十条，
     * 逐个查会让「替换关联」变成 N 次跨模块调用。
     *
     * @param tenantId       租户标识
     * @param requirementIds 需求标识集合（不可为空）
     * @return 需求标识 → 快照
     * @throws NexoraException 需求模块不可用或调用失败（503）／参数非法
     */
    public Map<Long, RequirementSnapshot> requireByIds(
            long tenantId, Collection<Long> requirementIds) {
        requireAvailable();
        List<RequirementSnapshot> snapshots = callStrict(
                "批量读取关联需求", () -> facade().findAllByIds(tenantId, requirementIds));
        return index(snapshots);
    }

    /**
     * 批量查需求快照（读路径用，不可用时返回空映射并记 WARN）。
     *
     * @param tenantId       租户标识
     * @param requirementIds 需求标识集合，可为空
     * @return 需求标识 → 快照；不可用、调用失败或入参为空时为空映射
     */
    public Map<Long, RequirementSnapshot> findAllByIdsQuietly(
            long tenantId, Collection<Long> requirementIds) {
        if (requirementIds == null || requirementIds.isEmpty()) {
            return Map.of();
        }
        RequirementQueryFacade facade = facadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("需求模块不可用，{} 条关联需求无法解析（租户 {}）",
                    requirementIds.size(), tenantId);
            return Map.of();
        }
        try {
            return index(facade.findAllByIds(tenantId, requirementIds));
        } catch (DataAccessException failure) {
            // 读路径降级：关联需求区为空 + 降级记录，不让详情整页 500。
            log.warn("读取关联需求失败，降级为空（租户 {}，{} 条）",
                    tenantId, requirementIds.size(), failure);
            DegradationCollector.record(Degradation.of(
                    DEPENDENCY,
                    IMPACT_REQUIREMENT_READ_FAILED,
                    "需求模块本次读取关联需求失败，关联需求暂时无法解析"));
            return Map.of();
        }
    }

    /** 断言需求存在且属于当前租户，供需求关联汇总入口做可见性前置校验。 */
    public void requireReadable(long tenantId, long requirementId) {
        requireAvailable();
        if (facade().findById(tenantId, requirementId).isEmpty()) {
            throw new NexoraException(TaskErrorCode.TASK_REQUIREMENT_NOT_FOUND, "需求不存在或无权访问：" + requirementId);
        }
    }

    /**
     * 需求是否可写（写路径校验用）。
     *
     * <p>M07 的 {@code isRequirementWritable} 在 M06 不可用时 fail-closed
     * （返回 {@code false}）——因此本方法不会因 M06 抖动而放行只读需求。
     *
     * <p><strong>但「调用失败」不能走 {@code false}</strong>：调用方
     * {@code TaskLinkCommandService} 会把它当成「需求只读」报 409，
     * 用户会去找需求负责人解锁，而真相是需求模块挂了。故失败必须抛 503。
     *
     * @param tenantId      租户标识
     * @param requirementId 需求标识
     * @return 可写返回 {@code true}；不存在或只读返回 {@code false}
     * @throws NexoraException 需求模块不可用或调用失败（503）
     */
    public boolean isRequirementWritable(long tenantId, long requirementId) {
        requireAvailable();
        return callStrict(
                "校验需求可写性", () -> facade().isRequirementWritable(tenantId, requirementId));
    }

    /**
     * 把快照列表收成「标识 → 快照」的映射，顺带滤掉 {@code null}。
     *
     * @param snapshots 快照列表，可为 {@code null}
     * @return 标识 → 快照
     */
    private static Map<Long, RequirementSnapshot> index(List<RequirementSnapshot> snapshots) {
        if (snapshots == null) {
            return Map.of();
        }
        Map<Long, RequirementSnapshot> found = new LinkedHashMap<>();
        for (RequirementSnapshot snapshot : snapshots) {
            if (snapshot != null) {
                found.put(snapshot.id(), snapshot);
            }
        }
        return found;
    }

    /**
     * 写路径调用：只把「门面抛出 {@code DataAccessException}」翻译成 503。
     *
     * <p>收在一处而不是每个 {@code require*} 各写一遍 try/catch——
     * 漏一个就会有一条分支退回 500，而那种漏法在测试里只表现为
     * 「少一条用例」，不会报错。
     *
     * @param action 动作名（进错误信息，便于定位是哪一步失败）
     * @param call   实际调用
     * @param <T>    返回类型
     * @return 调用结果
     * @throws NexoraException 需求模块调用失败（503，保留 cause）
     */
    private <T> T callStrict(String action, Supplier<T> call) {
        try {
            return call.get();
        } catch (DataAccessException failure) {
            throw unavailable(action, failure);
        }
    }

    /**
     * 取门面，缺失时抛「依赖不可用」。
     *
     * @return 需求查询门面
     * @throws NexoraException 需求模块不可用
     */
    private RequirementQueryFacade facade() {
        RequirementQueryFacade facade = facadeProvider.getIfAvailable();
        if (facade == null) {
            throw new NexoraException(
                    TaskApiErrorCode.API_DEPENDENCY_MISSING,
                    "需求模块不可用，无法校验关联需求，已拒绝该写操作");
        }
        return facade;
    }

    /**
     * 构造「需求模块调用失败」异常。
     *
     * @param action 动作名
     * @param cause  根因（必须保留：运维靠它区分「连不上库」与「业务拒绝」）
     * @return 异常（503）
     */
    private static NexoraException unavailable(String action, Throwable cause) {
        return new NexoraException(
                TaskApiErrorCode.API_DEPENDENCY_MISSING,
                "需求模块调用失败（" + action + "），无法校验关联需求，已拒绝该写操作",
                cause);
    }
}

package com.nexora.task.infrastructure;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.Degradation;
import com.nexora.requirement.api.RequirementQueryFacade;
import com.nexora.requirement.api.RequirementSnapshot;
import com.nexora.task.api.TaskApiErrorCode;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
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
     * @return 降级记录；需求模块可用时为空列表
     */
    public List<Degradation> degradations() {
        if (available()) {
            return List.of();
        }
        return List.of(Degradation.of(
                DEPENDENCY,
                IMPACT_UNAVAILABLE,
                "需求模块当前不可用，任务的关联需求暂时无法解析"));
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
     * @throws NexoraException 需求模块不可用（503）／参数非法
     */
    public Map<Long, RequirementSnapshot> requireByIds(
            long tenantId, Collection<Long> requirementIds) {
        requireAvailable();
        Map<Long, RequirementSnapshot> found = new LinkedHashMap<>();
        for (RequirementSnapshot snapshot :
                facade().findAllByIds(tenantId, requirementIds)) {
            if (snapshot != null) {
                found.put(snapshot.id(), snapshot);
            }
        }
        return found;
    }

    /**
     * 批量查需求快照（读路径用，不可用时返回空映射并记 WARN）。
     *
     * @param tenantId       租户标识
     * @param requirementIds 需求标识集合，可为空
     * @return 需求标识 → 快照；不可用或入参为空时为空映射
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
        Map<Long, RequirementSnapshot> found = new LinkedHashMap<>();
        for (RequirementSnapshot snapshot : facade.findAllByIds(tenantId, requirementIds)) {
            if (snapshot != null) {
                found.put(snapshot.id(), snapshot);
            }
        }
        return found;
    }

    /**
     * 需求是否可写（写路径校验用）。
     *
     * <p>M07 的 {@code isRequirementWritable} 在 M06 不可用时 fail-closed
     * （返回 {@code false}）——因此本方法不会因 M06 抖动而放行只读需求。
     *
     * @param tenantId      租户标识
     * @param requirementId 需求标识
     * @return 可写返回 {@code true}；不可用、不存在或只读返回 {@code false}
     * @throws NexoraException 需求模块不可用（503）
     */
    public boolean isRequirementWritable(long tenantId, long requirementId) {
        requireAvailable();
        return facade().isRequirementWritable(tenantId, requirementId);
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
}

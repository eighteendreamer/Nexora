package com.nexora.testcase.infrastructure;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.Degradation;
import com.nexora.requirement.api.RequirementQueryFacade;
import com.nexora.requirement.api.RequirementSnapshot;
import com.nexora.testcase.api.TestCaseApiErrorCode;
import com.nexora.testcase.domain.TestCaseErrorCode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * M07 需求门面的适配器：<strong>可选依赖 + 分场景降级</strong>。
 *
 * <p><strong>本类是 M09 最重要的跨模块纪律的落点</strong>
 * （{@code 01-module-design.md} §4.5 决策 D5）：M09 是<strong>唯一反向写入
 * M07 关联</strong>的模块，写 {@code test_case.requirement_id} 之前
 * <strong>必须</strong>调 {@code isRequirementWritable}。
 *
 * <p><strong>为什么不能省（三条，逐条对应一个真实故障形态）</strong>：
 *
 * <table border="1">
 *   <caption>省略校验的后果</caption>
 *   <tr><th>若省略</th><th>后果</th></tr>
 *   <tr><td>不校验可写性</td>
 *       <td>往<strong>已归档项目下的只读需求</strong>挂用例——<strong>不会报错</strong>，
 *           数据写进去了，而那个需求在 M07 的界面上是不可改的。
 *           两个模块对「这条需求能不能关联新东西」有<strong>两套答案</strong></td></tr>
 *   <tr><td>不校验同项目</td>
 *       <td>一条 A 项目的用例关联到 B 项目的需求。界面上「关联需求」显示的是
 *           一个<strong>别的项目里</strong>的需求，而覆盖率报表会把两个项目的数据混在一起</td></tr>
 *   <tr><td>不处理「依赖不可用」</td>
 *       <td>{@code isRequirementWritable} <strong>在 M06 不可用时返回 {@code false}
 *           （fail-closed）</strong>。若把 {@code false} 当成「需求不存在」而返回 404，
 *           会把「依赖暂时不可用」误报成「你的需求没了」</td></tr>
 * </table>
 *
 * <p>⚠️ <strong>「可写」与「同项目」是两个独立判断，不得合并</strong>
 * （{@code 02-domain-model.md} §9.1.2）：
 * {@code isRequirementWritable} <strong>完全不看项目</strong>——一条在
 * <strong>别的项目</strong>里状态健康的 {@code ACTIVE} 需求，它会返回 {@code true}。
 * 合并后用户会看到「目标不可写」而真实原因是「跨项目」（O-41 的形态）。
 * 因此本类<strong>两个判断各抛各的错误码</strong>。
 *
 * <p>⚠️ <strong>也不得用快照的 {@code status} 自己判「是不是终态」</strong>：
 * {@code RequirementSnapshot.status} 是 {@code String} 且调用方必须处理未知值，
 * 而 {@code isRequirementWritable} 的 fail-closed 语义
 * （<strong>依赖不可用时返回 {@code false}</strong>）是快照的 {@code status}
 * 字段表达不了的。自己判等于在 M09 里<strong>重新实现「需求可写」的规则</strong>
 * （违反硬约束 ②）。
 */
@Component("testCaseRequirementFacadeAdapter")
public class RequirementFacadeAdapter {

    private static final Logger log =
            LoggerFactory.getLogger(RequirementFacadeAdapter.class);

    /** 降级来源标识。 */
    private static final String DEPENDENCY = "requirement";

    /** 降级影响标识：依赖整体不可用。 */
    private static final String IMPACT_UNAVAILABLE = "DEPENDENCY_UNAVAILABLE";

    private final ObjectProvider<RequirementQueryFacade> facadeProvider;

    /**
     * 构造适配器。
     *
     * @param facadeProvider M07 需求门面（可选依赖）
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
                "需求模块当前不可用，用例关联的需求标题暂时无法解析"));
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
            throw unavailable();
        }
    }

    /**
     * 查需求快照（读路径用，不可用时返回空并记 WARN）。
     *
     * <p><strong>读路径可以降级</strong>：需求标题解析不出来时详情页显示
     * 「需求 #456」而不是让「需求模块挂了」升级为「用例详情打不开」。
     *
     * @param tenantId      租户标识
     * @param requirementId 需求标识，可为 {@code null}
     * @return 需求快照；不可用、入参为空或不存在时为空
     */
    public Optional<RequirementSnapshot> findQuietly(long tenantId, Long requirementId) {
        if (requirementId == null) {
            return Optional.empty();
        }
        RequirementQueryFacade facade = facadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("需求模块不可用，需求 {} 的标题无法解析（租户 {}）", requirementId, tenantId);
            return Optional.empty();
        }
        return facade.findById(tenantId, requirementId);
    }

    /**
     * 批量解析「需求标识 → 需求标题」（读路径用，避免列表页 N+1）。
     *
     * @param tenantId       租户标识
     * @param requirementIds 需求标识集合
     * @return 需求标识 → 标题；不可用时为空映射
     */
    public Map<Long, String> titles(long tenantId, List<Long> requirementIds) {
        if (requirementIds == null || requirementIds.isEmpty()) {
            return Map.of();
        }
        RequirementQueryFacade facade = facadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("需求模块不可用，{} 个需求的标题无法解析（租户 {}）",
                    requirementIds.size(), tenantId);
            return Map.of();
        }
        Map<Long, String> titles = new LinkedHashMap<>();
        for (RequirementSnapshot snapshot : facade.findAllByIds(tenantId, requirementIds)) {
            if (snapshot != null) {
                titles.put(snapshot.id(), snapshot.title());
            }
        }
        return titles;
    }

    /**
     * 需求是否可写（跨模块判定，依赖不可用时 <strong>fail-closed</strong>）。
     *
     * <p><strong>本方法把 {@code false} 的含义留给调用方解释</strong>：
     * {@code false} 可能是「需求不存在」「需求已终态」「所属项目已归档」
     * 或「M06 不可用」。因此它<strong>不</strong>用于「判断需求是否存在」——
     * 那要用 {@link #findQuietly}。
     *
     * @param tenantId      租户标识
     * @param requirementId 需求标识
     * @return 可写返回 {@code true}；不可用或不可写返回 {@code false}
     */
    public boolean isWritable(long tenantId, long requirementId) {
        RequirementQueryFacade facade = facadeProvider.getIfAvailable();
        return facade != null && facade.isRequirementWritable(tenantId, requirementId);
    }

    /**
     * 校验「这条需求可以与本项目的用例建立关联」，并返回其快照。
     *
     * <p>这是 {@code 02-domain-model.md} §9.1.2「第 ④ 步的两个判定」的
     * <strong>唯一实现</strong>，三个判断的<strong>顺序不可调换</strong>：
     *
     * <pre>
     * ① findById 拿快照                    不存在 → 404 TEST_CASE_LINK_TARGET_NOT_FOUND
     * ② 快照的 projectId 与用例的 projectId 不同 → 409 TEST_CASE_LINK_CROSS_PROJECT
     * ③ isRequirementWritable 为 false     → 409 TEST_CASE_LINK_TARGET_NOT_WRITABLE
     * </pre>
     *
     * <p><strong>为什么 ② 在 ③ 之前</strong>：这是 §9.1.2 的「可选优化」——
     * 先拿到快照就能同时得到 {@code projectId} 与 {@code status}，
     * 发现跨项目时立即拒绝，<strong>省一次跨模块调用</strong>。
     * ⚠️ <strong>但同项目时仍必须调 ③</strong>：因为「项目归档」与「状态终态」
     * 只有 {@code isRequirementWritable} 才看得到。
     *
     * <p><strong>为什么 ① 必须单独判</strong>：{@code isRequirementWritable}
     * 对「不存在」也返回 {@code false}，若只调它，
     * 用户会看到「目标不可写」而真实原因是「这个需求 id 根本不存在」——
     * 错误消息指向错误的字段（M07 的 O-27 教训）。
     *
     * @param tenantId      租户标识
     * @param caseProjectId 用例所属的 M06 项目
     * @param requirementId 要关联的需求标识
     * @return 需求快照（调用方可用于回填标题等）
     * @throws NexoraException 需求模块不可用（503）／需求不存在（404）／
     *                         跨项目（409）／目标不可写（409）
     */
    public RequirementSnapshot requireLinkable(
            long tenantId, long caseProjectId, long requirementId) {
        requireAvailable();
        RequirementQueryFacade facade = facade();

        // ① 存在性
        RequirementSnapshot snapshot = facade.findById(tenantId, requirementId)
                .orElseThrow(() -> new NexoraException(
                        TestCaseErrorCode.TEST_CASE_LINK_TARGET_NOT_FOUND,
                        "要关联的需求不存在：" + requirementId));

        // ② 同项目（本地判定，用快照的 projectId，不需要第二次跨模块调用）
        //    ⚠️ RequirementSnapshot.projectId 可空（DRAFT 需求允许不选项目）。
        //    为空时视为「不属于本项目」——一条还没定项目的需求无法证明它在用例的项目里
        Long requirementProjectId = snapshot.projectId();
        if (requirementProjectId == null || requirementProjectId != caseProjectId) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_LINK_CROSS_PROJECT,
                    "只能关联本项目的需求：用例项目=" + caseProjectId
                            + "、需求项目=" + requirementProjectId);
        }

        // ③ 可写性（跨模块 fail-closed 判定）
        if (!facade.isRequirementWritable(tenantId, requirementId)) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_LINK_TARGET_NOT_WRITABLE,
                    "该需求当前不可修改（它可能已完结，或其所属项目已归档）：" + requirementId);
        }
        return snapshot;
    }

    /**
     * 取门面，缺失时抛「依赖不可用」。
     *
     * @return 需求门面
     * @throws NexoraException 需求模块不可用
     */
    private RequirementQueryFacade facade() {
        RequirementQueryFacade facade = facadeProvider.getIfAvailable();
        if (facade == null) {
            throw unavailable();
        }
        return facade;
    }

    /**
     * 构造「需求模块不可用」异常。
     *
     * @return 异常（503）
     */
    private static NexoraException unavailable() {
        return new NexoraException(
                TestCaseApiErrorCode.API_DEPENDENCY_MISSING,
                "需求模块不可用，无法校验关联目标的可用性，已拒绝该写操作");
    }
}

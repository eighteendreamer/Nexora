package com.nexora.testcase.infrastructure;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.Degradation;
import com.nexora.core.common.response.DegradationCollector;
import com.nexora.requirement.api.RequirementQueryFacade;
import com.nexora.requirement.api.RequirementSnapshot;
import com.nexora.testcase.api.TestCaseApiErrorCode;
import com.nexora.testcase.domain.TestCaseErrorCode;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessException;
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
 *
 * <p><strong>「不可用」有两种（2026-10-29 补齐第二种）</strong>：
 *
 * <ol>
 *   <li>门面 Bean <strong>缺失</strong>——装配期事实，由 {@link #available()} 判定；</li>
 *   <li>门面存在但<strong>调用抛 {@code DataAccessException}</strong>——运行期事实。</li>
 * </ol>
 *
 * <p>此前只处理第一种：M07 的 {@code RequirementQueryFacadeImpl} 只在
 * {@code IllegalArgumentException} 上做翻译，<strong>不捕获数据访问异常</strong>。
 * 于是第二种失败会冒到全局处理器变成 <strong>500</strong>，
 * 而契约要求<strong>读降级 / 写拒绝</strong>。
 *
 * <p><strong>为什么删掉了 {@code titles} 与 {@code isWritable}</strong>（2026-10-29）：
 * 全仓检索确认两者<strong>零调用点</strong>。更要紧的是 {@code isWritable} 的
 * 失败方向是「依赖缺失返回 {@code false}」——一旦有人把它接到
 * 「判定入口」（像 M08 的 {@code isRequirementWritable} 那样塞进只读标志位），
 * 就会把「模块挂了」报成「目标不可写」（409）。<strong>留着等于留一个陷阱。</strong>
 * 批量取标题的能力若将来需要，应新加一个读路径方法并记
 * {@code REQUIREMENT_READ_FAILED}，而不是复活 {@code titles}。
 */
@Component("testCaseRequirementFacadeAdapter")
public class RequirementFacadeAdapter {

    private static final Logger log =
            LoggerFactory.getLogger(RequirementFacadeAdapter.class);

    /** 降级来源标识。 */
    private static final String DEPENDENCY = "requirement";

    /** 降级影响标识：依赖整体不可用。 */
    private static final String IMPACT_UNAVAILABLE = "DEPENDENCY_UNAVAILABLE";

    /**
     * 降级影响标识：本次读取关联需求失败（运行期）。
     *
     * <p>必须与 {@link #IMPACT_UNAVAILABLE} <strong>不同</strong>：降级收集按
     * {@code dependency + impact} 去重，共用一个值会让两类影响互相吞并。
     */
    private static final String IMPACT_REQUIREMENT_READ_FAILED = "REQUIREMENT_READ_FAILED";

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
     * @return 降级记录；需求模块可用且本次无调用失败时为空列表
     */
    public List<Degradation> degradations() {
        List<Degradation> declared = available()
                ? List.of()
                : List.of(Degradation.of(
                        DEPENDENCY,
                        IMPACT_UNAVAILABLE,
                        "需求模块当前不可用，用例关联的需求标题暂时无法解析"));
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
     * @return 需求快照；不可用、入参为空、不存在或查询失败时为空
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
        try {
            return facade.findById(tenantId, requirementId);
        } catch (DataAccessException failure) {
            // 读路径降级：标题显示成「需求 #456」，不让详情整页 500。
            log.warn("查询需求失败，降级为空（租户 {}，需求 {}）", tenantId, requirementId, failure);
            DegradationCollector.record(Degradation.of(
                    DEPENDENCY,
                    IMPACT_REQUIREMENT_READ_FAILED,
                    "需求模块本次查询需求失败，关联需求的标题暂时无法解析"));
            return Optional.empty();
        }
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
        //    ⚠️ 写路径必须用 callStrict：调用失败时若降级成空 Optional，
        //    会被下一行翻成 404「要关联的需求不存在」——用户会去核对一个
        //    本来就正确的 id，而真相是需求模块挂了。
        RequirementSnapshot snapshot = callStrict(
                "读取关联需求", () -> facade.findById(tenantId, requirementId))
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
        //    ⚠️ 同样用 callStrict：`isRequirementWritable` 本身在 M06 不可用时
        //    返回 false（fail-closed，这是**有效答案**），但**调用抛异常**不是答案。
        //    若把「抛异常」也当成 false，用户会看到「该需求当前不可修改」——409，
        //    而真实原因是需求模块挂了。
        if (!callStrict(
                "校验需求可写性",
                () -> facade.isRequirementWritable(tenantId, requirementId))) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_LINK_TARGET_NOT_WRITABLE,
                    "该需求当前不可修改（它可能已完结，或其所属项目已归档）：" + requirementId);
        }
        return snapshot;
    }

    /**
     * 写路径调用：只把「门面抛出 {@code DataAccessException}」翻译成 503。
     *
     * <p>收在一处而不是每个调用点各写一遍 try/catch——漏一个就会有一条分支退回 500，
     * 而那种漏法在测试里只表现为「少一条用例」，不会报错。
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

    /**
     * 构造「需求模块调用失败」异常。
     *
     * @param action 动作名
     * @param cause  根因（必须保留：运维靠它区分「连不上库」与「业务拒绝」）
     * @return 异常（503）
     */
    private static NexoraException unavailable(String action, Throwable cause) {
        return new NexoraException(
                TestCaseApiErrorCode.API_DEPENDENCY_MISSING,
                "需求模块调用失败（" + action + "），无法校验关联目标的可用性，已拒绝该写操作",
                cause);
    }
}

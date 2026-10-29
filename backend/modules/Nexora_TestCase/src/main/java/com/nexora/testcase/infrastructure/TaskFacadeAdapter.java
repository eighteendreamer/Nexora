package com.nexora.testcase.infrastructure;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.Degradation;
import com.nexora.core.common.response.DegradationCollector;
import com.nexora.task.api.TaskQueryFacade;
import com.nexora.task.api.TaskSnapshot;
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
 * M08 任务门面的适配器：<strong>可选依赖 + 分场景降级</strong>。
 *
 * <p><strong>本类与 {@link RequirementFacadeAdapter} 是同一形态的两份</strong>，
 * 但<strong>刻意不合并成一个泛型适配器</strong>：
 *
 * <table border="1">
 *   <caption>为什么不合并</caption>
 *   <tr><th>论点</th><th>内容</th></tr>
 *   <tr><td>错误码不同</td>
 *       <td>两者都抛 {@code TEST_CASE_LINK_TARGET_*}，但<strong>消息里的名词不同</strong>
 *           （「需求」/「任务」），合并后要传一个「名词」参数——
 *           那是把一个类型问题降级成字符串约定</td></tr>
 *   <tr><td>快照类型不同</td>
 *       <td>{@code RequirementSnapshot.projectId} <strong>可空</strong>
 *           （DRAFT 需求允许不选项目），而 {@code TaskSnapshot.projectId}
 *           <strong>恒非空</strong>（任务必然属于一个项目）。
 *           合并后必须处理两种可空性，而其中一种永远不会发生——
 *           <strong>那种分支不会被测试覆盖，却会被后人当成真的</strong></td></tr>
 *   <tr><td>降级描述不同</td>
 *       <td>「需求模块不可用」与「任务模块不可用」是两条独立的
 *           {@code Degradation} 记录，前端要按模块分别提示</td></tr>
 * </table>
 *
 * <p>⚠️ <strong>M08 的 {@code isTaskWritable} 的三个边界</strong>
 * （其 Javadoc 类注释第 5 条，已逐字核对）：
 * <ol>
 *   <li>任务不存在 → {@code false}</li>
 *   <li><strong>M06 不可用 → {@code false}（fail-closed）</strong></li>
 *   <li>「可写」= <strong>状态不是终态 且 项目未归档</strong>（两个条件一起满足）</li>
 * </ol>
 *
 * <p>⚠️ <strong>不得用 {@code TaskSnapshot.status} 自己判「是不是终态」</strong>：
 * 它是 {@code String} 且调用方必须处理未知值，而 {@code isTaskWritable} 的
 * fail-closed 语义（依赖不可用时返回 {@code false}）是快照的 {@code status}
 * 字段表达不了的（{@code 02-domain-model.md} §9.1.2 的说明）。
 *
 * <p><strong>「不可用」有两种（2026-10-29 补齐第二种）</strong>：
 *
 * <ol>
 *   <li>门面 Bean <strong>缺失</strong>——装配期事实，由 {@link #available()} 判定；</li>
 *   <li>门面存在但<strong>调用抛 {@code DataAccessException}</strong>——运行期事实。</li>
 * </ol>
 *
 * <p>此前只处理第一种：M08 的 {@code TaskQueryFacadeImpl} 只捕
 * {@code IllegalArgumentException} 与 {@code DateTimeParseException}，
 * <strong>不捕获数据访问异常</strong>。于是第二种失败会冒到全局处理器变成
 * <strong>500</strong>，而契约要求<strong>读降级 / 写拒绝</strong>。
 *
 * <p><strong>为什么删掉了 {@code titles} 与 {@code isWritable}</strong>（2026-10-29）：
 * 全仓检索确认两者<strong>零调用点</strong>。更要紧的是 {@code isWritable} 的
 * 失败方向是「依赖缺失返回 {@code false}」——一旦有人把它接到「判定入口」，
 * 就会把「模块挂了」报成「目标不可写」（409）。<strong>留着等于留一个陷阱。</strong>
 */
@Component("testCaseTaskFacadeAdapter")
public class TaskFacadeAdapter {

    private static final Logger log = LoggerFactory.getLogger(TaskFacadeAdapter.class);

    /** 降级来源标识。 */
    private static final String DEPENDENCY = "task";

    /** 降级影响标识：依赖整体不可用。 */
    private static final String IMPACT_UNAVAILABLE = "DEPENDENCY_UNAVAILABLE";

    /**
     * 降级影响标识：本次读取关联任务失败（运行期）。
     *
     * <p>必须与 {@link #IMPACT_UNAVAILABLE} <strong>不同</strong>：降级收集按
     * {@code dependency + impact} 去重，共用一个值会让两类影响互相吞并。
     */
    private static final String IMPACT_TASK_READ_FAILED = "TASK_READ_FAILED";

    private final ObjectProvider<TaskQueryFacade> facadeProvider;

    /**
     * 构造适配器。
     *
     * @param facadeProvider M08 任务门面（可选依赖）
     */
    public TaskFacadeAdapter(ObjectProvider<TaskQueryFacade> facadeProvider) {
        this.facadeProvider = facadeProvider;
    }

    /**
     * 任务模块不可用造成的降级记录（可用时为空列表）。
     *
     * @return 降级记录；任务模块可用且本次无调用失败时为空列表
     */
    public List<Degradation> degradations() {
        List<Degradation> declared = available()
                ? List.of()
                : List.of(Degradation.of(
                        DEPENDENCY,
                        IMPACT_UNAVAILABLE,
                        "任务模块当前不可用，用例关联的任务标题暂时无法解析"));
        // ⚠️ 必须按 dependency 过滤：本方法是逐个适配器拼接的，
        //    返回整个请求的记录会让同一条降级出现 N 次（2026-10-28 集成实测）。
        return DegradationCollector.merge(DEPENDENCY, declared);
    }

    /**
     * 任务门面是否可用。
     *
     * @return 可用返回 {@code true}
     */
    public boolean available() {
        return facadeProvider.getIfAvailable() != null;
    }

    /**
     * 断言任务门面可用（写路径的前置）。
     *
     * @throws NexoraException 任务模块不可用（503）
     */
    public void requireAvailable() {
        if (!available()) {
            throw unavailable();
        }
    }

    /**
     * 查任务快照（读路径用，不可用时返回空并记 WARN）。
     *
     * @param tenantId 租户标识
     * @param taskId   任务标识，可为 {@code null}
     * @return 任务快照；不可用、入参为空、不存在或查询失败时为空
     */
    public Optional<TaskSnapshot> findQuietly(long tenantId, Long taskId) {
        if (taskId == null) {
            return Optional.empty();
        }
        TaskQueryFacade facade = facadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("任务模块不可用，任务 {} 的标题无法解析（租户 {}）", taskId, tenantId);
            return Optional.empty();
        }
        try {
            return facade.findById(tenantId, taskId);
        } catch (DataAccessException failure) {
            // 读路径降级：标题显示成「任务 #123」，不让详情整页 500。
            log.warn("查询任务失败，降级为空（租户 {}，任务 {}）", tenantId, taskId, failure);
            DegradationCollector.record(Degradation.of(
                    DEPENDENCY,
                    IMPACT_TASK_READ_FAILED,
                    "任务模块本次查询任务失败，关联任务的标题暂时无法解析"));
            return Optional.empty();
        }
    }

    /**
     * 校验「这个任务可以与本项目的用例建立关联」，并返回其快照。
     *
     * <p>三个判断的<strong>顺序不可调换</strong>（与
     * {@link RequirementFacadeAdapter#requireLinkable} 同源）：
     *
     * <pre>
     * ① findById 拿快照                    不存在 → 404 TEST_CASE_LINK_TARGET_NOT_FOUND
     * ② 快照的 projectId 与用例的 projectId 不同 → 409 TEST_CASE_LINK_CROSS_PROJECT
     * ③ isTaskWritable 为 false            → 409 TEST_CASE_LINK_TARGET_NOT_WRITABLE
     * </pre>
     *
     * @param tenantId      租户标识
     * @param caseProjectId 用例所属的 M06 项目
     * @param taskId        要关联的任务标识
     * @return 任务快照（调用方可用于回填标题等）
     * @throws NexoraException 任务模块不可用（503）／任务不存在（404）／
     *                         跨项目（409）／目标不可写（409）
     */
    public TaskSnapshot requireLinkable(long tenantId, long caseProjectId, long taskId) {
        requireAvailable();
        TaskQueryFacade facade = facade();

        // ① 存在性
        //    ⚠️ 写路径必须用 callStrict：调用失败时若降级成空 Optional，
        //    会被下一行翻成 404「要关联的任务不存在」——用户会去核对一个
        //    本来就正确的 id，而真相是任务模块挂了。
        TaskSnapshot snapshot = callStrict(
                "读取关联任务", () -> facade.findById(tenantId, taskId))
                .orElseThrow(() -> new NexoraException(
                        TestCaseErrorCode.TEST_CASE_LINK_TARGET_NOT_FOUND,
                        "要关联的任务不存在：" + taskId));

        // ② 同项目（本地判定）。
        //    ⚠️ TaskSnapshot.projectId 恒非空（其 Javadoc 明写「任务必然属于一个项目」），
        //    因此这里没有「需求侧那种 projectId == null」的分支
        if (snapshot.projectId() != caseProjectId) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_LINK_CROSS_PROJECT,
                    "只能关联本项目的任务：用例项目=" + caseProjectId
                            + "、任务项目=" + snapshot.projectId());
        }

        // ③ 可写性（跨模块 fail-closed 判定）
        //    ⚠️ 同样用 callStrict：`isTaskWritable` 本身在 M06 不可用时
        //    返回 false（fail-closed，这是**有效答案**），但**调用抛异常**不是答案。
        if (!callStrict(
                "校验任务可写性", () -> facade.isTaskWritable(tenantId, taskId))) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_LINK_TARGET_NOT_WRITABLE,
                    "该任务当前不可修改（它可能已完结，或其所属项目已归档）：" + taskId);
        }
        return snapshot;
    }

    /**
     * 写路径调用：只把「门面抛出 {@code DataAccessException}」翻译成 503。
     *
     * @param action 动作名（进错误信息，便于定位是哪一步失败）
     * @param call   实际调用
     * @param <T>    返回类型
     * @return 调用结果
     * @throws NexoraException 任务模块调用失败（503，保留 cause）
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
     * @return 任务门面
     * @throws NexoraException 任务模块不可用
     */
    private TaskQueryFacade facade() {
        TaskQueryFacade facade = facadeProvider.getIfAvailable();
        if (facade == null) {
            throw unavailable();
        }
        return facade;
    }

    /**
     * 构造「任务模块不可用」异常。
     *
     * @return 异常（503）
     */
    private static NexoraException unavailable() {
        return new NexoraException(
                TestCaseApiErrorCode.API_DEPENDENCY_MISSING,
                "任务模块不可用，无法校验关联目标的可用性，已拒绝该写操作");
    }

    /**
     * 构造「任务模块调用失败」异常。
     *
     * @param action 动作名
     * @param cause  根因（必须保留：运维靠它区分「连不上库」与「业务拒绝」）
     * @return 异常（503）
     */
    private static NexoraException unavailable(String action, Throwable cause) {
        return new NexoraException(
                TestCaseApiErrorCode.API_DEPENDENCY_MISSING,
                "任务模块调用失败（" + action + "），无法校验关联目标的可用性，已拒绝该写操作",
                cause);
    }
}

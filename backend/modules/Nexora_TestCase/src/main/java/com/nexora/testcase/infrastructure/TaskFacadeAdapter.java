package com.nexora.testcase.infrastructure;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.Degradation;
import com.nexora.task.api.TaskQueryFacade;
import com.nexora.task.api.TaskSnapshot;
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
 */
@Component("testCaseTaskFacadeAdapter")
public class TaskFacadeAdapter {

    private static final Logger log = LoggerFactory.getLogger(TaskFacadeAdapter.class);

    /** 降级来源标识。 */
    private static final String DEPENDENCY = "task";

    /** 降级影响标识：依赖整体不可用。 */
    private static final String IMPACT_UNAVAILABLE = "DEPENDENCY_UNAVAILABLE";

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
     * @return 降级记录；任务模块可用时为空列表
     */
    public List<Degradation> degradations() {
        if (available()) {
            return List.of();
        }
        return List.of(Degradation.of(
                DEPENDENCY,
                IMPACT_UNAVAILABLE,
                "任务模块当前不可用，用例关联的任务标题暂时无法解析"));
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
     * @return 任务快照；不可用、入参为空或不存在时为空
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
        return facade.findById(tenantId, taskId);
    }

    /**
     * 批量解析「任务标识 → 任务标题」（读路径用，避免列表页 N+1）。
     *
     * @param tenantId 租户标识
     * @param taskIds  任务标识集合
     * @return 任务标识 → 标题；不可用时为空映射
     */
    public Map<Long, String> titles(long tenantId, List<Long> taskIds) {
        if (taskIds == null || taskIds.isEmpty()) {
            return Map.of();
        }
        TaskQueryFacade facade = facadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("任务模块不可用，{} 个任务的标题无法解析（租户 {}）", taskIds.size(), tenantId);
            return Map.of();
        }
        Map<Long, String> titles = new LinkedHashMap<>();
        for (TaskSnapshot snapshot : facade.findAllByIds(tenantId, taskIds)) {
            if (snapshot != null) {
                titles.put(snapshot.id(), snapshot.title());
            }
        }
        return titles;
    }

    /**
     * 任务是否可写（跨模块判定，依赖不可用时 <strong>fail-closed</strong>）。
     *
     * @param tenantId 租户标识
     * @param taskId   任务标识
     * @return 可写返回 {@code true}；不可用或不可写返回 {@code false}
     */
    public boolean isWritable(long tenantId, long taskId) {
        TaskQueryFacade facade = facadeProvider.getIfAvailable();
        return facade != null && facade.isTaskWritable(tenantId, taskId);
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
        TaskSnapshot snapshot = facade.findById(tenantId, taskId)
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
        if (!facade.isTaskWritable(tenantId, taskId)) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_LINK_TARGET_NOT_WRITABLE,
                    "该任务当前不可修改（它可能已完结，或其所属项目已归档）：" + taskId);
        }
        return snapshot;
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
}

package com.nexora.testcase.domain.service;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.testcase.domain.TestCaseErrorCode;

/**
 * 用例关联（需求 / 任务）的<strong>同项目校验</strong>（纯函数，不含跨模块调用）。
 *
 * <p>依据 {@code 02-domain-model.md} §9.1.2 的「第 ④ 步的两个判定」。
 *
 * <p>⚠️ <strong>本类只做「同项目」这一件事</strong>。第 ④ 步的另一个判定
 * ——「目标可写」——<strong>必须由命令服务调 M07 / M08 的 Facade 完成</strong>：
 *
 * <table border="1">
 *   <caption>两个判定为什么不能合并</caption>
 *   <tr><th>判定</th><th>怎么查</th><th>失败的错误码</th></tr>
 *   <tr><td><strong>目标可写</strong></td>
 *       <td>{@code isRequirementWritable(tenantId, id)} /
 *           {@code isTaskWritable(tenantId, id)}（<strong>跨模块 Facade</strong>）</td>
 *       <td>{@code TEST_CASE_LINK_TARGET_NOT_WRITABLE}</td></tr>
 *   <tr><td><strong>目标同项目</strong></td>
 *       <td>本类：比较用例的 {@code projectId} 与目标的 {@code projectId}</td>
 *       <td>{@code TEST_CASE_LINK_CROSS_PROJECT}</td></tr>
 * </table>
 *
 * <p><strong>为什么合并是错的</strong>：{@code isRequirementWritable}
 * <strong>完全不看项目</strong>（它判的是「状态 + 所属项目是否归档」，
 * 而「项目归档」<strong>不等同于</strong>「项目不同」）。
 * 一条在<strong>别的项目</strong>里状态健康的 {@code ACTIVE} 需求，
 * 它会返回 {@code true} —— <strong>两者合并后，用户会看到
 * 「目标不可写」而真实原因是「跨项目」</strong>。
 *
 * <p><strong>同样不得用快照的 {@code status} 自己判「是不是终态」</strong>：
 * {@code TaskSnapshot.status} 是 {@code String} 且调用方必须处理未知值，
 * 而 {@code isTaskWritable} 的 fail-closed 语义
 * （<strong>依赖不可用时返回 {@code false}</strong>）是快照的 {@code status}
 * 字段表达不了的。
 */
public class TestCaseLinkPolicy {

    /**
     * 校验目标与用例属于同一个 M06 项目。
     *
     * <p><strong>本方法抛异常而不是返回结果</strong>：只有一种失败原因、
     * 一个错误码，结果对象在这里没有价值
     * （与 M07 的 {@code requireChildrenDone} 同一判断）。
     *
     * @param caseProjectId   用例的 {@code projectId}
     * @param targetProjectId 目标的 {@code projectId}（来自 M07 / M08 的快照）
     * @throws NexoraException 两者不同
     */
    public void requireSameProject(long caseProjectId, long targetProjectId) {
        if (caseProjectId != targetProjectId) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_LINK_CROSS_PROJECT,
                    "只能关联本项目的需求或任务：用例项目=" + caseProjectId
                            + "、目标项目=" + targetProjectId);
        }
    }

    /**
     * 是否同一个项目（供「先查快照、发现跨项目就立即拒绝」的可选优化使用）。
     *
     * <p>⚠️ <strong>返回 {@code true} 只代表「项目相同」，不代表「可以关联」</strong>——
     * 命令服务<strong>仍必须</strong>调 {@code isXxxWritable}
     * （{@code 02-domain-model.md} §9.1.2 的说明）。
     *
     * @param caseProjectId   用例的 {@code projectId}
     * @param targetProjectId 目标的 {@code projectId}
     * @return 相同返回 {@code true}
     */
    public boolean isSameProject(long caseProjectId, long targetProjectId) {
        return caseProjectId == targetProjectId;
    }
}

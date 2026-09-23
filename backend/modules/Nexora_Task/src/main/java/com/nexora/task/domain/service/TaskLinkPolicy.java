package com.nexora.task.domain.service;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.task.domain.TaskErrorCode;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 任务关联规则的<strong>唯一实现</strong>（关联需求 / 标签，{@code 02-domain-model.md} §9）。
 *
 * <p><strong>本类不注入任何 Facade</strong>：需求的 {@code projectId} / 可写性、
 * 项目的标签集合都由调用方（应用层）传入。这样领域层不依赖 M06 / M07 的运行时，
 * 可以纯单测；而「跨模块取数」与「模块不可用时的降级」留在应用层决定
 * （与 M07 的 {@code RequirementPriorityValidator} / {@code RequirementCustomFieldValidator}
 * 同一取舍）。
 *
 * <p><strong>关联需求（多对多）的六项校验</strong>：
 *
 * <table border="1">
 *   <caption>§9.1</caption>
 *   <tr><th>#</th><th>校验</th><th>错误码</th></tr>
 *   <tr><td>1</td><td>需求存在（同租户）</td><td>{@code TASK_REQUIREMENT_NOT_FOUND}</td></tr>
 *   <tr><td>2</td><td>需求可见（不可见视同不存在）</td>
 *       <td>{@code TASK_REQUIREMENT_NOT_FOUND}</td></tr>
 *   <tr><td>3</td><td>需求 {@code projectId} = 任务 {@code projectId}</td>
 *       <td>{@code TASK_REQUIREMENT_PROJECT_MISMATCH}</td></tr>
 *   <tr><td>4</td><td>需求 {@code projectId} 非空（M07 的草稿不允许关联）</td>
 *       <td>{@code TASK_REQUIREMENT_PROJECT_MISMATCH}</td></tr>
 *   <tr><td>5</td><td>需求可写（{@code isRequirementWritable}）</td>
 *       <td>{@code TASK_REQUIREMENT_READ_ONLY}</td></tr>
 *   <tr><td>6</td><td>关联数量 ≤ {@code maxLinksPerTask}（默认 20）</td>
 *       <td>{@code TASK_REQUIREMENT_LIMIT_EXCEEDED}</td></tr>
 * </table>
 *
 * <p>第 5 项<strong>一次覆盖两个条件</strong>（M07 的 Javadoc 原文）：需求不是
 * {@code DONE}/{@code CANCELLED} <strong>且</strong>需求所属项目未归档。
 * <strong>M08 不需要自己拼这两个条件</strong>——这就是「复用而非重实现」。
 *
 * <p><strong>标签（多对多）的两项校验</strong>：标签属于同一项目
 * （{@code TASK_LABEL_NOT_IN_PROJECT}）、数量 ≤ {@code maxLabelsPerTask}
 * （默认 10，{@code TASK_LABEL_LIMIT_EXCEEDED}）。
 *
 * <p><strong>校验方式</strong>：一次拿全量标签，在内存里比对 {@code labelId} 集合——
 * <strong>不是</strong>逐个调（那会是 N 次跨模块查询）。
 *
 * <p><strong>为什么第 6 项要有上限</strong>：无上限的多对多会让「一次整体替换」
 * 变成一次无界写入（前端传 10000 个 id）。<strong>上限是防御性的，不是业务规则。</strong>
 */
public class TaskLinkPolicy {

    /** 默认单任务关联需求上限。 */
    public static final int DEFAULT_MAX_REQUIREMENTS_PER_TASK = 20;

    /** 默认单任务标签上限。 */
    public static final int DEFAULT_MAX_LABELS_PER_TASK = 10;

    private final int maxRequirementsPerTask;
    private final int maxLabelsPerTask;

    /**
     * 用配置值构造策略。
     *
     * @param maxRequirementsPerTask 关联需求上限（≥ 1）
     * @param maxLabelsPerTask       标签上限（≥ 1）
     */
    public TaskLinkPolicy(int maxRequirementsPerTask, int maxLabelsPerTask) {
        if (maxRequirementsPerTask < 1) {
            throw new IllegalArgumentException("关联需求上限必须为正数：" + maxRequirementsPerTask);
        }
        if (maxLabelsPerTask < 1) {
            throw new IllegalArgumentException("标签上限必须为正数：" + maxLabelsPerTask);
        }
        this.maxRequirementsPerTask = maxRequirementsPerTask;
        this.maxLabelsPerTask = maxLabelsPerTask;
    }

    /**
     * 默认构造（需求 20 / 标签 10）。
     */
    public TaskLinkPolicy() {
        this(DEFAULT_MAX_REQUIREMENTS_PER_TASK, DEFAULT_MAX_LABELS_PER_TASK);
    }

    /**
     * 关联需求时需要的只读快照（由应用层从 M07 的 Facade 取得）。
     *
     * <p><strong>刻意不引用 M07 的 {@code RequirementSnapshot}</strong>：
     * 领域层引用另一个模块的类型会让模块边界被类型系统焊死
     * （M07 的 {@code RequirementCustomFieldValidator} 用函数式接口是同一思路）。
     * 应用层负责把快照映射成本记录。
     *
     * @param requirementId 需求标识
     * @param projectId     需求所属项目，{@code null} 表示草稿（无项目）
     * @param writable      需求是否可写（M07 的 {@code isRequirementWritable}）
     */
    public record RequirementRef(long requirementId, Long projectId, boolean writable) {
    }

    /**
     * 校验一组待关联的需求。
     *
     * @param taskProjectId 任务所属项目
     * @param refs          需求快照（已按 id 去重）
     * @throws NexoraException 违反上述六项校验之一
     */
    public void requireLinkable(long taskProjectId, Collection<RequirementRef> refs) {
        Objects.requireNonNull(refs, "需求快照不能为空");
        if (refs.size() > maxRequirementsPerTask) {
            throw new NexoraException(
                    TaskErrorCode.TASK_REQUIREMENT_LIMIT_EXCEEDED,
                    "关联需求数不能超过 " + maxRequirementsPerTask + "，实际：" + refs.size());
        }
        for (RequirementRef ref : refs) {
            // 草稿（无项目）不允许关联：projectId 为 null 与「不同项目」合并为同一错误码，
            // 因为对用户的动作都是「换一条需求」
            if (ref.projectId() == null || ref.projectId() != taskProjectId) {
                throw new NexoraException(
                        TaskErrorCode.TASK_REQUIREMENT_PROJECT_MISMATCH,
                        "需求必须与任务属于同一项目：requirementId=" + ref.requirementId()
                                + "、requirement.projectId=" + ref.projectId()
                                + "、task.projectId=" + taskProjectId);
            }
            if (!ref.writable()) {
                throw new NexoraException(
                        TaskErrorCode.TASK_REQUIREMENT_READ_ONLY,
                        "需求已结束或所属项目已归档，不能新增关联：requirementId="
                                + ref.requirementId());
            }
        }
    }

    /**
     * 校验一组待挂载的标签。
     *
     * @param projectLabelIds 该项目下全部标签 id（由 M06 的
     *                        {@code ProjectQueryFacade.labelsOf} 一次取回）
     * @param labelIds        待挂载的标签 id（已按 id 去重）
     * @throws NexoraException 标签不属于该项目，或数量超上限
     */
    public void requireLabelsInProject(Collection<Long> projectLabelIds, Collection<Long> labelIds) {
        Objects.requireNonNull(labelIds, "标签集合不能为空");
        if (labelIds.size() > maxLabelsPerTask) {
            throw new NexoraException(
                    TaskErrorCode.TASK_LABEL_LIMIT_EXCEEDED,
                    "标签数不能超过 " + maxLabelsPerTask + "，实际：" + labelIds.size());
        }
        Set<Long> allowed = new HashSet<>(projectLabelIds == null ? List.of() : projectLabelIds);
        for (Long labelId : labelIds) {
            if (labelId == null || !allowed.contains(labelId)) {
                throw new NexoraException(
                        TaskErrorCode.TASK_LABEL_NOT_IN_PROJECT,
                        "标签不属于该项目：labelId=" + labelId);
            }
        }
    }

    /**
     * 关联需求上限。
     *
     * @return 上限
     */
    public int maxRequirementsPerTask() {
        return maxRequirementsPerTask;
    }

    /**
     * 标签上限。
     *
     * @return 上限
     */
    public int maxLabelsPerTask() {
        return maxLabelsPerTask;
    }
}

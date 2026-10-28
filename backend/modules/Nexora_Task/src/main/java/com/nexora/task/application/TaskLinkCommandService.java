package com.nexora.task.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.project.api.ProjectLabelSnapshot;
import com.nexora.requirement.api.RequirementSnapshot;
import com.nexora.task.application.command.ReplaceTaskLabelsCommand;
import com.nexora.task.application.command.ReplaceTaskRequirementsCommand;
import com.nexora.task.application.query.TaskLinkReplaceView;
import com.nexora.task.domain.TaskErrorCode;
import com.nexora.task.domain.event.TaskLabelChangedEvent;
import com.nexora.task.domain.event.TaskRequirementLinkedEvent;
import com.nexora.task.domain.model.ChangeSet;
import com.nexora.task.domain.model.ProjectRole;
import com.nexora.task.domain.model.ReplaceResult;
import com.nexora.task.domain.model.Task;
import com.nexora.task.domain.model.TaskChangeLog;
import com.nexora.task.domain.model.TaskEditor;
import com.nexora.task.domain.model.TaskMutation;
import com.nexora.task.domain.repository.TaskLabelRepository;
import com.nexora.task.domain.repository.TaskRequirementLinkRepository;
import com.nexora.task.domain.service.TaskLinkPolicy;
import com.nexora.task.infrastructure.ProjectFacadeAdapter;
import com.nexora.task.infrastructure.RequirementFacadeAdapter;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 任务关联写用例：整体替换关联需求 / 标签。
 *
 * <p>对应 {@code 04-api-contract.md} §8.2 / §8.4。<strong>一个权限点管两组关联</strong>
 * （{@code task:link:manage}）：它们都是「挂 / 摘」语义，且权限人群相同
 * （决策 D65）——分成两个点会让角色配置多一倍勾选项，而实际没人会只给一个。
 *
 * <p><strong>整体替换而不是增删</strong>（{@code 02-domain-model.md} §9.1）：
 * 删掉不在列表里的、插入新增的。因此接口<strong>天然幂等</strong>，
 * 且前端不需要维护「原集合」的副本。
 *
 * <p><strong>乐观锁需要显式推进</strong>：关联关系存在独立的关联表里，
 * 任务行上没有它们的版本。契约 §8.2 要求写入也走任务的 {@code version}，
 * 因此本类在替换前用一次<strong>空变更的基本信息更新</strong>把版本推进：
 * 空变更不写变更记录，但会让 {@code version + 1}，于是并发的两次写入只有一次成功
 * ——若不推进版本，「两个标签页各改一半关联」会静默互相覆盖
 * （与 M07 的 {@code RequirementCustomFieldService} 同一做法）。
 *
 * <p><strong>读不到项目标签 / 需求模块不可用时一律失败</strong>（503 或 400），
 * 不静默丢弃：关联写是写操作，写操作<strong>不做降级</strong>。
 */
@Service
public class TaskLinkCommandService {

    /** 需求关联的变更记录字段名（{@code TaskChangeLog.changeTypeOf} 映射为 {@code LINK}）。 */
    static final String FIELD_REQUIREMENT_IDS = "requirementIds";

    /** 标签关联的变更记录字段名（同上）。 */
    static final String FIELD_LABEL_IDS = "labelIds";

    private final TaskAccessGuard guard;
    private final TaskWriteSupport writeSupport;
    private final TaskLinkPolicy linkPolicy;
    private final ProjectFacadeAdapter projectAdapter;
    private final RequirementFacadeAdapter requirementAdapter;
    private final TaskRequirementLinkRepository requirementLinkRepository;
    private final TaskLabelRepository labelRepository;

    /**
     * 构造服务。
     *
     * @param guard                     任务访问守卫
     * @param writeSupport              写用例公共动作
     * @param linkPolicy                关联策略（数量上限与可关联性的唯一实现）
     * @param projectAdapter            M06 适配器（项目标签）
     * @param requirementAdapter        M07 适配器（需求快照与可写性）
     * @param requirementLinkRepository 需求关联仓储
     * @param labelRepository           标签关联仓储
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public TaskLinkCommandService(
            TaskAccessGuard guard,
            TaskWriteSupport writeSupport,
            TaskLinkPolicy linkPolicy,
            ProjectFacadeAdapter projectAdapter,
            RequirementFacadeAdapter requirementAdapter,
            TaskRequirementLinkRepository requirementLinkRepository,
            TaskLabelRepository labelRepository) {
        this.guard = guard;
        this.writeSupport = writeSupport;
        this.linkPolicy = linkPolicy;
        this.projectAdapter = projectAdapter;
        this.requirementAdapter = requirementAdapter;
        this.requirementLinkRepository = requirementLinkRepository;
        this.labelRepository = labelRepository;
    }

    /**
     * 整体替换关联需求。
     *
     * <p>逐条校验（契约 §8.2）：需求存在且可见、与任务同项目、非草稿、可写、数量 ≤ 上限。
     * 前四条由 {@link TaskLinkPolicy#requireLinkable} 统一判定。
     *
     * @param taskId  任务标识
     * @param command 替换命令
     * @return 替换结果（含 {@code added} / {@code removed} 差集）
     * @throws NexoraException 不可见（404）／已归档（409）／角色不足（403）／
     *                         只读任务（409）／版本缺失或冲突（400/409）／
     *                         需求不存在或不可见（404）／不同项目或草稿（400）／
     *                         需求只读（409）／数量超限（400）／需求模块不可用（503）
     */
    @Transactional
    public TaskLinkReplaceView replaceRequirements(
            long taskId, ReplaceTaskRequirementsCommand command) {
        long tenantId = guard.tenantId();
        TaskAccessGuard.TaskAccess access = guard.requireWritableTask(taskId, ProjectRole.MEMBER);
        Task task = access.task();
        requireNotReadOnly(task, "修改关联需求");
        writeSupport.requireVersion(task, command.version());

        List<Long> requirementIds = distinct(command.requirementIds());
        List<Long> previousRequirementIds =
                requirementLinkRepository.requirementIdsOf(tenantId, taskId);
        List<TaskLinkPolicy.RequirementRef> refs = new ArrayList<>(requirementIds.size());
        if (!requirementIds.isEmpty()) {
            Map<Long, RequirementSnapshot> found =
                    requirementAdapter.requireByIds(tenantId, requirementIds);
            for (Long requirementId : requirementIds) {
                RequirementSnapshot snapshot = found.get(requirementId);
                if (snapshot == null) {
                    throw new NexoraException(
                            TaskErrorCode.TASK_REQUIREMENT_NOT_FOUND,
                            "需求不存在或无权访问：" + requirementId);
                }
                refs.add(new TaskLinkPolicy.RequirementRef(
                        requirementId,
                        snapshot.projectId(),
                        requirementAdapter.isRequirementWritable(tenantId, requirementId)));
            }
        }
        linkPolicy.requireLinkable(task.projectId(), refs);

        ReplaceResult result = requirementLinkRepository.replace(
                tenantId, taskId, requirementIds, guard.operator());
        touchVersion(access, task, command.version(), List.of(new TaskRequirementLinkedEvent(
                tenantId, taskId, task.projectId(),
                result.added(), result.removed(), Instant.now())));
        writeSupport.appendChangeLog(access, taskId,
                linkChangeSet(FIELD_REQUIREMENT_IDS, previousRequirementIds, requirementIds),
                guard.operator());
        writeSupport.audit(taskId, "task.requirement.link", false,
                "asRole=" + access.auditRole()
                        + "; added=" + result.added()
                        + "; removed=" + result.removed());
        return new TaskLinkReplaceView(
                taskId, command.version() + 1, requirementIds, result.added(), result.removed());
    }

    /**
     * 整体替换标签。
     *
     * <p>校验：标签属于同项目（一次 {@code labelsOf} 比对）、数量 ≤ 上限。
     *
     * @param taskId  任务标识
     * @param command 替换命令
     * @return 替换结果（含 {@code added} / {@code removed} 差集）
     * @throws NexoraException 不可见（404）／已归档（409）／角色不足（403）／
     *                         只读任务（409）／版本缺失或冲突（400/409）／
     *                         标签不属于该项目（400）／数量超限（400）
     */
    @Transactional
    public TaskLinkReplaceView replaceLabels(long taskId, ReplaceTaskLabelsCommand command) {
        long tenantId = guard.tenantId();
        TaskAccessGuard.TaskAccess access = guard.requireWritableTask(taskId, ProjectRole.MEMBER);
        Task task = access.task();
        requireNotReadOnly(task, "修改标签");
        writeSupport.requireVersion(task, command.version());

        List<Long> labelIds = distinct(command.labelIds());
        List<Long> previousLabelIds = labelRepository.labelIdsOf(tenantId, taskId);
        // ⚠️ 用写路径的 requireLabelsOf（不是读路径的 findLabelsQuietly）：
        //    后者在 M06 故障时降级为空，于是每个**合法**标签都会被判成
        //    「标签不属于该项目」（400）——用户会以为自己的标签坏了，
        //    而真相是项目模块挂了（应为 503）。
        List<Long> projectLabelIds = projectAdapter.requireLabelsOf(tenantId, task.projectId())
                .stream()
                .map(ProjectLabelSnapshot::id)
                .toList();
        linkPolicy.requireLabelsInProject(projectLabelIds, labelIds);

        ReplaceResult result =
                labelRepository.replace(tenantId, taskId, labelIds, guard.operator());
        touchVersion(access, task, command.version(), List.of(new TaskLabelChangedEvent(
                tenantId, taskId, task.projectId(),
                result.added(), result.removed(), Instant.now())));
        writeSupport.appendChangeLog(access, taskId,
                linkChangeSet(FIELD_LABEL_IDS, previousLabelIds, labelIds),
                guard.operator());
        writeSupport.audit(taskId, "task.label.replace", false,
                "asRole=" + access.auditRole()
                        + "; added=" + result.added()
                        + "; removed=" + result.removed());
        return new TaskLinkReplaceView(
                taskId, command.version() + 1, labelIds, result.added(), result.removed());
    }

    // ── 内部 ─────────────────────────────────────────────────────────────

    /**
     * 用一次「空变更的基本信息更新」推进乐观锁版本（并发布关联变更事件）。
     *
     * @param access          访问上下文
     * @param task            加载时的任务
     * @param expectedVersion 期望版本
     * @param events          要发布的领域事件
     * @throws NexoraException 版本冲突（409）
     */
    private void touchVersion(
            TaskAccessGuard.TaskAccess access,
            Task task,
            long expectedVersion,
            List<Object> events) {
        TaskMutation touch = task.updateBasicInfo(
                new TaskEditor(Set.of(), null, null, null, null, null, null, null, null),
                guard.operator(),
                Instant.now());
        writeSupport.persist(access, touch, expectedVersion, events);
    }

    /**
     * 只读任务拒绝修改关联（复用领域层的 {@code isReadOnly()} 判定）。
     *
     * <p>只提前一步给出<strong>指向正确</strong>的消息：若放任
     * {@code updateBasicInfo} 抛出，消息会说「不允许更新基本信息」，
     * 而用户做的是「改关联」——错误指向错误的动作（M07 的 O-27 教训）。
     *
     * @param task   任务
     * @param action 动作名
     * @throws NexoraException 任务处于只读态（409）
     */
    private static void requireNotReadOnly(Task task, String action) {
        if (task.isReadOnly()) {
            throw new NexoraException(
                    TaskErrorCode.TASK_STATUS_TRANSITION_INVALID,
                    "任务处于 " + task.status() + " 状态（只读），不允许" + action);
        }
    }

    /**
     * 去重并剔除 {@code null}（保持首次出现的顺序）。
     *
     * @param ids 原始标识列表，可为 {@code null}
     * @return 去重后的标识列表
     */
    private static List<Long> distinct(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        Set<Long> unique = new LinkedHashSet<>();
        for (Long id : ids) {
            if (id != null) {
                unique.add(id);
            }
        }
        return List.copyOf(unique);
    }

    /**
     * 构造关联变更的变更集（一条 {@code LINK} 记录，前后集合用逗号分隔）。
     *
     * <p>{@code requirementIds} / {@code labelIds} 经
     * {@link TaskChangeLog#changeTypeOf} 映射为 {@code LINK}，而
     * {@code LINK} <strong>不携带 {@code field_name}</strong>——因此这条记录只表达
     * 「关联变了」，明细是前后集合本身。
     *
     * @param fieldName 字段名（{@code requirementIds} / {@code labelIds}）
     * @param before    变更前的标识集合
     * @param after     变更后的标识集合
     * @return 变更集
     */
    private static ChangeSet linkChangeSet(String fieldName, List<Long> before, List<Long> after) {
        return new ChangeSet(List.of(new ChangeSet.FieldChange(
                fieldName, csv(before), csv(after))));
    }

    /**
     * 标识集合 → 逗号分隔文本（按 {@code MAX_VALUE_LENGTH} 截断）。
     *
     * <p>必须截断：{@link TaskChangeLog} 在超长时<strong>抛 400</strong>，
     * 那会让一次合法的关联替换整体失败。
     *
     * @param ids 标识集合，可为 {@code null}
     * @return 逗号分隔文本（空集合为空串）
     */
    private static String csv(List<Long> ids) {
        String joined = ids == null
                ? ""
                : ids.stream().map(String::valueOf).collect(Collectors.joining(","));
        return joined.length() > TaskChangeLog.MAX_VALUE_LENGTH
                ? joined.substring(0, TaskChangeLog.MAX_VALUE_LENGTH)
                : joined;
    }
}

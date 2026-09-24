package com.nexora.task.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.task.application.command.CancelTaskCommand;
import com.nexora.task.application.command.ReopenTaskCommand;
import com.nexora.task.application.command.RequestChangesCommand;
import com.nexora.task.application.command.TransitionCommand;
import com.nexora.task.application.query.TaskTransitionView;
import com.nexora.task.domain.event.TaskCancelledEvent;
import com.nexora.task.domain.event.TaskCompletedEvent;
import com.nexora.task.domain.event.TaskReopenedEvent;
import com.nexora.task.domain.event.TaskStatusChangedEvent;
import com.nexora.task.domain.event.TaskVerifiedEvent;
import com.nexora.task.domain.model.ProjectRole;
import com.nexora.task.domain.model.Task;
import com.nexora.task.domain.model.TaskMutation;
import com.nexora.task.domain.model.TaskReason;
import com.nexora.task.domain.service.TaskStatusPolicy;
import com.nexora.task.domain.service.TaskVerificationPolicy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 状态流转用例（<strong>一动作一端点</strong>）。
 *
 * <p>对应 {@code 04-api-contract.md} §4。七个端点各对应状态机的一条（或一组）边。
 * <strong>不做</strong> {@code POST /tasks/{taskId}/status}（一个端点带 {@code targetStatus}）——
 * 那会把状态机搬到请求体里，而<strong>状态机必须在后端</strong>。
 *
 * <table border="1">
 *   <caption>七个动作</caption>
 *   <tr><th>动作</th><th>from → to</th><th>权限点</th><th>高危</th></tr>
 *   <tr><td>{@code start}</td><td>{@code TODO}/{@code REOPENED} → {@code IN_PROGRESS}</td>
 *       <td>{@code task:update}</td><td>否</td></tr>
 *   <tr><td>{@code submit-review}</td><td>{@code IN_PROGRESS} → {@code REVIEW}</td>
 *       <td>{@code task:update}</td><td>否</td></tr>
 *   <tr><td>{@code complete}</td><td>{@code REVIEW} → {@code DONE}</td>
 *       <td>{@code task:update}</td><td>否</td></tr>
 *   <tr><td>{@code request-changes}</td><td>{@code REVIEW} → {@code IN_PROGRESS}</td>
 *       <td>{@code task:update}</td><td>否</td></tr>
 *   <tr><td>{@code cancel}</td><td>非终态 → {@code CANCELLED}</td>
 *       <td>{@code task:cancel}</td><td><strong>是</strong></td></tr>
 *   <tr><td>{@code reopen}</td><td>{@code DONE} → {@code REOPENED}（仅 Bug）</td>
 *       <td>{@code task:reopen}</td><td>否</td></tr>
 *   <tr><td>{@code verify}</td><td>{@code DONE} → {@code VERIFIED}（仅 Bug）</td>
 *       <td>{@code task:verify}</td><td>否</td></tr>
 * </table>
 *
 * <p><strong>先校验后副作用</strong>：每个动作的顺序都是
 * 「加载并校验可见性 / 项目可写 / 角色 → 校验版本 → 校验内控前置条件 →
 * 调用聚合的流转方法 → 落库 → 审计」。跨聚合的前置条件（四眼原则）
 * 在调用聚合<strong>之前</strong>完成。
 *
 * <p><strong>四眼原则不豁免治理者</strong>（{@code 01-module-design.md} §4.7）：
 * 它是内控规则，数据范围 {@code ALL} 的用户也要遵守。
 */
@Service
public class TaskTransitionService {

    private final TaskAccessGuard guard;
    private final TaskWriteSupport writeSupport;
    private final TaskStatusPolicy statusPolicy;
    private final TaskVerificationPolicy verificationPolicy;

    /**
     * 构造服务。
     *
     * @param guard              任务访问守卫
     * @param writeSupport       写用例公共动作
     * @param statusPolicy       状态策略（{@code allowedActions} 唯一来源）
     * @param verificationPolicy 确认修复策略（四眼原则的唯一实现）
     */
    public TaskTransitionService(
            TaskAccessGuard guard,
            TaskWriteSupport writeSupport,
            TaskStatusPolicy statusPolicy,
            TaskVerificationPolicy verificationPolicy) {
        this.guard = guard;
        this.writeSupport = writeSupport;
        this.statusPolicy = statusPolicy;
        this.verificationPolicy = verificationPolicy;
    }

    /**
     * 开始（{@code TODO} / {@code REOPENED} → {@code IN_PROGRESS}）。
     *
     * @param taskId  任务标识
     * @param command 流转命令
     * @return 流转后的状态视图
     * @throws NexoraException 不可见（404）／已归档（409）／角色不足（403）／
     *                         版本冲突（409）／状态不允许（409）
     */
    @Transactional
    public TaskTransitionView start(long taskId, TransitionCommand command) {
        return transition(taskId, command.version(), "task.status.start",
                (task, operator, now) -> task.start(operator, now));
    }

    /**
     * 提交评审（{@code IN_PROGRESS} → {@code REVIEW}）。
     *
     * @param taskId  任务标识
     * @param command 流转命令
     * @return 流转后的状态视图
     * @throws NexoraException 同 {@link #start}
     */
    @Transactional
    public TaskTransitionView submitReview(long taskId, TransitionCommand command) {
        return transition(taskId, command.version(), "task.status.submit-review",
                (task, operator, now) -> task.submitReview(operator, now));
    }

    /**
     * 完成（{@code REVIEW} → {@code DONE}）。
     *
     * @param taskId  任务标识
     * @param command 流转命令
     * @return 流转后的状态视图
     * @throws NexoraException 同 {@link #start}
     */
    @Transactional
    public TaskTransitionView complete(long taskId, TransitionCommand command) {
        TaskAccessGuard.TaskAccess access =
                guard.requireWritableTask(taskId, ProjectRole.MEMBER);
        Task task = access.task();
        writeSupport.requireVersion(task, command.version());
        TaskMutation mutation = task.complete(guard.operator(), Instant.now());
        Task saved = mutation.task();
        List<Object> events = new ArrayList<>(statusChanged(task, saved));
        events.add(new TaskCompletedEvent(
                guard.tenantId(), saved.id(), saved.projectId(),
                saved.taskType().name(), saved.completedAt(), Instant.now()));
        writeSupport.persist(access, mutation, command.version(), events);
        writeSupport.audit(taskId, "task.status.complete", false,
                "asRole=" + access.auditRole() + "; status=" + saved.status().name());
        return view(saved, command.version() + 1);
    }

    /**
     * 打回（{@code REVIEW} → {@code IN_PROGRESS}），理由必填。
     *
     * @param taskId  任务标识
     * @param command 打回命令
     * @return 流转后的状态视图
     * @throws NexoraException 理由为空（400）／其它同 {@link #start}
     */
    @Transactional
    public TaskTransitionView requestChanges(long taskId, RequestChangesCommand command) {
        TaskAccessGuard.TaskAccess access =
                guard.requireWritableTask(taskId, ProjectRole.MEMBER);
        Task task = access.task();
        writeSupport.requireVersion(task, command.version());
        TaskMutation mutation =
                task.requestChanges(new TaskReason(command.reason()), guard.operator(), Instant.now());
        writeSupport.persist(access, mutation, command.version(),
                statusChanged(task, mutation.task()));
        writeSupport.audit(taskId, "task.status.request-changes", false,
                "asRole=" + access.auditRole() + "; status=" + mutation.task().status().name());
        return view(mutation.task(), command.version() + 1);
    }

    /**
     * 取消（<strong>高危</strong>，需二次确认），理由必填。
     *
     * @param taskId  任务标识
     * @param command 取消命令
     * @return 流转后的状态视图
     * @throws NexoraException 未二次确认（428）／理由为空（400）／其它同 {@link #start}
     */
    @Transactional
    public TaskTransitionView cancel(long taskId, CancelTaskCommand command) {
        CommandSupport.requireConfirmed(command.confirmed(), "取消任务");
        TaskAccessGuard.TaskAccess access =
                guard.requireWritableTask(taskId, ProjectRole.MEMBER);
        Task task = access.task();
        writeSupport.requireVersion(task, command.version());
        TaskMutation mutation =
                task.cancel(new TaskReason(command.reason()), guard.operator(), Instant.now());
        Task saved = mutation.task();
        List<Object> events = new ArrayList<>(statusChanged(task, saved));
        events.add(new TaskCancelledEvent(
                guard.tenantId(), saved.id(), saved.projectId(), Instant.now()));
        writeSupport.persist(access, mutation, command.version(), events);
        writeSupport.audit(taskId, "task.status.cancel", true,
                "asRole=" + access.auditRole() + "; status=" + saved.status().name());
        return view(saved, command.version() + 1);
    }

    /**
     * 重新打开（{@code DONE} → {@code REOPENED}，仅 Bug），理由必填。
     *
     * <p>非 Bug 任务返回 {@code TASK_REOPEN_ONLY_FOR_BUG}（409），
     * 与「状态不允许」区分开。
     *
     * @param taskId  任务标识
     * @param command 重新打开命令
     * @return 流转后的状态视图
     * @throws NexoraException 理由为空（400）／仅 Bug 可重开（409）／其它同 {@link #start}
     */
    @Transactional
    public TaskTransitionView reopen(long taskId, ReopenTaskCommand command) {
        TaskAccessGuard.TaskAccess access =
                guard.requireWritableTask(taskId, ProjectRole.MEMBER);
        Task task = access.task();
        writeSupport.requireVersion(task, command.version());
        TaskMutation mutation =
                task.reopen(new TaskReason(command.reason()), guard.operator(), Instant.now());
        Task saved = mutation.task();
        List<Object> events = new ArrayList<>(statusChanged(task, saved));
        events.add(new TaskReopenedEvent(
                guard.tenantId(), saved.id(), saved.projectId(), Instant.now()));
        writeSupport.persist(access, mutation, command.version(), events);
        writeSupport.audit(taskId, "task.status.reopen", false,
                "asRole=" + access.auditRole() + "; status=" + saved.status().name());
        return view(saved, command.version() + 1);
    }

    /**
     * 确认修复（{@code DONE} → {@code VERIFIED}，仅 Bug）。
     *
     * <p>对应契约 §4.3 的<strong>四眼原则</strong>：确认人 ≠ 负责人。
     * 拒绝时<strong>不写审计</strong>（§10.2：内控拒绝不是一次写操作）。
     *
     * <p><strong>拿不到当前用户的员工标识时无法确认修复</strong>：
     * 领域层的 {@code Task.verify} 要求 {@code verifierEmployeeId} 非空
     * （{@code verified_by_employee_id} 是库层的必填列）。因此平台管理员
     * （没有员工档案）不能执行确认修复——这是本模块的既定取舍，如实登记。
     *
     * <p><strong>此处显式区分「账号未绑定员工」与「调用方未指定确认人」</strong>（O-32）：
     * 确认人取自当前登录用户绑定的员工，请求体里<strong>没有</strong>这个字段
     * （{@code TransitionRequest} 只有 {@code version}）。因此为 {@code null} 时，
     * 沿用「必须指定确认人」的说法会把用户引去翻一个不存在的字段——
     * 这里能确定 null 的来源，给出可操作的提示；领域层的兜底文案
     * （{@code TaskVerificationPolicy} / {@code Task.verify}）保持「未指定确认人」，
     * 供「其它情形」使用。
     *
     * @param taskId  任务标识
     * @param command 流转命令
     * @return 流转后的状态视图
     * @throws NexoraException 账号未绑定员工档案（400）／四眼原则不满足（409）／
     *                         仅 Bug 可确认（409）／其它同 {@link #start}
     */
    @Transactional
    public TaskTransitionView verify(long taskId, TransitionCommand command) {
        TaskAccessGuard.TaskAccess access =
                guard.requireWritableTask(taskId, ProjectRole.MEMBER);
        Task task = access.task();
        writeSupport.requireVersion(task, command.version());
        Long verifierEmployeeId = guard.currentEmployeeId().orElse(null);
        if (verifierEmployeeId == null) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "当前账号未绑定员工档案，无法作为确认人；请联系管理员");
        }
        // 四眼原则在调用聚合之前完成（先校验后副作用）
        verificationPolicy.requireCanVerify(task, verifierEmployeeId, access.actor());

        TaskMutation mutation =
                task.verify(verifierEmployeeId, guard.operator(), Instant.now());
        Task saved = mutation.task();
        List<Object> events = new ArrayList<>(statusChanged(task, saved));
        events.add(new TaskVerifiedEvent(
                guard.tenantId(), saved.id(), saved.projectId(),
                saved.verifiedByEmployeeId(), Instant.now()));
        writeSupport.persist(access, mutation, command.version(), events);
        writeSupport.audit(taskId, "task.status.verify", false,
                "asRole=" + access.auditRole() + "; status=" + saved.status().name());
        return view(saved, command.version() + 1);
    }

    // ── 内部 ─────────────────────────────────────────────────────────────

    /**
     * 无内控前置条件的流转（{@code start} / {@code submit-review}）。
     *
     * @param taskId   任务标识
     * @param version  乐观锁版本
     * @param action   审计动作名
     * @param mutator  聚合流转函数
     * @return 流转后的状态视图
     */
    private TaskTransitionView transition(
            long taskId, Long version, String action, TransitionMutator mutator) {
        TaskAccessGuard.TaskAccess access =
                guard.requireWritableTask(taskId, ProjectRole.MEMBER);
        Task task = access.task();
        writeSupport.requireVersion(task, version);
        TaskMutation mutation = mutator.apply(task, guard.operator(), Instant.now());
        writeSupport.persist(access, mutation, version,
                statusChanged(task, mutation.task()));
        writeSupport.audit(taskId, action, false,
                "asRole=" + access.auditRole() + "; status=" + mutation.task().status().name());
        return view(mutation.task(), version + 1);
    }

    /**
     * 构造状态变更事件。
     *
     * @param before 变更前
     * @param after  变更后
     * @return 单元素事件列表
     */
    private List<Object> statusChanged(Task before, Task after) {
        return List.of(new TaskStatusChangedEvent(
                guard.tenantId(),
                after.id(),
                after.projectId(),
                before.status().name(),
                after.status().name(),
                after.taskType().name(),
                Instant.now()));
    }

    /**
     * 构造流转响应视图。
     *
     * <p><strong>{@code version} 是「写入后的版本」，不是聚合携带的版本</strong>：
     * 聚合是不可变 record，{@code TaskMutation.task().version()} 恒为<strong>加载时</strong>
     * 的值（递增由仓储在 {@code SET} 里完成，见 {@code TaskRepositoryImpl.update}）。
     * 契约 §4.2 要求返回新版本（前端拿着它立刻发起下一个操作），
     * 因此这里显式 {@code expectedVersion + 1}——与 M07 的做法逐字一致。
     *
     * @param task         流转后的任务
     * @param newVersion   写入后的乐观锁版本
     * @return 状态视图
     */
    private TaskTransitionView view(Task task, long newVersion) {
        List<String> actions = statusPolicy.allowedActions(task.status(), task.taskType()).stream()
                .sorted(Comparator.naturalOrder())
                .toList();
        return new TaskTransitionView(
                task.id(),
                task.status().name(),
                newVersion,
                task.completedAt(),
                task.cancelledAt(),
                task.reopenedAt(),
                task.verifiedAt(),
                actions);
    }

    /**
     * 流转函数（供 {@link #transition} 复用）。
     */
    @FunctionalInterface
    private interface TransitionMutator {

        /**
         * 执行流转。
         *
         * @param task     任务
         * @param operator 操作人账号标识
         * @param now      操作时间
         * @return 变更结果
         */
        TaskMutation apply(Task task, String operator, Instant now);
    }
}

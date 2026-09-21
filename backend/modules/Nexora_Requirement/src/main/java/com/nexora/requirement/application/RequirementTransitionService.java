package com.nexora.requirement.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.requirement.application.command.CancelRequirementCommand;
import com.nexora.requirement.application.command.ReopenRequirementCommand;
import com.nexora.requirement.application.command.TransitionCommand;
import com.nexora.requirement.application.query.RequirementCancelView;
import com.nexora.requirement.domain.RequirementErrorCode;
import com.nexora.requirement.domain.event.RequirementCancelledEvent;
import com.nexora.requirement.domain.event.RequirementCompletedEvent;
import com.nexora.requirement.domain.event.RequirementStartedEvent;
import com.nexora.requirement.domain.event.RequirementSubmittedEvent;
import com.nexora.requirement.domain.model.CancelReason;
import com.nexora.requirement.domain.model.ProjectRole;
import com.nexora.requirement.domain.model.Requirement;
import com.nexora.requirement.domain.model.RequirementMutation;
import com.nexora.requirement.domain.repository.RequirementRepository;
import com.nexora.requirement.domain.service.RequirementHierarchyPolicy;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 需求状态流转写用例（8 态状态机的 7 个动作）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.2 / §4.3 / §4.5 / §4.6 / §4.7。
 * 两个<strong>评审决策</strong>（{@code approve} / {@code reject}）在
 * {@link RequirementReviewCommandService}，主体字段的写用例在
 * {@link RequirementCommandService}，移动在 {@link RequirementMoveCommandService}；
 * 四者共用的落库与留痕动作在 {@link RequirementWriteSupport}。
 *
 * <p><strong>状态流转先校验后副作用</strong>：
 *
 * <pre>
 * ① 跨聚合前置条件（在调用聚合方法之前完成）
 *      complete → 子需求必须全部终态（子需求是别的聚合实例，聚合看不到它们）
 * ② 状态机校验（在聚合方法内部的第一行，Requirement.requireTransition）
 * ③ 副作用（改状态、写时间戳、清字段）
 * ④ 落库 → 变更记录 → 审计 → 事件
 * </pre>
 *
 * <p>若把 ① 放到 ③ 之后，检查失败时状态已经落库——异常被吞掉时尤其危险。
 *
 * <p><strong>事件发布的单一规则</strong>：
 *
 * <pre>
 * 有专属事件的动作 → 发专属事件
 *   submit / resubmit → Submitted   start → Started
 *   complete → Completed            cancel → Cancelled
 * 没有专属事件的动作 → 发 RequirementUpdatedEvent（携带变更集里的字段名）
 *   start-review（status）  reopen（status / completedAt）
 * </pre>
 *
 * <p>「没有专属事件」不是遗漏：{@code com.nexora.requirement.domain.event} 里只有
 * 12 个事件（契约 §13.2 亦如此声明），<strong>没有</strong> review-started 与
 * reopened。硬造一个事件会往跨模块契约里加一个没有订阅方的东西。
 */
@Service
public class RequirementTransitionService {

    private final RequirementAccessGuard guard;
    private final RequirementRepository requirementRepository;
    private final RequirementHierarchyPolicy hierarchyPolicy;
    private final RequirementWriteSupport writeSupport;

    /**
     * 构造服务。
     *
     * @param guard                 需求访问守卫
     * @param requirementRepository 需求仓储（子需求查询、级联取消、乐观锁更新）
     * @param hierarchyPolicy       层级策略（子需求终态校验）
     * @param writeSupport          公共落库与留痕动作
     */
    public RequirementTransitionService(
            RequirementAccessGuard guard,
            RequirementRepository requirementRepository,
            RequirementHierarchyPolicy hierarchyPolicy,
            RequirementWriteSupport writeSupport) {
        this.guard = guard;
        this.requirementRepository = requirementRepository;
        this.hierarchyPolicy = hierarchyPolicy;
        this.writeSupport = writeSupport;
    }

    /**
     * 提交（{@code DRAFT → SUBMITTED}）。
     *
     * @param requirementId 需求标识
     * @param command       流转命令
     * @throws NexoraException 不可见（404）／已归档（409）／角色不足（403）／
     *                         状态非法或未关联项目（409）／版本不匹配（409）
     */
    @Transactional
    public void submit(long requirementId, TransitionCommand command) {
        RequirementAccessGuard.RequirementAccess access = loadForTransition(requirementId, command);
        Requirement requirement = access.requirement();
        String operator = guard.operator();
        RequirementMutation mutation = requirement.submit(operator, Instant.now());
        writeSupport.persist(access, mutation, command.version(),
                List.of(new RequirementSubmittedEvent(
                        guard.tenantId(),
                        requirementId,
                        requireProjectId(requirement),
                        mutation.requirement().submittedAt(),
                        operator)));
        writeSupport.audit(
                requirementId, "requirement.submit", false, "asRole=" + access.auditRole());
    }

    /**
     * 开始评审（{@code SUBMITTED → REVIEWING}）。
     *
     * <p>{@code REVIEWING} 表达「评审人已接单」，因此它<strong>不改变任何时间戳</strong>；
     * 「谁认领了」从变更记录里查（决策 D65：不新增 {@code reviewer_employee_id} 列，
     * 因为 {@code REVIEWING} 是一个瞬态，为它加持久列会让数据在状态变化后过期）。
     *
     * @param requirementId 需求标识
     * @param command       流转命令
     * @throws NexoraException 不可见（404）／已归档（409）／角色不足（403）／
     *                         状态非法（409）／版本不匹配（409）
     */
    @Transactional
    public void startReview(long requirementId, TransitionCommand command) {
        RequirementAccessGuard.RequirementAccess access = loadForTransition(requirementId, command);
        String operator = guard.operator();
        RequirementMutation mutation =
                access.requirement().startReview(operator, Instant.now());
        writeSupport.persist(access, mutation, command.version(),
                writeSupport.updatedEvent(mutation, operator));
        writeSupport.audit(
                requirementId, "requirement.review-start", false, "asRole=" + access.auditRole());
    }

    /**
     * 重新提交（{@code REJECTED → SUBMITTED}）。
     *
     * <p>{@code submittedAt} <strong>不更新</strong>（决策 D46）：它保留
     * <strong>首次提交时间</strong>，对「从提出到批准花了多久」的度量有用。
     * 因此事件里的 {@code submittedAt} 是首次提交时间，而不是本次重新提交的时间
     * ——订阅方若需要「本次提交时刻」应使用事件的 {@code occurredAt}。
     *
     * <p><strong>与 {@code 09-test-plan.md} 的差异</strong>：该测试计划的用例 27
     * 写的是「{@code resubmit} 额外清空 {@code reject_reason} <strong>并刷新
     * {@code submitted_at}</strong>」，而 {@code 02-domain-model.md} §3.2 的 D46
     * 与领域实现都明确<strong>不刷新</strong>。按「既有代码优先」的判据，
     * 本实现以领域层为准。见汇报中的差异清单。
     *
     * @param requirementId 需求标识
     * @param command       流转命令
     * @throws NexoraException 不可见（404）／已归档（409）／角色不足（403）／
     *                         状态非法或未关联项目（409）／版本不匹配（409）
     */
    @Transactional
    public void resubmit(long requirementId, TransitionCommand command) {
        RequirementAccessGuard.RequirementAccess access = loadForTransition(requirementId, command);
        Requirement requirement = access.requirement();
        String operator = guard.operator();
        RequirementMutation mutation = requirement.resubmit(operator, Instant.now());
        writeSupport.persist(access, mutation, command.version(),
                List.of(new RequirementSubmittedEvent(
                        guard.tenantId(),
                        requirementId,
                        requireProjectId(requirement),
                        mutation.requirement().submittedAt(),
                        operator)));
        // 契约 §9 的 19 个动作清单里没有 requirement.resubmit，但状态机有这条流转
        // （REJECTED → SUBMITTED）。不记审计会让「谁把它重新提交了」无从追溯，
        // 因此补一个非高危动作；见汇报中的差异清单
        writeSupport.audit(
                requirementId, "requirement.resubmit", false, "asRole=" + access.auditRole());
    }

    /**
     * 开始开发（{@code APPROVED → IN_PROGRESS}）。
     *
     * @param requirementId 需求标识
     * @param command       流转命令
     * @throws NexoraException 不可见（404）／已归档（409）／角色不足（403）／
     *                         状态非法（409）／版本不匹配（409）
     */
    @Transactional
    public void start(long requirementId, TransitionCommand command) {
        RequirementAccessGuard.RequirementAccess access = loadForTransition(requirementId, command);
        Requirement requirement = access.requirement();
        String operator = guard.operator();
        RequirementMutation mutation = requirement.start(operator, Instant.now());
        writeSupport.persist(access, mutation, command.version(),
                List.of(new RequirementStartedEvent(
                        guard.tenantId(),
                        requirementId,
                        requireProjectId(requirement),
                        mutation.requirement().updatedAt(),
                        operator)));
        writeSupport.audit(
                requirementId, "requirement.start", false, "asRole=" + access.auditRole());
    }

    /**
     * 完成（{@code IN_PROGRESS → DONE}）。
     *
     * <p><strong>跨聚合前置条件在调用聚合方法之前完成</strong>：子需求是别的聚合实例，
     * 聚合看不到它们，因此「所有子需求已终态」由
     * {@link RequirementHierarchyPolicy#requireChildrenDone} 在本方法里先校验。
     * 顺序仍是「先校验、后副作用」——若先改状态再检查，
     * 检查失败时状态已经落库（异常被吞掉时尤其危险）。
     *
     * <p>失败时错误响应<strong>只有错误码与计数</strong>，「哪几个子需求没完成」由
     * {@code GET /api/v1/requirements/{id}/unfinished-children} 提供
     * （契约 §4.6 的建议改法：Core 的 {@code Result.failure} 不支持带 {@code data}）。
     *
     * @param requirementId 需求标识
     * @param command       流转命令
     * @throws NexoraException 不可见（404）／已归档（409）／角色不足（403）／
     *                         状态非法（409）／子需求未完成（409）／版本不匹配（409）
     */
    @Transactional
    public void complete(long requirementId, TransitionCommand command) {
        long tenantId = guard.tenantId();
        String operator = guard.operator();
        RequirementAccessGuard.RequirementAccess access =
                loadForTransition(requirementId, command);
        Requirement requirement = access.requirement();
        hierarchyPolicy.requireChildrenDone(
                requirementRepository.findNotDoneChildren(tenantId, requirementId));
        RequirementMutation mutation = requirement.complete(operator, Instant.now());
        writeSupport.persist(access, mutation, command.version(),
                List.of(new RequirementCompletedEvent(
                        tenantId,
                        requirementId,
                        requireProjectId(requirement),
                        mutation.requirement().completedAt(),
                        operator)));
        writeSupport.audit(
                requirementId, "requirement.complete", false, "asRole=" + access.auditRole());
    }

    /**
     * 重开（{@code DONE → IN_PROGRESS}，<strong>高危</strong>，需二次确认）。
     *
     * <p>副作用是<strong>清空 {@code completedAt}</strong>：库层
     * {@code ck_requirement_completed_consistency} 是双向蕴含，非 {@code DONE}
     * 就不能有完成时间。它是「完成」这一历史事实的撤销，因此要确认。
     *
     * @param requirementId 需求标识
     * @param command       重开命令
     * @throws NexoraException 不可见（404）／已归档（409）／角色不足（403）／
     *                         未确认（428）／状态非法（409）／版本不匹配（409）
     */
    @Transactional
    public void reopen(long requirementId, ReopenRequirementCommand command) {
        String operator = guard.operator();
        if (command == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "重开请求不能为空");
        }
        RequirementAccessGuard.RequirementAccess access =
                guard.requireWritableRequirement(requirementId, ProjectRole.MEMBER);
        Requirement requirement = access.requirement();
        writeSupport.requireVersion(requirement, command.version());
        CommandSupport.requireConfirmed(Boolean.TRUE.equals(command.confirmed()), "重开需求");

        RequirementMutation mutation = requirement.reopen(operator, Instant.now());
        writeSupport.persist(access, mutation, command.version(),
                writeSupport.updatedEvent(mutation, operator));
        writeSupport.audit(requirementId, "requirement.reopen", true, "asRole=" + access.auditRole());
    }

    /**
     * 取消（六态 → {@code CANCELLED}，<strong>高危</strong>，支持级联）。
     *
     * <p>对应契约 §4.7。顺序<strong>不可调换</strong>：
     * 先校验「父是否可取消」→ 落库父 → 才去动子需求。
     * 反过来会出现「子被改了但父校验失败」——而子需求的改动可能已经落库
     * （事务边界写错或用了 {@code REQUIRES_NEW} 时尤其危险）。
     *
     * <p><strong>级联逐条走聚合方法，不用 {@code updateStatusBatch}</strong>：
     * 该仓储方法在持久化层<strong>抛 {@code UnsupportedOperationException}</strong>
     * ——库层 {@code ck_requirement_cancelled_reason} 要求
     * {@code status = 'CANCELLED'} 时 {@code cancelled_reason} 非空，
     * 而它的签名里没有理由参数。逐条 {@code cancel(...)} 同时满足
     * 「理由必填」「逐条写变更记录与审计」两条要求。
     *
     * @param requirementId 需求标识
     * @param command       取消命令
     * @return 取消结果（含级联数量）
     * @throws NexoraException 不可见（404）／已归档（409）／角色不足（403）／
     *                         未确认（428）／未填理由（400）／状态非法（409）／版本不匹配（409）
     */
    @Transactional
    public RequirementCancelView cancel(long requirementId, CancelRequirementCommand command) {
        long tenantId = guard.tenantId();
        String operator = guard.operator();
        if (command == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "取消请求不能为空");
        }
        RequirementAccessGuard.RequirementAccess access =
                guard.requireWritableRequirement(requirementId, ProjectRole.MEMBER);
        Requirement requirement = access.requirement();
        writeSupport.requireVersion(requirement, command.version());
        CommandSupport.requireConfirmed(Boolean.TRUE.equals(command.confirmed()), "取消需求");
        CancelReason reason = new CancelReason(command.cancelReason());

        Instant now = Instant.now();
        RequirementMutation mutation = requirement.cancel(reason, operator, now);
        if (!requirementRepository.update(mutation.requirement(), command.version())) {
            throw writeSupport.concurrent();
        }
        writeSupport.appendChangeLog(access, requirementId, mutation.changeSet(), operator);
        writeSupport.audit(requirementId, "requirement.cancel", true,
                "cascadeCancel=" + Boolean.TRUE.equals(command.cascadeCancel())
                        + ", asRole=" + access.auditRole());

        int cascaded = Boolean.TRUE.equals(command.cascadeCancel())
                ? cascadeCancel(tenantId, requirement, reason, operator, access, now)
                : 0;
        writeSupport.publish(
                List.of(new RequirementCancelledEvent(
                        tenantId,
                        requirementId,
                        requirement.projectId(),
                        mutation.requirement().cancelledAt(),
                        cascaded,
                        operator)));
        return new RequirementCancelView(
                requirementId,
                mutation.requirement().status().name(),
                mutation.requirement().cancelledAt(),
                mutation.requirement().cancelledReason(),
                cascaded,
                command.version() + 1);
    }

    // ── 内部 ─────────────────────────────────────────────────────────────

    /**
     * 级联取消未终态的后代（同事务，逐条写变更记录与审计）。
     *
     * <p><strong>并发下被跳过而不是让整次取消失败</strong>：某条后代可能已被别人
     * 改成终态，此时它的乐观锁不匹配。跳过与 {@code updateStatusBatch} 的
     * 「只更新处于 {@code from} 状态的行」语义一致，且不会让一次合法取消
     * 因为别人的并发操作而整体回滚。
     *
     * @param tenantId 租户标识
     * @param root     被取消的需求（子树根）
     * @param reason   取消理由（与父共用）
     * @param operator 操作人
     * @param access   父需求的访问上下文（身份名与员工标识与父一致）
     * @param now      操作时间
     * @return 实际被级联取消的后代数量
     */
    private int cascadeCancel(
            long tenantId,
            Requirement root,
            CancelReason reason,
            String operator,
            RequirementAccessGuard.RequirementAccess access,
            Instant now) {
        int cascaded = 0;
        for (Requirement descendant
                : requirementRepository.findSubtree(tenantId, root.subtreePrefix(), false)) {
            if (descendant.status().readOnly()) {
                continue;
            }
            RequirementMutation mutation = descendant.cancel(reason, operator, now);
            if (!requirementRepository.update(mutation.requirement(), descendant.version())) {
                continue;
            }
            writeSupport.appendChangeLog(access, descendant.id(), mutation.changeSet(), operator);
            writeSupport.audit(descendant.id(), "requirement.cancel-cascade", true,
                    "cascadeFrom=" + root.id() + ", asRole=" + access.auditRole());
            cascaded++;
        }
        return cascaded;
    }

    /**
     * 加载需求并校验乐观锁版本（普通流转动作的公共前置）。
     *
     * @param requirementId 需求标识
     * @param command       流转命令
     * @return 需求 + 访问上下文
     * @throws NexoraException 请求体缺失（400）／不可见（404）／已归档（409）／
     *                         角色不足（403）／版本不匹配（409）
     */
    private RequirementAccessGuard.RequirementAccess loadForTransition(
            long requirementId, TransitionCommand command) {
        if (command == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "请求体不能为空");
        }
        RequirementAccessGuard.RequirementAccess access =
                guard.requireWritableRequirement(requirementId, ProjectRole.MEMBER);
        writeSupport.requireVersion(access.requirement(), command.version());
        return access;
    }

    /**
     * 取需求的项目标识，缺失时抛业务错误。
     *
     * <p>供「事件里 {@code projectId} 是原始类型」的动作使用：那些动作在契约里
     * 都要求项目非空（提交 / 批准 / 开始 / 完成），而聚合已经先校验过。
     * 这里再取一次是为了让「事件构造需要一个 {@code long}」这件事不必用
     * {@code projectId()} 的空值装箱——若聚合的校验被绕过，这里会立刻暴露。
     *
     * @param requirement 需求
     * @return 项目标识
     * @throws NexoraException 需求未关联项目
     */
    private long requireProjectId(Requirement requirement) {
        if (requirement.projectId() == null) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_PROJECT_REQUIRED, "提交前必须关联项目");
        }
        return requirement.projectId();
    }
}

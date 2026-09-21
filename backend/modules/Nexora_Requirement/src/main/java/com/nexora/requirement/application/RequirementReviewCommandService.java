package com.nexora.requirement.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.api.EmployeeSnapshot;
import com.nexora.requirement.application.command.ApproveRequirementCommand;
import com.nexora.requirement.application.command.RejectRequirementCommand;
import com.nexora.requirement.domain.RequirementErrorCode;
import com.nexora.requirement.domain.event.RequirementApprovedEvent;
import com.nexora.requirement.domain.event.RequirementRejectedEvent;
import com.nexora.requirement.domain.model.ProjectRole;
import com.nexora.requirement.domain.model.RejectReason;
import com.nexora.requirement.domain.model.Requirement;
import com.nexora.requirement.domain.model.RequirementMutation;
import com.nexora.requirement.domain.service.RequirementReviewPolicy;
import com.nexora.requirement.infrastructure.OrganizationFacadeAdapter;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 需求评审决策写用例（批准 / 驳回，含四眼原则的唯一例外通道）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.4。它与
 * {@link RequirementTransitionService} 刻意分开：
 *
 * <table border="1">
 *   <caption>为什么评审单独成类</caption>
 *   <tr><th>项</th><th>流转服务</th><th>本类</th></tr>
 *   <tr><td>动作性质</td><td>推进流程（提交 / 开始 / 完成 / 取消）</td>
 *       <td><strong>决策</strong>（批准会消耗研发资源、驳回会终止推进）</td></tr>
 *   <tr><td>内控规则</td><td>无</td>
 *       <td><strong>四眼原则</strong>（{@code 02-domain-model.md} §3.4）与其
 *           唯一例外「治理者代批」（§3.5）</td></tr>
 *   <tr><td>额外依赖</td><td>无</td>
 *       <td>M02（判定创建者是否已离职）——这是本模块唯一会读组织模块的
 *           <strong>状态流转</strong>路径</td></tr>
 *   <tr><td>审计高危</td><td>仅 {@code cancel} / {@code reopen}</td>
 *       <td><strong>两个都高危</strong>（{@code approve} / {@code approve-as-governor}；
 *           {@code reject} 非高危但仍是决策）</td></tr>
 * </table>
 *
 * <p>分开的收益是「内控规则的代码位置」变成一个可以用类名回答的问题：
 * 审查四眼原则只需要读这一个文件。
 */
@Service
public class RequirementReviewCommandService {

    private final RequirementAccessGuard guard;
    private final RequirementReviewPolicy reviewPolicy;
    private final OrganizationFacadeAdapter organizationAdapter;
    private final RequirementWriteSupport writeSupport;

    /**
     * 构造服务。
     *
     * @param guard               需求访问守卫
     * @param reviewPolicy        评审策略（四眼原则的唯一实现）
     * @param organizationAdapter M02 适配器（创建者离职判定）
     * @param writeSupport        公共落库与留痕动作
     */
    public RequirementReviewCommandService(
            RequirementAccessGuard guard,
            RequirementReviewPolicy reviewPolicy,
            OrganizationFacadeAdapter organizationAdapter,
            RequirementWriteSupport writeSupport) {
        this.guard = guard;
        this.reviewPolicy = reviewPolicy;
        this.organizationAdapter = organizationAdapter;
        this.writeSupport = writeSupport;
    }

    /**
     * 批准（{@code SUBMITTED} / {@code REVIEWING → APPROVED}，<strong>高危</strong>）。
     *
     * <p>四眼原则必须在任何副作用<strong>之前</strong>校验；唯一的例外通道是
     * 「治理者代批」（{@link #requireGovernorApproval}）。
     *
     * <p>{@code asGovernor} <strong>必须显式传 {@code true}</strong> 才能走代批路径：
     * 「不提供自动判断」让「我知道我在绕过四眼原则」成为一个有意识的操作。
     *
     * @param requirementId 需求标识
     * @param command       批准命令
     * @throws NexoraException 不可见（404）／已归档（409）／角色不足（403）／
     *                         自批（403）／未确认（428）／状态非法（409）／
     *                         版本不匹配（409）／M02 不可用（503）
     */
    @Transactional
    public void approve(long requirementId, ApproveRequirementCommand command) {
        long tenantId = guard.tenantId();
        String operator = guard.operator();
        if (command == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "批准请求不能为空");
        }
        RequirementAccessGuard.RequirementAccess access =
                guard.requireWritableRequirement(requirementId, ProjectRole.MEMBER);
        Requirement requirement = access.requirement();
        writeSupport.requireVersion(requirement, command.version());
        boolean asGovernor = Boolean.TRUE.equals(command.asGovernor());
        if (asGovernor) {
            requireGovernorApproval(requirement, access, command);
        } else {
            reviewPolicy.requireCanReview(requirement, access.actor());
        }

        RequirementMutation mutation = requirement.approve(operator, Instant.now());
        writeSupport.persist(access, mutation, command.version(),
                List.of(new RequirementApprovedEvent(
                        tenantId,
                        requirementId,
                        requireProjectId(requirement),
                        requirement.code().value(),
                        requirement.title().value(),
                        requirement.requirementType().name(),
                        requirement.priority() == null ? null : requirement.priority().code(),
                        requirement.ownerEmployeeId(),
                        mutation.requirement().approvedAt(),
                        asGovernor,
                        operator)));
        writeSupport.audit(requirementId,
                asGovernor ? "requirement.approve-as-governor" : "requirement.approve",
                true,
                "asGovernor=" + asGovernor + ", asRole=" + access.auditRole());
    }

    /**
     * 驳回（{@code SUBMITTED} / {@code REVIEWING → REJECTED}）。
     *
     * <p><strong>理由全文不进审计明细</strong>（可能含对个人的评价）：
     * 审计只记「填了理由」这个事实。理由存在 {@code requirement.reject_reason} 里，
     * 受需求可见性约束。
     *
     * <p>驳回<strong>不是高危</strong>：它是<strong>可逆的</strong>
     * （{@code REJECTED → SUBMITTED} 是合法流转，即 {@code resubmit}），
     * 且它不消耗资源（反而阻止资源被消耗）（{@code 05-permission-matrix.md} §3.4）。
     *
     * @param requirementId 需求标识
     * @param command       驳回命令
     * @throws NexoraException 不可见（404）／已归档（409）／角色不足（403）／
     *                         自批（403）／未填理由（400）／状态非法（409）／版本不匹配（409）
     */
    @Transactional
    public void reject(long requirementId, RejectRequirementCommand command) {
        String operator = guard.operator();
        if (command == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "驳回请求不能为空");
        }
        RequirementAccessGuard.RequirementAccess access =
                guard.requireWritableRequirement(requirementId, ProjectRole.MEMBER);
        Requirement requirement = access.requirement();
        writeSupport.requireVersion(requirement, command.version());
        reviewPolicy.requireCanReview(requirement, access.actor());

        RejectReason reason = new RejectReason(command.rejectReason());
        RequirementMutation mutation = requirement.reject(reason, operator, Instant.now());
        writeSupport.persist(access, mutation, command.version(),
                List.of(new RequirementRejectedEvent(
                        guard.tenantId(),
                        requirementId,
                        mutation.requirement().updatedAt(),
                        operator)));
        writeSupport.audit(requirementId, "requirement.reject", false,
                "reasonProvided=true, asRole=" + access.auditRole());
    }

    // ── 内部 ─────────────────────────────────────────────────────────────

    /**
     * 治理者代批的前置校验（四眼原则的唯一例外通道）。
     *
     * <p>四个条件<strong>必须全部满足</strong>（{@code 02-domain-model.md} §3.5）：
     * ① 是治理者（数据范围 {@code ALL}）；② 是创建者本人（否则不需要代批）；
     * ③ 创建者<strong>已离职</strong>；④ 显式二次确认。
     *
     * <p><strong>「创建者已离职」的判定必须走
     * {@link OrganizationFacadeAdapter#isResigned}</strong>：M02 的
     * {@code status} 取值是 {@code PENDING / ACTIVE / RESIGNED / DISABLED}
     * ——<strong>没有 {@code INACTIVE}</strong>。写错会让例外通道永不触发、
     * 需求被永久卡在评审环节且<strong>无任何报错</strong>
     * （{@code 10-open-questions.md} §6 E2 已查证）。
     *
     * <p>M02 不可用时抛 503（契约 §4.4 的最后一行）：拿不到在职状态就
     * <strong>不能</strong>证明「创建者已离职」，而放行等于无条件绕过内控规则。
     *
     * @param requirement 需求
     * @param access      访问上下文
     * @param command     批准命令
     * @throws NexoraException 非治理者（403）／非创建者（403）／未确认（428）／
     *                         创建者未离职（403）／M02 不可用（503）
     */
    private void requireGovernorApproval(
            Requirement requirement,
            RequirementAccessGuard.RequirementAccess access,
            ApproveRequirementCommand command) {
        if (!access.actor().governor()) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_SELF_REVIEW_FORBIDDEN,
                    "只有治理者（数据范围不受限）可以使用代批路径");
        }
        CommandSupport.requireConfirmed(Boolean.TRUE.equals(command.confirmed()), "治理者代批需求");
        if (!reviewPolicy.isSelfReview(requirement, access.actor())) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_SELF_REVIEW_FORBIDDEN,
                    "当前操作人不是该需求的创建者，不需要走代批路径");
        }
        Long creatorEmployeeId = requirement.createdByEmployeeId();
        if (creatorEmployeeId == null) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_SELF_REVIEW_FORBIDDEN,
                    "创建者没有员工档案，无法判定其是否已离职，不能代批");
        }
        organizationAdapter.requireAvailable();
        EmployeeSnapshot creator = organizationAdapter
                .requireEmployee(guard.tenantId(), creatorEmployeeId)
                .orElse(null);
        if (!organizationAdapter.isResigned(creator)) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_SELF_REVIEW_FORBIDDEN,
                    "创建者尚未离职，不能代批自己创建的需求（员工 " + creatorEmployeeId + "）");
        }
    }

    /**
     * 取需求的项目标识，缺失时抛业务错误。
     *
     * <p>{@code RequirementApprovedEvent} 的 {@code projectId} 是原始类型，
     * 而契约要求「批准前必须关联项目」（聚合已先校验）。这里再取一次是为了让
     * 事件构造不必用空值装箱——若聚合的校验被绕过，这里会立刻暴露。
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

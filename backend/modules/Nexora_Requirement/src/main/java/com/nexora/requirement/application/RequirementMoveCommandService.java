package com.nexora.requirement.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.requirement.application.command.MoveRequirementCommand;
import com.nexora.requirement.application.query.RequirementMoveView;
import com.nexora.requirement.domain.event.RequirementMovedEvent;
import com.nexora.requirement.domain.model.ProjectRole;
import com.nexora.requirement.domain.model.Requirement;
import com.nexora.requirement.domain.model.RequirementMutation;
import com.nexora.requirement.domain.model.RequirementPath;
import com.nexora.requirement.domain.repository.RequirementRepository;
import com.nexora.requirement.domain.service.HierarchyCheckResult;
import com.nexora.requirement.domain.service.RequirementHierarchyPolicy;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 需求移动写用例（改父，<strong>高危</strong>，需二次确认）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.5。它与「改字段」刻意分开成两个服务：
 * 移动会<strong>批量改后代的 {@code path} 与 {@code depth}</strong>，
 * 影响面是一棵子树而不是一条数据（{@code 05-permission-matrix.md} §3.2 的
 * 理由 4：「与改标题的风险等级差一个数量级」）。分开放之后，
 * 「移动的批量副作用」这件事有一个唯一的代码位置可以审查。
 *
 * <p><strong>顺序不可调换</strong>：
 *
 * <pre>
 * 层级校验（环 / 树深 / 跨项目 / 子数上限）
 *   → 聚合改字段（parent_id / path / depth）
 *   → 落库自身
 *   → 批量改后代 path 与 depth
 *   → 变更记录 → 审计 → 事件
 * </pre>
 *
 * <p><strong>{@code affectedDescendants} 来自批量更新的影响行数</strong>：
 * 它是「被一并移动的后代数」的唯一可信来源——在 Java 里数子树会与 SQL 的
 * 匹配条件分叉（{@code path LIKE '前缀%'} 与内存里的前缀比较在边界上不等价）。
 * 没有它，用户只会看到「移动成功」而库里已有若干行被改了。
 *
 * <p><strong>「新父与当前父相同」返回 400</strong>：契约未定义该场景，
 * 而 {@code RequirementMovedEvent} 明确禁止「新旧父相同」（构造器抛
 * {@code IllegalArgumentException}）。当作成功会让事件发布变成一个 500，
 * 因此显式拒绝——这也符合「移动必须明确目标」的语义。
 *
 * <p><strong>不写 {@code updateStatusBatch} 之类的批量路径</strong>：
 * 移动只改 {@code path} / {@code depth}，而仓储为此提供了专门的
 * {@code updatePathPrefix}（原生 SQL 做前缀替换 + 深度偏移），
 * 它同时递增 {@code version}，因此并发的字段更新不会与移动互相覆盖。
 */
@Service
public class RequirementMoveCommandService {

    private final RequirementAccessGuard guard;
    private final RequirementRepository requirementRepository;
    private final RequirementHierarchyPolicy hierarchyPolicy;
    private final RequirementWriteSupport writeSupport;

    /**
     * 构造服务。
     *
     * @param guard                 需求访问守卫
     * @param requirementRepository 需求仓储（子数 / 子树高度 / 批量改路径）
     * @param hierarchyPolicy       层级策略（环 / 树深 / 跨项目 / 子数上限的唯一实现）
     * @param writeSupport          公共落库与留痕动作
     */
    public RequirementMoveCommandService(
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
     * 移动需求（改父，<strong>高危</strong>，需二次确认）。
     *
     * @param requirementId 需求标识
     * @param command       移动命令
     * @return 移动结果
     * @throws NexoraException 未确认（428）／目标未提供或与当前父相同（400）／
     *                         不可见（404）／已归档（409）／角色不足（403）／
     *                         层级非法（409）／版本不匹配（409）
     */
    @Transactional
    public RequirementMoveView move(long requirementId, MoveRequirementCommand command) {
        long tenantId = guard.tenantId();
        String operator = guard.operator();
        if (command == null || !command.parentProvided()) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "必须显式提供 parentProvided（表示是否要修改父需求）；"
                            + "若为 true，newParentId 可为 null 以提升为根");
        }
        RequirementAccessGuard.RequirementAccess access =
                guard.requireWritableRequirement(requirementId, ProjectRole.MEMBER);
        Requirement requirement = access.requirement();
        writeSupport.requireVersion(requirement, command.version());
        CommandSupport.requireConfirmed(Boolean.TRUE.equals(command.confirmed()), "移动需求");

        Long newParentId = command.newParentId();
        if (Objects.equals(requirement.parentId(), newParentId)) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "新父与当前父相同，无需移动");
        }
        Requirement newParent = null;
        int childCount = 0;
        if (newParentId != null) {
            newParent = guard.requireVisibleRequirement(newParentId);
            childCount = requirementRepository.countChildren(tenantId, newParentId);
        }
        HierarchyCheckResult check = hierarchyPolicy.checkMove(
                requirement,
                newParentId,
                newParent,
                childCount,
                requirementRepository.subtreeHeight(tenantId, requirement.path()));
        if (!check.ok()) {
            throw new NexoraException(check.errorCode(), check.message());
        }

        int newDepth = check.newDepth();
        RequirementPath newPath = newParent == null
                ? RequirementPath.root(requirement.id())
                : RequirementPath.childOf(newParent.path(), requirement.id());
        RequirementMutation mutation =
                requirement.move(newParentId, newPath, newDepth, operator, Instant.now());
        if (!requirementRepository.update(mutation.requirement(), command.version())) {
            throw writeSupport.concurrent();
        }
        int affected = requirementRepository.updatePathPrefix(
                tenantId,
                requirement.path().subtreePrefix(),
                newPath.subtreePrefix(),
                newDepth - requirement.depth(),
                requirement.id());
        writeSupport.appendChangeLog(access, requirementId, mutation.changeSet(), operator);
        writeSupport.audit(requirementId, "requirement.move", true,
                "oldParent=" + requirement.parentId() + ", newParent=" + newParentId
                        + ", affectedDescendants=" + affected
                        + ", asRole=" + access.auditRole());
        writeSupport.publish(
                List.of(new RequirementMovedEvent(
                        tenantId,
                        requirementId,
                        requirement.projectId(),
                        requirement.parentId(),
                        newParentId,
                        affected,
                        operator,
                        Instant.now())));
        return new RequirementMoveView(
                requirementId, newParentId, newPath.value(), newDepth, affected,
                command.version() + 1);
    }
}

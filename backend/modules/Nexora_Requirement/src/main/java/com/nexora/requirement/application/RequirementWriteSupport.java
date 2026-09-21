package com.nexora.requirement.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.requirement.domain.RequirementErrorCode;
import com.nexora.requirement.domain.event.RequirementUpdatedEvent;
import com.nexora.requirement.domain.model.ChangeSet;
import com.nexora.requirement.domain.model.Requirement;
import com.nexora.requirement.domain.model.RequirementMutation;
import com.nexora.requirement.domain.repository.RequirementChangeLogRepository;
import com.nexora.requirement.domain.repository.RequirementRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * 需求写用例的公共落库与留痕动作（<strong>「同一规则只能有一个可信实现」的载体</strong>）。
 *
 * <p>它承载三条横切约束，被 {@link RequirementCommandService}（创建 / 更新 / 移动）与
 * {@link RequirementTransitionService}（9 个状态动作）共用：
 *
 * <table border="1">
 *   <caption>三条横切约束</caption>
 *   <tr><th>约束</th><th>落地</th></tr>
 *   <tr><td>审计调用点在持久化<strong>之后</strong></td>
 *       <td>{@link #persist} 先 {@code update} 再发事件，{@link #audit} 由调用方在
 *           {@code persist} 返回后调用——避免「审计说改了、实际没改」</td></tr>
 *   <tr><td>审计明细不含敏感值</td>
 *       <td>本类不拼 detail，只规定形状（{@code asRole} 必填）。<strong>正文、
 *           自定义字段取值、驳回与取消理由全文</strong>一律不进 detail</td></tr>
 *   <tr><td>乐观锁失败必须显式失败</td>
 *       <td>{@link #concurrent()} 是「版本不匹配」的唯一异常构造点，
 *           两处服务不再各拼一份文案</td></tr>
 * </table>
 *
 * <p><strong>为什么抽成一个类而不是继承</strong>：Java 单继承会让两个服务无法同时
 * 复用；而把这几段逻辑各写一遍必然分叉——最典型的是「先 update 再写变更记录」
 * 的顺序，反过来写会在乐观锁冲突时留下一条「说了但没发生」的变更记录。
 *
 * <p><strong>它不是 {@code *Service.java}</strong>：不承载用例，只承载用例之间的
 * 公共动作；因此不参与「Service 不超过 500 行」的门禁——那条门禁约束的是
 * 「一个用例服务是否承担了太多职责」，而本类刻意承担的是「两个服务共用的动作」。
 */
@Component
public class RequirementWriteSupport {

    /** 审计资源类型（本模块的审计资源名，与模块短名一致）。 */
    public static final String RESOURCE_TYPE = "requirement";

    private final RequirementAccessGuard guard;
    private final RequirementRepository requirementRepository;
    private final RequirementChangeLogRepository changeLogRepository;
    private final AuditEventPublisher auditPublisher;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 构造公共动作载体。
     *
     * @param guard                 需求访问守卫（租户标识与操作人的来源）
     * @param requirementRepository 需求仓储
     * @param changeLogRepository   变更记录仓储
     * @param auditPublisher        审计发布器
     * @param eventPublisher        领域事件发布器
     */
    public RequirementWriteSupport(
            RequirementAccessGuard guard,
            RequirementRepository requirementRepository,
            RequirementChangeLogRepository changeLogRepository,
            AuditEventPublisher auditPublisher,
            ApplicationEventPublisher eventPublisher) {
        this.guard = guard;
        this.requirementRepository = requirementRepository;
        this.changeLogRepository = changeLogRepository;
        this.auditPublisher = auditPublisher;
        this.eventPublisher = eventPublisher;
    }

    /**
     * 落库 + 写变更记录 + 发领域事件。
     *
     * <p><strong>顺序不可调换</strong>：先 {@code update} 再写变更记录与发事件。
     * 若先写变更记录，更新失败（乐观锁冲突）时会留下一条「说了但没发生」的记录；
     * 若先发事件，订阅方可能在数据还没落库时就收到了通知。
     *
     * <p>变更集为空时<strong>不写记录</strong>：仓储层也会再判一次空
     * （{@code append} 的第一行），但这里显式跳过可以省掉一次跨层调用。
     *
     * @param access          访问上下文
     * @param mutation        聚合变更结果
     * @param expectedVersion 期望版本（加载时的值）
     * @param events          要发布的领域事件（可为 {@code null} 或空）
     * @throws NexoraException 版本不匹配（409）
     */
    public void persist(
            RequirementAccessGuard.RequirementAccess access,
            RequirementMutation mutation,
            long expectedVersion,
            List<Object> events) {
        Requirement saved = mutation.requirement();
        if (!requirementRepository.update(saved, expectedVersion)) {
            throw concurrent();
        }
        appendChangeLog(access, saved.id(), mutation.changeSet(), guard.operator());
        publish(events);
    }

    /**
     * 发布领域事件（空列表直接跳过）。
     *
     * @param events 要发布的事件
     */
    public void publish(List<Object> events) {
        if (events != null && !events.isEmpty()) {
            CommandSupport.publish(eventPublisher, events);
        }
    }

    /**
     * 写变更记录（空变更集直接跳过）。
     *
     * @param access        访问上下文（身份名与员工标识的来源）
     * @param requirementId 需求标识
     * @param changeSet     变更集
     * @param operator      操作人账号标识
     */
    public void appendChangeLog(
            RequirementAccessGuard.RequirementAccess access,
            long requirementId,
            ChangeSet changeSet,
            String operator) {
        if (changeSet == null || changeSet.isEmpty()) {
            return;
        }
        changeLogRepository.append(
                guard.tenantId(),
                requirementId,
                changeSet,
                operator,
                access.actor().employeeId(),
                access.auditRole(),
                Instant.now());
    }

    /**
     * 构造「没有专属事件」的动作所使用的 {@code RequirementUpdatedEvent}。
     *
     * <p>{@code com.nexora.requirement.domain.event} 只有 12 个事件，
     * <strong>没有</strong> review-started 与 reopened。硬造一个事件会往跨模块契约里
     * 加一个没有订阅方的东西，因此这两个动作发携带变更字段名的
     * {@code RequirementUpdatedEvent}。
     *
     * @param mutation 聚合变更结果
     * @param operator 操作人
     * @return 单元素事件列表
     */
    public List<Object> updatedEvent(RequirementMutation mutation, String operator) {
        List<String> changedFields = mutation.changeSet().changes().stream()
                .map(ChangeSet.FieldChange::fieldName)
                .toList();
        return List.of(new RequirementUpdatedEvent(
                guard.tenantId(),
                mutation.requirement().id(),
                changedFields,
                operator,
                Instant.now()));
    }

    /**
     * 审计一条需求写操作。
     *
     * <p>调用点必须在持久化<strong>之后</strong>。
     *
     * @param requirementId 需求标识
     * @param action        审计动作名（{@code 01-module-design.md} §10 的清单）
     * @param highRisk      是否高危
     * @param detail        明细（<strong>不得含敏感值</strong>，必须含 {@code asRole}）
     */
    public void audit(long requirementId, String action, boolean highRisk, String detail) {
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, action, String.valueOf(requirementId),
                highRisk, detail);
    }

    /**
     * 校验乐观锁版本。
     *
     * @param requirement 需求
     * @param version     请求携带的版本
     * @throws NexoraException 缺失（400）／不匹配（409）
     */
    public void requireVersion(Requirement requirement, Long version) {
        if (version == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "必须提供 version（乐观锁）");
        }
        if (requirement.version() != version) {
            throw concurrent();
        }
    }

    /**
     * 构造并发冲突异常。
     *
     * @return 异常
     */
    public NexoraException concurrent() {
        return new NexoraException(
                RequirementErrorCode.REQUIREMENT_CONCURRENT_MODIFICATION,
                "需求已被他人修改，请刷新后重试");
    }
}

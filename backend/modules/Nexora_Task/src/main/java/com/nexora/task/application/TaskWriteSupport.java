package com.nexora.task.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.task.domain.TaskErrorCode;
import com.nexora.task.domain.event.TaskUpdatedEvent;
import com.nexora.task.domain.model.AsRole;
import com.nexora.task.domain.model.ChangeSet;
import com.nexora.task.domain.model.Task;
import com.nexora.task.domain.model.TaskMutation;
import com.nexora.task.domain.repository.TaskChangeLogRepository;
import com.nexora.task.domain.repository.TaskRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * 任务写用例的公共落库与留痕动作（<strong>「同一规则只能有一个可信实现」的载体</strong>）。
 *
 * <p>它承载三条横切约束，被 {@link TaskCommandService}（创建 / 更新 / 改类型 / 分配 /
 * 移动）与 {@link TaskTransitionService}（7 个状态动作）共用：
 *
 * <table border="1">
 *   <caption>三条横切约束</caption>
 *   <tr><th>约束</th><th>落地</th></tr>
 *   <tr><td>审计调用点在持久化<strong>之后</strong></td>
 *       <td>{@link #persist} 先 {@code update} 再发事件，{@link #audit} 由调用方在
 *           {@code persist} 返回后调用——避免「审计说改了、实际没改」</td></tr>
 *   <tr><td>审计明细不含敏感值</td>
 *       <td>本类不拼 detail，只规定形状（{@code asRole} 必填）。<strong>描述正文、
 *           评论正文、附件 storage_key、自定义字段取值、取消 / 重开理由全文</strong>
 *           一律不进 detail（{@code 01-module-design.md} §10.4）</td></tr>
 *   <tr><td>乐观锁失败必须显式失败</td>
 *       <td>{@link #concurrent()} 是「版本不匹配」的唯一异常构造点，
 *           各服务不再各拼一份文案</td></tr>
 * </table>
 *
 * <p><strong>为什么抽成一个类而不是继承</strong>：Java 单继承会让多个服务无法同时
 * 复用；而把这几段逻辑各写一遍必然分叉——最典型的是「先 update 再写变更记录」
 * 的顺序，反过来写会在乐观锁冲突时留下一条「说了但没发生」的变更记录。
 *
 * <p><strong>它不是 {@code *Service.java}</strong>：不承载用例，只承载用例之间的
 * 公共动作；因此不参与「Service 不超过 500 行」的门禁——那条门禁约束的是
 * 「一个用例服务是否承担了太多职责」，而本类刻意承担的是「多个服务共用的动作」。
 */
@Component
public class TaskWriteSupport {

    /** 审计资源类型（本模块的审计资源名，与模块短名一致）。 */
    public static final String RESOURCE_TYPE = "task";

    private final TaskAccessGuard guard;
    private final TaskRepository taskRepository;
    private final TaskChangeLogRepository changeLogRepository;
    private final AuditEventPublisher auditPublisher;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 构造公共动作载体。
     *
     * @param guard               任务访问守卫（租户标识与操作人的来源）
     * @param taskRepository      任务仓储
     * @param changeLogRepository 变更记录仓储
     * @param auditPublisher      审计发布器
     * @param eventPublisher      领域事件发布器
     */
    public TaskWriteSupport(
            TaskAccessGuard guard,
            TaskRepository taskRepository,
            TaskChangeLogRepository changeLogRepository,
            AuditEventPublisher auditPublisher,
            ApplicationEventPublisher eventPublisher) {
        this.guard = guard;
        this.taskRepository = taskRepository;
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
     * <p>变更集为空时<strong>不写记录</strong>（仓储层也会再判一次空）。
     *
     * @param access          访问上下文
     * @param mutation        聚合变更结果
     * @param expectedVersion 期望版本（加载时的值）
     * @param events          要发布的领域事件（可为 {@code null} 或空）
     * @throws NexoraException 版本不匹配（409）
     */
    public void persist(
            TaskAccessGuard.TaskAccess access,
            TaskMutation mutation,
            long expectedVersion,
            List<Object> events) {
        Task saved = mutation.task();
        if (!taskRepository.update(saved, expectedVersion)) {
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
     * @param access  访问上下文（身份名与员工标识的来源）
     * @param taskId  任务标识
     * @param changeSet 变更集
     * @param operator 操作人账号标识
     */
    public void appendChangeLog(
            TaskAccessGuard.TaskAccess access,
            long taskId,
            ChangeSet changeSet,
            String operator) {
        if (changeSet == null || changeSet.isEmpty()) {
            return;
        }
        changeLogRepository.append(
                guard.tenantId(),
                taskId,
                changeSet,
                operator,
                access.actor().employeeId(),
                AsRole.valueOf(access.auditRole()),
                Instant.now());
    }

    /**
     * 构造「没有专属事件」的动作所使用的 {@code TaskUpdatedEvent}。
     *
     * <p>{@code com.nexora.task.domain.event} 的 13 个事件里没有
     * 「改类型」「分配」「更新基本信息」的专属事件，因此这些动作发携带变更字段名的
     * {@code TaskUpdatedEvent}。硬造一个事件会往跨模块契约里加一个没有订阅方的东西。
     *
     * <p>⚠️⚠️ <b>内容没变时返回空列表（不发事件）</b> —— 契约
     * {@code 06-event-contract.md} §5.1 与决策 <b>D78</b> 明文要求
     * 「{@code PATCH} 但内容不变 → <b>0</b>（{@code ChangeSet} 为空 → {@code TaskUpdatedEvent} 不发）」。
     *
     * <p>⚠️ <b>2026-10-26 修（实测缺陷）</b>：本方法此前**无条件**返回单元素列表，
     * 于是「用**同样的值** PATCH」也会发一个 {@code changedFields=[]} 的
     * {@code TaskUpdatedEvent} —— 违反 §5.1 与 D78。
     * 领域层本来就正确（{@code Task.updateBasicInfo} 只在「值真的变了」时
     * 才 {@code changes.add(...)}），{@code ChangeSet.isEmpty()} 也**早就存在**，
     * <b>缺的只是调用方这一层判定</b>。⇒ 在本方法内补齐（两个调用点同时受益，
     * 且「同一规则只有一个可信实现」）。
     *
     * <p>⚠️ 空列表是**安全**的：{@link #publish(List)} 对空列表直接跳过。
     *
     * @param mutation 聚合变更结果
     * @return 事件列表；**内容无变化时为空列表**
     */
    public List<Object> updatedEvent(TaskMutation mutation) {
        if (mutation.changeSet().isEmpty()) {
            // ⚠️ 内容没变 ⇒ **不发**（§5.1 / D78）。空列表由 publish 跳过。
            return List.of();
        }
        List<String> changedFields = mutation.changeSet().changes().stream()
                .map(ChangeSet.FieldChange::fieldName)
                .toList();
        return List.of(new TaskUpdatedEvent(
                guard.tenantId(),
                mutation.task().id(),
                mutation.task().projectId(),
                changedFields,
                Instant.now()));
    }

    /**
     * 审计一条任务写操作。
     *
     * <p>调用点必须在持久化<strong>之后</strong>。
     *
     * @param taskId   任务标识
     * @param action   审计动作名（{@code 01-module-design.md} §10 的 23 项清单）
     * @param highRisk 是否高危
     * @param detail   明细（<strong>不得含敏感值</strong>，必须含 {@code asRole}）
     */
    public void audit(long taskId, String action, boolean highRisk, String detail) {
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, action, String.valueOf(taskId), highRisk, detail);
    }

    /**
     * 校验乐观锁版本。
     *
     * <p>版本不匹配时<strong>带回服务端最新的版本号与状态</strong>：这两个值本就在
     * 手上（{@code task} 是刚加载出来的），给出去可以让前端就地更新重试，
     * 而不是只能整页重载（{@code 07-ui-pages.md} §6.2 第 2 条）。
     *
     * @param task    任务（服务端当前状态）
     * @param version 请求携带的版本
     * @throws NexoraException 缺失（400）／不匹配（409，带最新版本号与状态）
     */
    public void requireVersion(Task task, Long version) {
        if (version == null) {
            throw new NexoraException(
                    TaskErrorCode.TASK_VERSION_MISSING, "写请求必须携带版本号（乐观锁）");
        }
        if (task.version() != version) {
            throw concurrent(task.version(), task.status().name());
        }
    }

    /**
     * 构造并发冲突异常（<strong>不携带数据</strong>）。
     *
     * <p>用于<strong>拿不到服务端最新状态</strong>的场合：带 {@code version} 条件的
     * {@code UPDATE} 影响 0 行时，冲突行已被别人改成什么样，本连接并不知道
     * （要么再查一次，要么只能让调用方刷新）。此时给不出可信的「最新版本号」——
     * <strong>编一个比不给更糟</strong>：前端会拿它重试，然后再次失败。
     *
     * <p>能拿到最新状态时改用 {@link #concurrent(long, String)}，见其说明。
     *
     * @return 异常
     */
    public NexoraException concurrent() {
        return new NexoraException(
                TaskErrorCode.TASK_VERSION_CONFLICT, "任务已被他人修改，请刷新后重试");
    }

    /**
     * 构造并发冲突异常，<strong>并带回服务端最新状态</strong>。
     *
     * <p>用于<strong>请求携带的版本与已知的服务端最新版本不一致</strong>的场合
     * （{@link #requireVersion}）：此时两个版本号都在手上，给出的「最新版本」是可信的，
     * 调用方可以就地更新并重试，不必整页重载。
     *
     * <p>这也是 {@code docs/OPEN-DECISIONS.md} O-16 落地后，M08 的 D46 所指缺口的修复点
     * （{@code 04-api-contract.md} §1.1 注 1 / {@code 07-ui-pages.md} §6.2 第 2 条）。
     *
     * <p><strong>返回的快照只含版本号与状态</strong>：失败响应不该顺带把整个任务
     * （含描述正文、自定义字段等调用方可能无权读的字段）交给调用方。
     *
     * @param currentVersion 服务端当前版本号
     * @param currentStatus  服务端当前状态
     * @return 异常
     */
    public NexoraException concurrent(long currentVersion, String currentStatus) {
        return new NexoraException(
                TaskErrorCode.TASK_VERSION_CONFLICT,
                "任务已被他人修改，当前版本为 " + currentVersion + "，请刷新后重试",
                new TaskConflictSnapshot(currentVersion, currentStatus));
    }

    /**
     * 版本冲突时返回给调用方的现状快照。
     *
     * <p>刻意<strong>不复用任务的对外 DTO</strong>：这是一个错误响应的 {@code data}，
     * 语义是「你手上的副本过期了，这是最新状态」，而不是一次任务查询。
     * 复用 DTO 会让「错误响应能拿到多少字段」随查询接口的演进而漂移，
     * 而其中很可能包含调用方读详情都不该看到的字段。
     *
     * @param version 服务端当前版本号
     * @param status  服务端当前状态
     */
    public record TaskConflictSnapshot(long version, String status) {
    }
}

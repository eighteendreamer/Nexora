package com.nexora.testcase.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.testcase.domain.TestCaseErrorCode;
import com.nexora.testcase.domain.event.TestCaseUpdatedEvent;
import com.nexora.testcase.domain.model.ChangeSet;
import com.nexora.testcase.domain.model.ChangeType;
import com.nexora.testcase.domain.model.TestCase;
import com.nexora.testcase.domain.model.TestCaseChangeLog;
import com.nexora.testcase.domain.repository.TestCaseChangeLogRepository;
import com.nexora.testcase.domain.repository.TestCaseRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * 用例写操作的公共落库与留痕动作（<strong>「同一规则只能有一个可信实现」的载体</strong>）。
 *
 * <p>它承载三条横切约束，被所有命令服务共用：
 *
 * <table border="1">
 *   <caption>三条横切约束</caption>
 *   <tr><th>约束</th><th>落地</th></tr>
 *   <tr><td>审计调用点在持久化<strong>之后</strong></td>
 *       <td>{@link #persist} 先 {@code updateWithVersion} 再写变更记录与发事件；
 *           {@link #audit} 由调用方在 {@code persist} 返回后调用——
 *           避免「审计说改了、实际没改」</td></tr>
 *   <tr><td>审计明细不含敏感值</td>
 *       <td>本类不拼 detail，只规定形状。<strong>用例正文（描述 / 前置条件 /
 *           预期结果）、步骤内容、附件 {@code storageKey}、版本 {@code snapshot}</strong>
 *           一律不进 detail（{@code 01-module-design.md} §10.4）</td></tr>
 *   <tr><td>乐观锁失败必须显式失败</td>
 *       <td>{@link #concurrent()} / {@link #concurrent(long, String)} 是
 *           「版本不匹配」的唯一异常构造点，各服务不再各拼一份文案</td></tr>
 * </table>
 *
 * <p><strong>为什么抽成一个类而不是继承</strong>（照抄 M08 的
 * {@code TaskWriteSupport}）：Java 单继承会让多个服务无法同时复用；
 * 而把这几段逻辑各写一遍必然分叉——最典型的是「先 update 再写变更记录」的顺序，
 * 反过来写会在乐观锁冲突时留下一条「说了但没发生」的变更记录。
 *
 * <p><strong>★ {@link #changeLogs} 是 {@code ChangeSet → 变更记录行} 的唯一转换点</strong>：
 * {@code changeType} 由 {@link ChangeType#fromFieldName} 决定，
 * 而「哪个字段名映射到哪个分类」这条规则<strong>只在那一处实现</strong>——
 * 若每个命令服务各自 {@code switch} 一遍，新增一个字段时必然漏改其中几处，
 * 而漏掉的那一处不会报错，只会让历史页的分类显示错误。
 */
@Component("testCaseWriteSupport")
public class TestCaseWriteSupport {

    /** 审计资源类型（本模块的审计资源名，与模块短名一致）。 */
    public static final String RESOURCE_TYPE = "testcase";

    private final TestCaseAccessGuard guard;
    private final TestCaseRepository testCaseRepository;
    private final TestCaseChangeLogRepository changeLogRepository;
    private final AuditEventPublisher auditPublisher;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 构造公共动作载体。
     *
     * @param guard               用例访问守卫（租户标识与操作人的来源）
     * @param testCaseRepository  用例仓储
     * @param changeLogRepository 变更记录仓储
     * @param auditPublisher      审计发布器
     * @param eventPublisher      领域事件发布器
     */
    public TestCaseWriteSupport(
            TestCaseAccessGuard guard,
            TestCaseRepository testCaseRepository,
            TestCaseChangeLogRepository changeLogRepository,
            AuditEventPublisher auditPublisher,
            ApplicationEventPublisher eventPublisher) {
        this.guard = guard;
        this.testCaseRepository = testCaseRepository;
        this.changeLogRepository = changeLogRepository;
        this.auditPublisher = auditPublisher;
        this.eventPublisher = eventPublisher;
    }

    /**
     * 落库 + 写变更记录 + 发领域事件。
     *
     * <p><strong>顺序不可调换</strong>：先 {@code updateWithVersion} 再写变更记录与发事件。
     * 若先写变更记录，更新失败（乐观锁冲突）时会留下一条「说了但没发生」的记录；
     * 若先发事件，订阅方可能在数据还没落库时就收到了通知。
     *
     * <p>变更集为空时<strong>不写记录</strong>（仓储层也会再判一次空）。
     *
     * @param testCase        用例（其 {@code version} 是期望的旧版本）
     * @param expectedVersion 期望版本（加载时的值）
     * @param events          要发布的领域事件（可为 {@code null} 或空）
     * @throws NexoraException 版本不匹配（409）
     */
    public void persist(TestCase testCase, long expectedVersion, List<Object> events) {
        TestCase saved = testCaseRepository.updateWithVersion(testCase)
                .orElseThrow(this::concurrent);
        appendChangeLog(saved);
        publish(events);
        // 写库成功后清空累积的变更集，避免同一聚合被复用（如「先改标题再改状态」
        // 合并成一次 UPDATE）时把上一次的变更重复写进变更记录
        saved.clearChangeSet();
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
     * 把聚合累积的变更集写成变更记录（<strong>空变更集直接跳过</strong>）。
     *
     * @param testCase 用例（携带 {@code changeSet}）
     */
    public void appendChangeLog(TestCase testCase) {
        List<TestCaseChangeLog> logs = changeLogs(testCase);
        if (!logs.isEmpty()) {
            changeLogRepository.appendAll(logs);
        }
    }

    /**
     * 把聚合累积的变更集转成变更记录行（<strong>唯一的转换点</strong>）。
     *
     * <p>{@code changeType} 由 {@link ChangeType#fromFieldName} 决定——
     * 「哪个字段名映射到哪个分类」只有那一处实现。
     *
     * @param testCase 用例（携带 {@code changeSet}）
     * @return 变更记录列表（空变更集时为空列表）
     */
    public List<TestCaseChangeLog> changeLogs(TestCase testCase) {
        ChangeSet changeSet = testCase.changeSet();
        if (changeSet == null || changeSet.isEmpty()) {
            return List.of();
        }
        Instant now = Instant.now();
        String operator = guard.operator();
        long tenantId = testCase.tenantId();
        List<TestCaseChangeLog> logs = new ArrayList<>(changeSet.changes().size());
        for (ChangeSet.FieldChange change : changeSet.changes()) {
            // ⚠️⚠️ 只有 UPDATED 携带 field_name（ChangeType.carriesFieldName 是唯一判据）。
            //    漏掉这个三元判断的后果**不是「字段名多写了一列」**：
            //    TestCaseChangeLog.append 会以 400 拒绝，于是**除「创建」外每一个写操作都失败**
            //    （状态流转 / 步骤 / 标签 / 关联需求与任务 / 改字段）。
            //    M07 的 RequirementChangeLogRepositoryImpl 与 M08 的
            //    TaskChangeLogRepositoryImpl 都有这一句 —— 本模块是唯一漏掉的。
            ChangeType changeType = ChangeType.fromFieldName(change.fieldName());
            logs.add(TestCaseChangeLog.append(
                    tenantId,
                    testCase.id(),
                    changeType,
                    changeType.carriesFieldName() ? change.fieldName() : null,
                    change.oldValue(),
                    change.newValue(),
                    operator,
                    now));
        }
        return logs;
    }

    /**
     * 构造「没有专属事件」的动作所使用的 {@code TestCaseUpdatedEvent}。
     *
     * <p>{@code com.nexora.testcase.domain.event} 的 10 个事件里没有
     * 「改标题」「改优先级」的专属事件，因此这些动作发携带变更字段名的
     * {@code TestCaseUpdatedEvent}。硬造一个事件会往跨模块契约里加一个没有订阅方的东西。
     *
     * <p>⚠️ <strong>只带字段名，不带旧值 / 新值</strong>
     * （{@code 06-event-contract.md} §3.4 禁令 1）：
     * 新值可能含用例正文（{@code precondition} 里的测试账号密码）。
     *
     * @param testCase 用例（携带 {@code changeSet}）
     * @return 单元素事件列表；空变更集时为空列表
     */
    public List<Object> updatedEvent(TestCase testCase) {
        ChangeSet changeSet = testCase.changeSet();
        if (changeSet == null || changeSet.isEmpty()) {
            return List.of();
        }
        List<String> changedFields = changeSet.changes().stream()
                .map(ChangeSet.FieldChange::fieldName)
                .toList();
        return List.of(new TestCaseUpdatedEvent(
                testCase.tenantId(),
                testCase.id(),
                testCase.projectId(),
                changedFields,
                Instant.now()));
    }

    /**
     * 审计一条用例写操作。
     *
     * <p>调用点必须在持久化<strong>之后</strong>。
     *
     * @param testCaseId 用例标识
     * @param action     审计动作名（{@code 01-module-design.md} §10.2 的 17 项清单）
     * @param highRisk   是否高危
     * @param detail     明细（<strong>不得含敏感值</strong>）
     */
    public void audit(long testCaseId, String action, boolean highRisk, String detail) {
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, action, String.valueOf(testCaseId), highRisk, detail);
    }

    /**
     * 审计一条测试项目 / 套件写操作（资源类型仍是 {@code testcase}）。
     *
     * @param resourceId 资源标识（测试项目 / 套件的 id）
     * @param action     审计动作名
     * @param highRisk   是否高危
     * @param detail     明细（<strong>不得含敏感值</strong>）
     */
    public void auditResource(long resourceId, String action, boolean highRisk, String detail) {
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, action, String.valueOf(resourceId), highRisk, detail);
    }

    /**
     * 校验乐观锁版本。
     *
     * <p>版本不匹配时<strong>带回服务端最新的版本号与状态</strong>：
     * 这两个值本就在手上（{@code testCase} 是刚加载出来的），
     * 给出去可以让前端就地更新重试，而不是只能整页重载。
     *
     * @param testCase 用例（服务端当前状态）
     * @param version  请求携带的版本
     * @throws NexoraException 不匹配（409，带最新版本号与状态）
     */
    public void requireVersion(TestCase testCase, Long version) {
        requireVersion(testCase.id(), version, testCase.version(), testCase.status().name());
    }

    /**
     * 校验乐观锁版本（<strong>不依赖用例类型</strong>，供测试项目 / 套件复用）。
     *
     * <p>⚠️ <strong>{@code version} 为 {@code null} 时<strong>跳过校验</strong></strong>：
     * 这与 M08 的 {@code requireVersion}（{@code null} 时抛 400）<strong>刻意不同</strong>——
     * M09 的契约里 {@code version} 由各端点的 DTO 用 {@code @NotNull} 约束
     * （缺它会先被参数校验拦下），因此走到这里为 {@code null} 只可能是
     * <strong>内部调用</strong>（例如归档动作由系统触发）。
     * 把它当成 400 会让内部调用无法复用本方法。
     *
     * @param resourceId     资源标识（仅用于日志与将来的扩展）
     * @param version        请求携带的版本，可为 {@code null}（跳过校验）
     * @param currentVersion 服务端当前版本
     * @param currentStatus  服务端当前状态（冲突快照用）
     * @throws NexoraException 不匹配（409，带最新版本号与状态）
     */
    public void requireVersion(
            long resourceId, Long version, long currentVersion, String currentStatus) {
        if (version != null && currentVersion != version) {
            throw concurrent(currentVersion, currentStatus);
        }
    }

    /**
     * 构造并发冲突异常（<strong>不携带数据</strong>）。
     *
     * <p>用于<strong>拿不到服务端最新状态</strong>的场合：带 {@code version} 条件的
     * {@code UPDATE} 影响 0 行时，冲突行已被别人改成什么样，本连接并不知道。
     * 此时给不出可信的「最新版本号」——<strong>编一个比不给更糟</strong>：
     * 前端会拿它重试，然后再次失败。
     *
     * @return 异常
     */
    public NexoraException concurrent() {
        return new NexoraException(
                TestCaseErrorCode.TEST_CASE_VERSION_CONFLICT,
                "用例已被他人修改，请刷新后重试");
    }

    /**
     * 构造并发冲突异常，<strong>并带回服务端最新状态</strong>。
     *
     * <p><strong>返回的快照只含版本号与状态</strong>：失败响应不该顺带把整个用例
     * （含描述、前置条件等调用方可能无权读的字段）交给调用方。
     *
     * @param currentVersion 服务端当前版本号
     * @param currentStatus  服务端当前状态
     * @return 异常
     */
    public NexoraException concurrent(long currentVersion, String currentStatus) {
        return new NexoraException(
                TestCaseErrorCode.TEST_CASE_VERSION_CONFLICT,
                "用例已被他人修改，当前版本为 " + currentVersion + "，请刷新后重试",
                new TestCaseConflictSnapshot(currentVersion, currentStatus));
    }

    /**
     * 版本冲突时返回给调用方的现状快照。
     *
     * <p>刻意<strong>不复用用例的对外 DTO</strong>：这是一个错误响应的 {@code data}，
     * 语义是「你手上的副本过期了，这是最新状态」，而不是一次用例查询。
     *
     * @param version 服务端当前版本号
     * @param status  服务端当前状态
     */
    public record TestCaseConflictSnapshot(long version, String status) {
    }
}

package com.nexora.testcase.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.testcase.application.command.CreateTestSuiteCommand;
import com.nexora.testcase.application.command.DeleteTestSuiteCommand;
import com.nexora.testcase.application.command.MoveTestSuiteCommand;
import com.nexora.testcase.application.command.UpdateTestSuiteCommand;
import com.nexora.testcase.application.query.DeletionImpactView;
import com.nexora.testcase.application.query.MoveSuiteView;
import com.nexora.testcase.domain.TestCaseErrorCode;
import com.nexora.testcase.domain.event.TestSuiteCreatedEvent;
import com.nexora.testcase.domain.event.TestSuiteMovedEvent;
import com.nexora.testcase.domain.model.SuitePath;
import com.nexora.testcase.domain.model.TestSuite;
import com.nexora.testcase.domain.repository.TestCaseAttachmentRepository;
import com.nexora.testcase.domain.repository.TestCaseRepository;
import com.nexora.testcase.domain.repository.TestSuiteRepository;
import com.nexora.testcase.infrastructure.TestCaseSettings;
import com.nexora.testcase.domain.service.SuiteHierarchyCheckResult;
import com.nexora.testcase.domain.service.TestSuiteHierarchyPolicy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 测试套件写用例（创建 / 更新 / 移动 / 删除）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.4 / §3.5 / §3.6。
 *
 * <p><strong>★ 六项层级校验只有一处实现</strong>（{@link TestSuiteHierarchyPolicy}）：
 * 环检测 / 树深 / 跨项目 / 跨测试项目 / 同级同名。
 * 本服务<strong>不写任何 {@code if (path.contains(...))}</strong>——
 * 那样会在「加一条约束」时漏改其中几处，而漏掉的那一处表现为
 * <strong>「某个非法移动成功了」</strong>，且不报错。
 *
 * <p><strong>★ 移动是「一次业务操作、N 行副作用」</strong>：
 * 被移动节点的全部后代都会改 {@code path} 与 {@code depth}（前缀替换 SQL），
 * 因此它被判为<strong>高危</strong>且需要二次确认。
 *
 * <p><strong>★ 删除是「两步走」，顺序不可反</strong>
 * （{@code 03-database-design.md} §3.3，已在真实 PG 18 实测）：
 * ① 把子树下所有用例退回「未分组」；② 再删套件（子套件由
 * {@code fk_test_suite_parent} 级联删除）。
 * 顺序颠倒会被 {@code fk_test_case_suite} 挡住——<strong>那是好的</strong>
 * （数据不会坏），但报出来的是外键错误而不是可读提示。
 */
@Service("testSuiteCommandService")
public class TestSuiteCommandService {

    private final TestCaseAccessGuard guard;
    private final TestCaseWriteSupport writeSupport;
    private final TestSuiteRepository suiteRepository;
    private final TestCaseRepository testCaseRepository;
    private final TestCaseAttachmentRepository attachmentRepository;
    private final TestSuiteHierarchyPolicy hierarchyPolicy;
    private final TestCaseSettings settings;

    /**
     * 构造服务。
     *
     * @param guard                访问守卫
     * @param writeSupport         写操作公共动作
     * @param suiteRepository      套件仓储（含子树与前缀替换）
     * @param testCaseRepository   用例仓储（删除前把用例退回未分组）
     * @param attachmentRepository 附件仓储（影响预览需要计数）
     * @param hierarchyPolicy      层级策略（**六项校验的唯一实现**）
     * @param settings             本模块配置（**按租户**读移动的规模上限）
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public TestSuiteCommandService(
            TestCaseAccessGuard guard,
            TestCaseWriteSupport writeSupport,
            TestSuiteRepository suiteRepository,
            TestCaseRepository testCaseRepository,
            TestCaseAttachmentRepository attachmentRepository,
            TestSuiteHierarchyPolicy hierarchyPolicy,
            TestCaseSettings settings) {
        this.guard = guard;
        this.writeSupport = writeSupport;
        this.suiteRepository = suiteRepository;
        this.testCaseRepository = testCaseRepository;
        this.attachmentRepository = attachmentRepository;
        this.hierarchyPolicy = hierarchyPolicy;
        this.settings = settings;
    }

    /**
     * 创建套件（对应 {@code POST /api/v1/test-projects/{id}/test-suites}）。
     *
     * @param command 创建命令
     * @return 新套件的标识
     * @throws NexoraException 测试项目不可写（403/404）／父套件不属于同一测试项目（400）／
     *                         层级超限或同级同名（400/409）
     */
    @Transactional
    public long create(CreateTestSuiteCommand command) {
        long tenantId = guard.tenantId();
        var testProject = guard.requireWritableTestProject(command.testProjectId());
        guard.requireProjectCreatable(testProject.projectId());

        Long parentId = command.parentId();
        TestSuite parent = null;
        int depth;
        boolean sameName;
        if (parentId == null) {
            sameName = suiteRepository.existsSiblingName(tenantId, null, command.name(), null);
            SuiteHierarchyCheckResult result = hierarchyPolicy.checkRoot(sameName);
            requirePassed(result);
            depth = 0;
        } else {
            parent = requireSuite(tenantId, parentId);
            sameName = suiteRepository.existsSiblingName(
                    tenantId, parentId, command.name(), null);
            SuiteHierarchyCheckResult result = hierarchyPolicy.checkAttach(
                    parent, testProject.projectId(), command.testProjectId(), sameName);
            requirePassed(result);
            depth = result.newDepth();
        }

        int sortOrder = TestSuite.nextSortOrder(
                suiteRepository.maxSortOrder(tenantId, parentId));
        // path 先给占位值：仓储的「两步插入」会在拿到主键后回填真实路径
        TestSuite suite = TestSuite.create(
                tenantId,
                testProject.projectId(),
                command.testProjectId(),
                parentId,
                SuitePath.placeholder(),
                depth,
                command.name(),
                sortOrder,
                guard.operator(),
                Instant.now());
        TestSuite saved = suiteRepository.insert(suite);

        writeSupport.auditResource(saved.id(), "testcase.suite.create", false,
                "asRole=" + guard.roleOf(saved.projectId())
                        + "; testProjectId=" + saved.testProjectId());
        writeSupport.publish(List.of(new TestSuiteCreatedEvent(
                tenantId,
                saved.id(),
                saved.testProjectId(),
                saved.parentId(),
                saved.name(),
                Instant.now())));
        return saved.id();
    }

    /**
     * 更新套件（{@code PATCH} 语义：重命名 / 调整排序）。
     *
     * @param suiteId 套件标识
     * @param command 更新命令
     * @throws NexoraException 不存在（404）／测试项目已归档（403）／
     *                         版本冲突（409）／同级同名（409）
     */
    @Transactional
    public void update(long suiteId, UpdateTestSuiteCommand command) {
        long tenantId = guard.tenantId();
        TestSuite suite = requireSuite(tenantId, suiteId);
        guard.requireWritableTestProject(suite.testProjectId());
        writeSupport.requireVersion(suiteId, command.version(), suite.version(),
                String.valueOf(suite.depth()));

        boolean changed = false;
        if (command.presentFields().contains(UpdateTestSuiteCommand.FIELD_NAME)) {
            if (suiteRepository.existsSiblingName(
                    tenantId, suite.parentId(), command.name(), suiteId)) {
                throw new NexoraException(
                        TestCaseErrorCode.TEST_SUITE_NAME_DUPLICATED, "同一层级下已存在同名套件");
            }
            changed |= suite.rename(command.name(), guard.operator(), Instant.now());
        }
        if (command.presentFields().contains(UpdateTestSuiteCommand.FIELD_SORT_ORDER)
                && command.sortOrder() != null) {
            changed |= suite.reorder(command.sortOrder(), guard.operator(), Instant.now());
        }
        if (!changed) {
            return;
        }
        suiteRepository.updateWithVersion(suite)
                .orElseThrow(() -> writeSupport.concurrent(suite.version(), "ACTIVE"));
        writeSupport.auditResource(suiteId, "testcase.suite.update", false,
                "asRole=" + guard.roleOf(suite.projectId()));
    }

    /**
     * 移动套件（<strong>高危 + 二次确认，含整棵子树</strong>）。
     *
     * @param suiteId 套件标识
     * @param command 命令
     * @return 移动结果（含受影响的后代行数）
     * @throws NexoraException 未二次确认（428）／不存在（404）／测试项目已归档（403）／
     *                         版本冲突（409）／环或跨项目或深度超限（400/409）／同级同名（409）
     */
    @Transactional
    public MoveSuiteView move(long suiteId, MoveTestSuiteCommand command) {
        CommandSupport.requireConfirmed(command.confirmed(), "移动测试套件");

        long tenantId = guard.tenantId();
        TestSuite suite = requireSuite(tenantId, suiteId);
        guard.requireWritableTestProject(suite.testProjectId());
        writeSupport.requireVersion(suiteId, command.version(), suite.version(),
                String.valueOf(suite.depth()));

        Long newParentId = command.newParentId();
        TestSuite newParent = newParentId == null ? null : requireSuite(tenantId, newParentId);
        int subtreeHeight = suiteRepository.subtreeHeight(tenantId, suite.path());
        // ⚠️ 节点数与高度**是两个问题**：「高度」答「会不会超树深」，
        //    「节点数」答「这条批量 UPDATE 要改多少行」（`09-test-plan` 用例 45）。
        //    用高度代替节点数会让「999 个节点的扁平子树」通过规模校验。
        int subtreeSize = suiteRepository.subtreeSize(tenantId, suite.path());
        boolean sameName = suiteRepository.existsSiblingName(
                tenantId, newParentId, suite.name(), suiteId);

        // ⚠️ 规模上限**按租户读**（配置项 `nexora.testcase.suite.max-subtree-size`）——
        //    它是纯应用层参数（库层表达不了「一次操作影响多少行」），
        //    所以不能像 `maxDepth` 那样由策略对象持有。
        int maxSubtreeSize = settings.suiteMaxSubtreeSize(tenantId);
        SuiteHierarchyCheckResult result = hierarchyPolicy.checkMove(
                suite, newParentId, newParent, subtreeHeight, subtreeSize,
                maxSubtreeSize, sameName);
        requirePassed(result);

        SuitePath newPath = hierarchyPolicy.pathFor(
                newParent == null ? null : newParent.path(), suite.id());
        int depthDelta = result.newDepth() - suite.depth();
        Long previousParentId = suite.parentId();

        // ★ 顺序：先批量改子树（含深度与 version），再改被移动节点自己。
        //   updatePathPrefix 用 id <> excludeId 排除自身，因此两者不重叠
        int affected = suiteRepository.updatePathPrefix(
                tenantId, suite.path().descendantPrefix(), newPath.descendantPrefix(),
                depthDelta, suite.id());
        suite.moveTo(newParentId, newPath, result.newDepth(), guard.operator(), Instant.now());
        suiteRepository.updateWithVersion(suite)
                .orElseThrow(() -> writeSupport.concurrent(suite.version(), "ACTIVE"));

        writeSupport.auditResource(suiteId, "testcase.suite.move", true,
                "asRole=" + guard.roleOf(suite.projectId())
                        + "; newParentId=" + newParentId + "; affected=" + affected);
        // 一次业务操作 → 一个事件（含 affectedCount），而不是 N 个「单个套件被移动」
        writeSupport.publish(List.of(new TestSuiteMovedEvent(
                tenantId,
                suiteId,
                suite.testProjectId(),
                previousParentId,
                newParentId,
                affected,
                Instant.now())));
        return new MoveSuiteView(suiteId, previousParentId, newParentId, affected);
    }

    /**
     * 删除套件（<strong>高危 + 二次确认</strong>）。
     *
     * <p>⚠️ <strong>其下用例退回「未分组」，而不是被删除</strong>——
     * 包括<strong>子树下所有套件</strong>的用例（子套件由
     * {@code fk_test_suite_parent} 级联删除，因此必须先把它们的用例摘出来）。
     *
     * @param suiteId 套件标识
     * @param command 命令
     * @throws NexoraException 未二次确认（428）／不存在（404）／测试项目已归档（403）
     */
    @Transactional
    public void delete(long suiteId, DeleteTestSuiteCommand command) {
        CommandSupport.requireConfirmed(command.confirmed(), "删除测试套件");

        long tenantId = guard.tenantId();
        TestSuite suite = requireSuite(tenantId, suiteId);
        guard.requireWritableTestProject(suite.testProjectId());

        // ① 把**整棵子树**下的用例退回未分组。
        //    子套件会被级联删除，而 fk_test_case_suite 没有 ON DELETE 子句——
        //    不先摘用例，删除会在外键上失败
        Instant now = Instant.now();
        List<TestSuite> subtree = suiteRepository.findSubtree(
                tenantId, suite.path().descendantPrefix(), true);
        for (TestSuite node : subtree) {
            testCaseRepository.detachFromSuite(tenantId, node.id(), guard.operator(), now);
        }
        // ② 再删套件（子套件级联）
        suiteRepository.deleteById(tenantId, suiteId);

        writeSupport.auditResource(suiteId, "testcase.suite.delete", true,
                "asRole=" + guard.roleOf(suite.projectId())
                        + "; subtreeSuites=" + subtree.size());
    }

    /**
     * 删除前的影响预览（对应 {@code GET /api/v1/test-suites/{id}/deletion-impact}）。
     *
     * <p>⚠️ <strong>它与 {@link #delete} 必须使用同一套「子树」定义</strong>
     * （都是带尾斜杠的前缀匹配，且都<strong>含自身</strong>）：
     * 两者若用了不同的定义，用户会看到「将删除 5 个用例」而实际影响 7 个——
     * 而这是<strong>不可逆操作</strong>（{@code 01-module-design.md} §9 的判据：
     * 降级的底线是「不可逆操作不能在没有完整信息时执行」）。
     *
     * @param suiteId 套件标识
     * @return 影响预览
     * @throws NexoraException 不存在（404）
     */
    @Transactional(readOnly = true)
    public DeletionImpactView deletionImpact(long suiteId) {
        long tenantId = guard.tenantId();
        TestSuite suite = requireSuite(tenantId, suiteId);
        List<TestSuite> subtree = suiteRepository.findSubtree(
                tenantId, suite.path().descendantPrefix(), true);

        long caseCount = 0;
        long attachmentCount = 0;
        for (TestSuite node : subtree) {
            List<com.nexora.testcase.domain.model.TestCase> cases =
                    testCaseRepository.findBySuite(tenantId, node.id());
            caseCount += cases.size();
            for (com.nexora.testcase.domain.model.TestCase testCase : cases) {
                attachmentCount += attachmentRepository.countByTestCase(tenantId, testCase.id());
            }
        }
        // subtreeSuites 不含自身（用户看到的「子套件」数）
        return new DeletionImpactView(
                suiteId, suite.name(), subtree.size() - 1L, caseCount, attachmentCount);
    }

    /**
     * 校验层级策略的结果，失败时抛出对应的错误码。
     *
     * @param result 校验结果
     * @throws NexoraException 校验失败
     */
    private static void requirePassed(SuiteHierarchyCheckResult result) {
        if (!result.ok()) {
            throw new NexoraException(result.errorCode(), result.message());
        }
    }

    /**
     * 按租户加载套件（不存在时 404）。
     *
     * @param tenantId 租户标识
     * @param suiteId  套件标识
     * @return 套件
     * @throws NexoraException 不存在（404）
     */
    private TestSuite requireSuite(long tenantId, long suiteId) {
        return suiteRepository.findById(tenantId, suiteId)
                .orElseThrow(() -> new NexoraException(
                        TestCaseErrorCode.TEST_SUITE_NOT_FOUND,
                        "套件不存在或无权访问：" + suiteId));
    }
}

package com.nexora.testcase.infrastructure;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.testcase.api.TestCaseApiErrorCode;
import com.nexora.testcase.api.TestCaseQueryFacade;
import com.nexora.testcase.api.TestCaseSnapshot;
import com.nexora.testcase.domain.model.TestCase;
import com.nexora.testcase.domain.model.TestCaseStatus;
import com.nexora.testcase.domain.repository.TestCaseRepository;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link TestCaseQueryFacade} 的实现（<strong>跨模块只读契约</strong>）。
 *
 * <p>与 M06 的 {@code ProjectQueryFacadeImpl}、M07 的
 * {@code RequirementQueryFacadeImpl}、M08 的 {@code TaskQueryFacadeImpl} 同一形态。
 *
 * <p><strong>★ 六条规则</strong>（{@code 04-api-contract.md} §10.1）：
 * <ol>
 *   <li><strong>所有方法显式带 {@code tenantId}</strong>，不提供「不带租户查全部」的重载</li>
 *   <li><strong>不做可见性过滤，也不做权限判定</strong>——调用方是内部模块，
 *       可见性是入口（HTTP 层）的职责</li>
 *   <li><strong>参数防御</strong>：标识非正数、集合为空、{@code limit} 非正数
 *       → 抛 {@link TestCaseApiErrorCode#API_DEPENDENCY_MISSING}</li>
 *   <li><strong>{@code status} 是 {@code String}</strong>；传未知值
 *       <strong>返回空列表而不抛错</strong></li>
 *   <li><strong>没有写方法</strong></li>
 *   <li>{@link #countByRequirement} 必须走部分索引</li>
 * </ol>
 *
 * <p>⚠️ <strong>第 3 条为什么必须做</strong>：把非法参数「当作 0 / 当作空结果」
 * 会让调用方拿到一个<strong>看起来正常的空数据</strong>，
 * 从而把「参数写错了」当成「这个需求没有用例覆盖」——
 * 而它会直接表现为 M13 的覆盖率报表<strong>长期偏低</strong>，且没有人报障。
 *
 * <p>⚠️ <strong>第 4 条为什么是「返回空列表」而不是「抛错」</strong>：
 * 若 M09 将来加了一个状态值，而 M13 传了它，
 * 抛错会让 M13 的报表接口直接 500；返回空列表只是「这一项没有数据」。
 * <strong>「M09 加一个状态值 → M13 开始 500」是不必要的破坏性变更。</strong>
 *
 * <p>⚠️ <strong>本实现的调用方当前为零</strong>（M13 / M19 都未交付）。
 * 处置见 {@code 06-event-contract.md} §8.3：
 * 每个方法要么有调用方、要么有守卫测试断言它存在且契约完整。
 */
@Component("testCaseQueryFacadeImpl")
public class TestCaseQueryFacadeImpl implements TestCaseQueryFacade {

    private final TestCaseRepository testCaseRepository;

    /**
     * 构造实现。
     *
     * @param testCaseRepository 用例仓储
     */
    public TestCaseQueryFacadeImpl(TestCaseRepository testCaseRepository) {
        this.testCaseRepository = testCaseRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<TestCaseSnapshot> findById(long tenantId, long testCaseId) {
        requirePositive(tenantId, "tenantId");
        requirePositive(testCaseId, "testCaseId");
        return testCaseRepository.findById(tenantId, testCaseId).map(TestCaseQueryFacadeImpl::toSnapshot);
    }

    @Override
    @Transactional(readOnly = true)
    public List<TestCaseSnapshot> findAllByIds(long tenantId, Collection<Long> testCaseIds) {
        requirePositive(tenantId, "tenantId");
        requireNotEmpty(testCaseIds, "testCaseIds");
        return testCaseRepository.findAllByIds(tenantId, testCaseIds).stream()
                .map(TestCaseQueryFacadeImpl::toSnapshot)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<TestCaseSnapshot> findByProject(
            long tenantId, long projectId, String status, int limit) {
        requirePositive(tenantId, "tenantId");
        requirePositive(projectId, "projectId");
        requirePositive(limit, "limit");
        TestCaseStatus parsed = parseStatusOrNull(status);
        if (parsed == null && status != null && !status.isBlank()) {
            // 未知状态值 → 空列表（**不是**抛错），见类注释第 4 条
            return List.of();
        }
        return testCaseRepository.findByProject(tenantId, projectId, parsed, limit).stream()
                .map(TestCaseQueryFacadeImpl::toSnapshot)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<TestCaseSnapshot> findByRequirement(long tenantId, long requirementId, int limit) {
        requirePositive(tenantId, "tenantId");
        requirePositive(requirementId, "requirementId");
        requirePositive(limit, "limit");
        return testCaseRepository.findByRequirement(tenantId, requirementId, limit).stream()
                .map(TestCaseQueryFacadeImpl::toSnapshot)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<TestCaseSnapshot> findByTask(long tenantId, long taskId, int limit) {
        requirePositive(tenantId, "tenantId");
        requirePositive(taskId, "taskId");
        requirePositive(limit, "limit");
        return testCaseRepository.findByTask(tenantId, taskId, limit).stream()
                .map(TestCaseQueryFacadeImpl::toSnapshot)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public long countByRequirement(long tenantId, long requirementId) {
        requirePositive(tenantId, "tenantId");
        requirePositive(requirementId, "requirementId");
        return testCaseRepository.countByRequirement(tenantId, requirementId);
    }

    @Override
    @Transactional(readOnly = true)
    public long countByProject(long tenantId, long projectId, String status) {
        requirePositive(tenantId, "tenantId");
        requirePositive(projectId, "projectId");
        TestCaseStatus parsed = parseStatusOrNull(status);
        if (parsed == null && status != null && !status.isBlank()) {
            return 0L;
        }
        if (parsed == null) {
            return testCaseRepository.countByProject(tenantId, projectId);
        }
        // ⚠️ 必须是一次 COUNT，而不是「查出来再 size()」——
        //    后者会把整表拉回应用进程（对一个有几万条用例的项目是几 MB 的无谓传输）
        return testCaseRepository.countByProject(tenantId, projectId, parsed);
    }

    /**
     * 领域对象 → 跨模块快照。
     *
     * <p>⚠️ <strong>刻意不含用例正文</strong>（描述 / 前置条件 / 预期结果 / 步骤）：
     * 长文本会让快照变成实体搬运，而 {@code precondition}
     * <strong>经常写着测试账号与密码</strong>。
     * 需要正文的一方<strong>回查详情接口</strong>（那里走可见性校验）。
     *
     * @param testCase 用例
     * @return 快照
     */
    private static TestCaseSnapshot toSnapshot(TestCase testCase) {
        return new TestCaseSnapshot(
                testCase.id(),
                testCase.tenantId(),
                testCase.projectId(),
                testCase.testProjectId(),
                testCase.testSuiteId(),
                testCase.code().value(),
                testCase.title(),
                testCase.status().name(),
                testCase.priority(),
                testCase.requirementId(),
                testCase.taskId(),
                testCase.currentVersionNo(),
                TestCaseSnapshot.iso(testCase.createdAt()),
                TestCaseSnapshot.iso(testCase.updatedAt()));
    }

    /**
     * 把契约里的状态字符串转成枚举（<strong>未知值返回 {@code null}</strong>）。
     *
     * <p>⚠️ <strong>不抛错</strong>：见类注释第 4 条。
     *
     * @param status 状态字符串，可为 {@code null}（不筛）
     * @return 枚举；{@code null} 或未知值时返回 {@code null}
     */
    private static TestCaseStatus parseStatusOrNull(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        for (TestCaseStatus candidate : TestCaseStatus.values()) {
            if (candidate.name().equals(status.trim())) {
                return candidate;
            }
        }
        return null;
    }

    /**
     * 参数防御：必须为正数。
     *
     * @param value 参数值
     * @param name  参数名（用于错误消息）
     * @throws NexoraException 非正数（503）
     */
    private static void requirePositive(long value, String name) {
        if (value <= 0) {
            throw new NexoraException(
                    TestCaseApiErrorCode.API_DEPENDENCY_MISSING,
                    "跨模块调用参数非法：" + name + " 必须为正数，实际 " + value);
        }
    }

    /**
     * 参数防御：集合不可为空。
     *
     * @param values 集合
     * @param name   参数名（用于错误消息）
     * @throws NexoraException 为空（503）
     */
    private static void requireNotEmpty(Collection<Long> values, String name) {
        if (values == null || values.isEmpty()) {
            throw new NexoraException(
                    TestCaseApiErrorCode.API_DEPENDENCY_MISSING,
                    "跨模块调用参数非法：" + name + " 不可为空");
        }
    }
}

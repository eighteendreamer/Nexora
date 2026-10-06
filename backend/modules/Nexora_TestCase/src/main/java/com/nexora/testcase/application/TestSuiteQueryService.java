package com.nexora.testcase.application;

import com.nexora.testcase.application.query.TestSuiteTreeNodeView;
import com.nexora.testcase.application.query.TestSuiteTreeView;
import com.nexora.testcase.domain.model.TestSuite;
import com.nexora.testcase.domain.repository.TestCaseRepository;
import com.nexora.testcase.domain.repository.TestSuiteRepository;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 测试套件树查询（{@code GET /api/v1/test-projects/{id}/test-suites/tree}）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.4。
 *
 * <p><strong>★ 树是<u>视图</u>，不是仓储的职责</strong>
 * （{@code TestSuiteRepository.listByTestProject} 的 Javadoc 已写明）：
 * 仓储返回<strong>按 {@code path} 升序的平铺列表</strong>，
 * 组装规则（如何建父子、如何排序、如何计未分组）属于应用层。
 * 这条分工让「换一种树实现」不会波及仓储接口。
 *
 * <p><strong>为什么按 {@code path} 升序就能一次建树</strong>：
 * 物化路径的性质是「父路径是子路径的前缀」，
 * 因此父节点必然排在子节点<strong>之前</strong>——
 * 一次遍历 + 一个 {@code Map<Long, 节点>} 就能建完，
 * 不需要递归、也不需要多次查询。
 *
 * <p>⚠️ <strong>「未分组」不是树里的一个节点</strong>
 * （{@code TestSuiteTreeView} 的说明）：它没有 id、不能重命名、不能移动。
 * 把它伪装成节点会让前端在点它时需要特判「这个节点其实不是套件」。
 * 因此它单独一个 {@code ungroupedCount} 字段。
 */
@Service("testSuiteQueryService")
public class TestSuiteQueryService {

    private final TestCaseAccessGuard guard;
    private final TestSuiteRepository suiteRepository;
    private final TestCaseRepository testCaseRepository;

    /**
     * 构造服务。
     *
     * @param guard              访问守卫
     * @param suiteRepository    套件仓储
     * @param testCaseRepository 用例仓储（统计每个节点的用例数）
     */
    public TestSuiteQueryService(
            TestCaseAccessGuard guard,
            TestSuiteRepository suiteRepository,
            TestCaseRepository testCaseRepository) {
        this.guard = guard;
        this.suiteRepository = suiteRepository;
        this.testCaseRepository = testCaseRepository;
    }

    /**
     * 查某测试项目的套件树。
     *
     * @param testProjectId 测试项目标识
     * @return 套件树
     * @throws com.nexora.core.common.exception.NexoraException 不可见（404）
     */
    @Transactional(readOnly = true)
    public TestSuiteTreeView tree(long testProjectId) {
        long tenantId = guard.tenantId();
        // 可见性校验（测试项目继承所属 M06 项目的可见性）
        guard.requireVisibleTestProjectForRead(testProjectId);

        // 仓储保证按 path 升序 ⇒ 父节点必然排在子节点之前
        List<TestSuite> flat = suiteRepository.listByTestProject(tenantId, testProjectId);
        Map<Long, List<TestSuiteTreeNodeView>> childrenByParent = new LinkedHashMap<>();
        long totalCasesInSuites = 0;
        for (TestSuite suite : flat) {
            totalCasesInSuites += testCaseRepository.countBySuite(tenantId, suite.id());
        }
        // 自底向上组装：反向遍历（子在前）保证挂到父节点时子节点已就绪
        Map<Long, TestSuiteTreeNodeView> built = new LinkedHashMap<>();
        List<TestSuite> reversed = new ArrayList<>(flat);
        java.util.Collections.reverse(reversed);
        for (TestSuite suite : reversed) {
            List<TestSuiteTreeNodeView> children =
                    childrenByParent.getOrDefault(suite.id(), List.of());
            built.put(suite.id(), new TestSuiteTreeNodeView(
                    suite.id(),
                    suite.parentId(),
                    suite.name(),
                    suite.sortOrder(),
                    suite.depth(),
                    testCaseRepository.countBySuite(tenantId, suite.id()),
                    suite.version(),
                    children));
            if (suite.parentId() != null) {
                childrenByParent.computeIfAbsent(suite.parentId(), key -> new ArrayList<>())
                        .add(built.get(suite.id()));
            }
        }
        // 根节点：保持 flat 的原始顺序（即 path 升序）
        List<TestSuiteTreeNodeView> roots = new ArrayList<>();
        for (TestSuite suite : flat) {
            if (suite.parentId() == null) {
                roots.add(built.get(suite.id()));
            }
        }
        // 子节点列表在反向遍历里是倒着加的，这里统一按 sortOrder 再排一次
        sortRecursively(roots);

        long ungrouped = testCaseRepository.countByTestProject(tenantId, testProjectId)
                - totalCasesInSuites;
        return new TestSuiteTreeView(testProjectId, roots, flat.size(), ungrouped);
    }

    /**
     * 递归按 {@code sortOrder} 排序子节点。
     *
     * <p><strong>为什么需要它</strong>：反向遍历保证了「子节点先于父节点建好」，
     * 但子节点被加进父节点的顺序是<strong>反的</strong>（因为遍历是反的）。
     * 与其在插入时插到头部（O(n²)），不如最后统一排一次。
     *
     * <p>⚠️ 排序的键必须是 {@code sortOrder} 而<strong>不是</strong> {@code path}：
     * 用户看到的同级顺序由 {@code sortOrder} 决定（「先跑登录再跑下单」这类业务顺序），
     * 而 {@code path} 里的 id 顺序只是<strong>创建顺序</strong>。
     *
     * <p>⚠️ <strong>本方法是「重建节点」而不是「就地修改」</strong>：
     * {@code TestSuiteTreeNodeView} 是 record（不可变），
     * 因此排序必须产出<strong>新节点</strong>并写回列表。
     * 这带来一个容易漏的点：<strong>父节点也要重建</strong>，
     * 否则它引用的还是旧顺序的子列表。
     *
     * @param nodes 节点列表（**就地替换**为排序后的新节点）
     */
    private static void sortRecursively(List<TestSuiteTreeNodeView> nodes) {
        for (int i = 0; i < nodes.size(); i++) {
            TestSuiteTreeNodeView node = nodes.get(i);
            List<TestSuiteTreeNodeView> children = new ArrayList<>(node.children());
            sortRecursively(children);
            nodes.set(i, new TestSuiteTreeNodeView(
                    node.id(), node.parentId(), node.name(), node.sortOrder(),
                    node.depth(), node.caseCount(), node.version(), children));
        }
        nodes.sort(java.util.Comparator.comparingInt(TestSuiteTreeNodeView::sortOrder));
    }
}

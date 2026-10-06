package com.nexora.testcase.domain.repository;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.testcase.domain.model.TestProject;
import com.nexora.testcase.domain.model.TestProjectStatus;
import java.util.List;
import java.util.Optional;

/**
 * 测试项目仓储。
 *
 * <p><strong>所有方法显式带 {@code tenantId}</strong>：不提供「不带租户查全部」的重载——
 * 否则调用方很容易写出跨租户查询，而这类越权<strong>不会报错</strong>，
 * 只会静默读到别人的数据。
 *
 * <p><strong>本接口<u>有</u> {@code delete}</strong>（与 {@code TestCaseRepository} 相反）：
 * 测试项目是<strong>容器</strong>，用户可以删掉一个建错的空容器。
 * 但删除有前置条件——见 {@link #deleteById}。
 */
public interface TestProjectRepository {

    /**
     * 插入测试项目。
     *
     * @param testProject 测试项目（{@code id} 为空）
     * @return 落库后的测试项目（含生成的主键）
     */
    TestProject insert(TestProject testProject);

    /**
     * 按乐观锁更新。
     *
     * <p>⚠️ 与 {@code TestCaseRepository.updateWithVersion} 同一纪律：
     * 新版本 = {@code testProject.version() + 1}，<strong>递增只能有一处定义</strong>；
     * 且必须校验 {@code id} 非空（{@code eq(null)} 会被静默忽略，
     * 一次更新会改掉本租户内所有版本号相同的行）。
     *
     * @param testProject 测试项目（其 {@code version} 是期望的旧版本）
     * @return 更新后的测试项目；版本不匹配时为空
     */
    Optional<TestProject> updateWithVersion(TestProject testProject);

    /**
     * 按标识查（带租户过滤）。
     *
     * @param tenantId 租户标识
     * @param id       测试项目标识
     * @return 测试项目，不存在时为空
     */
    Optional<TestProject> findById(long tenantId, long id);

    /**
     * 列出某 M06 项目下的测试项目（分页）。
     *
     * @param tenantId  租户标识
     * @param projectId 所属 M06 项目
     * @param status    状态筛选，可空（不筛）
     * @param pageNumber 页码，从 1 开始
     * @param pageSize  每页条数（1–100）
     * @return 测试项目分页
     */
    PageSlice<TestProject> listByProject(
            long tenantId, long projectId, TestProjectStatus status,
            int pageNumber, int pageSize);

    /**
     * 列出某 M06 项目下的全部<strong>未归档</strong>测试项目（供下拉选择器使用）。
     *
     * <p><strong>不分页</strong>：这是给「新建用例时选测试项目」用的，
     * 数量天然有限（同一项目下的测试项目通常是几个到几十个）。
     * ⚠️ 但它<strong>不是「当前用户可见的项目列表」</strong>——
     * 那个接口在 M06 里不存在（{@code Nexora_Project/10-open-questions.md} Q9）。
     *
     * @param tenantId  租户标识
     * @param projectId 所属 M06 项目
     * @return 测试项目列表（按 {@code created_at} 升序）
     */
    List<TestProject> listActiveByProject(long tenantId, long projectId);

    /**
     * 同一 M06 项目下是否已存在同名测试项目（<strong>排除自身</strong>）。
     *
     * <p>库层有 {@code uk_test_project_name} 兜底，但库层拒绝会变成
     * 「数据库约束违反」的 500，而不是可读的
     * {@code TEST_PROJECT_NAME_DUPLICATED}（409）。
     *
     * @param tenantId  租户标识
     * @param projectId 所属 M06 项目
     * @param name      名称
     * @param excludeId 要排除的测试项目标识（重命名时传自身；新建时传 {@code null}）
     * @return 存在返回 {@code true}
     */
    boolean existsName(long tenantId, long projectId, String name, Long excludeId);

    /**
     * 测试项目下是否还有套件（<strong>删除前的检查</strong>）。
     *
     * <p>⚠️ 与 {@link #countSuites} 一起构成 {@code TEST_PROJECT_NOT_EMPTY}
     * 的判据（{@code 04-api-contract.md} §3.6 的「删除前影响预览」）。
     *
     * @param tenantId      租户标识
     * @param testProjectId 测试项目标识
     * @return 有套件返回 {@code true}
     */
    boolean hasSuites(long tenantId, long testProjectId);

    /**
     * 测试项目下的套件数（供删除前的影响预览展示）。
     *
     * @param tenantId      租户标识
     * @param testProjectId 测试项目标识
     * @return 套件数
     */
    long countSuites(long tenantId, long testProjectId);

    /**
     * 删除测试项目（<strong>物理删除，高危</strong>）。
     *
     * <p>⚠️ <strong>调用方必须先校验「它下面没有套件」</strong>
     * （{@link #hasSuites}）——否则会被 {@code fk_test_suite_test_project}
     * 挡住，用户看到的是外键错误而不是可读提示。
     *
     * <p>⚠️ <strong>本方法不会连带删除套件</strong>：套件有
     * {@code ON DELETE CASCADE} 到本表，但<strong>用例没有</strong>
     * （{@code fk_test_case_suite} 是复合外键且刻意不写
     * {@code ON DELETE SET NULL}）。因此「删测试项目」在「它还有套件」时
     * 会先被业务层拒绝；这是<strong>刻意</strong>的——
     * 一次级联删掉几百条用例是用户无法预览的破坏。
     *
     * @param tenantId 租户标识
     * @param id       测试项目标识
     * @return 删除的行数（0 表示不存在或不属于该租户）
     */
    int deleteById(long tenantId, long id);
}

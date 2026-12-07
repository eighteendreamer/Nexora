package com.nexora.testcase.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import com.nexora.testcase.application.command.ArchiveTestProjectCommand;
import com.nexora.testcase.application.command.CreateTestProjectCommand;
import com.nexora.testcase.application.command.DeleteTestProjectCommand;
import com.nexora.testcase.application.command.UpdateTestProjectCommand;
import com.nexora.testcase.domain.TestCaseErrorCode;
import com.nexora.testcase.domain.event.TestProjectCreatedEvent;
import com.nexora.testcase.domain.model.TestProject;
import com.nexora.testcase.domain.repository.TestProjectRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 测试项目写用例（创建 / 更新 / 归档 / 删除）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.1 / §3.3。
 *
 * <p>⚠️ <strong>归档与删除都是高危 + 二次确认</strong>，且
 * <strong>删除有前置条件</strong>：测试项目下还有套件时拒绝
 * （{@code TEST_PROJECT_NOT_EMPTY}）——一次级联删掉几百条用例
 * 是<strong>用户无法预览的破坏</strong>。
 *
 * <p>⚠️ <strong>归档<u>不</u>批量改用例状态</strong>
 * （{@code 02-domain-model.md} §4.3）：它是<strong>读时判定</strong>
 * （写前查测试项目状态），不是事件驱动的批量更新。
 * 批量把用例改成 {@code ARCHIVED} 会<strong>不可逆</strong>——
 * 取消归档时无法知道哪些用例原本就是归档的。
 */
@Service("testProjectCommandService")
public class TestProjectCommandService {

    private final TestCaseAccessGuard guard;
    private final TestCaseWriteSupport writeSupport;
    private final TestProjectRepository testProjectRepository;

    /**
     * 构造服务。
     *
     * @param guard                访问守卫
     * @param writeSupport         写操作公共动作
     * @param testProjectRepository 测试项目仓储
     */
    public TestProjectCommandService(
            TestCaseAccessGuard guard,
            TestCaseWriteSupport writeSupport,
            TestProjectRepository testProjectRepository) {
        this.guard = guard;
        this.writeSupport = writeSupport;
        this.testProjectRepository = testProjectRepository;
    }

    /**
     * 创建测试项目（对应 {@code POST /api/v1/projects/{projectId}/test-projects}）。
     *
     * @param command 创建命令
     * @return 新测试项目的标识
     * @throws NexoraException 项目不可见或已归档或角色不足（403/404）／
     *                         名称非法（400）／同名（409）
     */
    @Transactional
    public long create(CreateTestProjectCommand command) {
        long tenantId = TenantContext.requireBusinessId(guard.tenantId());
        guard.requireProjectCreatable(command.projectId());

        // 同名检查只为给出可读的 409；真正的唯一性由库层 uk_test_project_name 保证
        if (testProjectRepository.existsName(
                tenantId, command.projectId(), command.name() == null
                        ? null : command.name().trim(), null)) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_PROJECT_NAME_DUPLICATED,
                    "同一项目下已存在同名测试项目：" + command.name());
        }
        TestProject testProject = TestProject.create(
                tenantId,
                command.projectId(),
                command.name(),
                command.description(),
                guard.operator(),
                Instant.now());
        TestProject saved = testProjectRepository.insert(testProject);

        writeSupport.auditResource(saved.id(), "testcase.project.create", false,
                "asRole=" + guard.roleOf(saved.projectId()) + "; projectId=" + saved.projectId());
        writeSupport.publish(List.of(new TestProjectCreatedEvent(
                tenantId, saved.id(), saved.projectId(), saved.name(), Instant.now())));
        return saved.id();
    }

    /**
     * 更新测试项目（{@code PATCH} 语义）。
     *
     * <p>⚠️ <strong>描述的「清空」通过传空串实现</strong>
     * （{@code TestProject.update} 的既定行为：空白归一化为 {@code null}）：
     * 命令里「字段缺失」由 {@code presentFields} 表达，
     * 「字段为 {@code null}」表示清空——本方法把后者翻译成空串。
     * <strong>这个翻译只在这里出现一次</strong>，避免每个调用方各判一遍。
     *
     * @param testProjectId 测试项目标识
     * @param command       更新命令
     * @throws NexoraException 不存在（404）／已归档（403）／版本冲突（409）／
     *                         名称非法（400）／同名（409）
     */
    @Transactional
    public void update(long testProjectId, UpdateTestProjectCommand command) {
        long tenantId = guard.tenantId();
        TestProject testProject = requireVisibleTestProject(testProjectId);
        writeSupport.requireVersion(
                testProject.id(), command.version(), testProject.version(),
                testProject.status().name());
        if (!testProject.isWritable()) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_PROJECT_NOT_WRITABLE,
                    "该测试项目已归档（" + testProject.status() + "），归档后不可修改");
        }
        String newName = command.presentFields().contains(UpdateTestProjectCommand.FIELD_NAME)
                ? command.name() : null;
        // present + null → 传空串（清空）；不 present → 传 null（不改）
        String newDescription = command.presentFields()
                .contains(UpdateTestProjectCommand.FIELD_DESCRIPTION)
                ? (command.description() == null ? "" : command.description())
                : null;
        if (newName != null && testProjectRepository.existsName(
                tenantId, testProject.projectId(), newName.trim(), testProjectId)) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_PROJECT_NAME_DUPLICATED,
                    "同一项目下已存在同名测试项目：" + newName);
        }
        if (!testProject.update(newName, newDescription, guard.operator(), Instant.now())) {
            return;
        }
        testProjectRepository.updateWithVersion(testProject)
                .orElseThrow(() -> writeSupport.concurrent(
                        testProject.version(), testProject.status().name()));
        writeSupport.auditResource(testProjectId, "testcase.project.update", false,
                "asRole=" + guard.roleOf(testProject.projectId()));
    }

    /**
     * 归档测试项目（<strong>高危 + 二次确认</strong>）。
     *
     * <p>⚠️ <strong>归档是单向的</strong>：没有「取消归档」端点。
     *
     * @param testProjectId 测试项目标识
     * @param command       命令（{@code confirmed} 必须为 {@code true}）
     * @throws NexoraException 未二次确认（428）／不存在（404）／版本冲突（409）
     */
    @Transactional
    public void archive(long testProjectId, ArchiveTestProjectCommand command) {
        CommandSupport.requireConfirmed(command.confirmed(), "归档测试项目");
        TestProject testProject = requireVisibleTestProject(testProjectId);
        writeSupport.requireVersion(
                testProject.id(), command.version(), testProject.version(),
                testProject.status().name());
        if (!testProject.archive(guard.operator(), Instant.now())) {
            // 已归档：幂等成功（不报错也不改字段）——重复请求是重试，不是误操作
            return;
        }
        testProjectRepository.updateWithVersion(testProject)
                .orElseThrow(() -> writeSupport.concurrent(
                        testProject.version(), testProject.status().name()));
        writeSupport.auditResource(testProjectId, "testcase.project.archive", true,
                "asRole=" + guard.roleOf(testProject.projectId()));
    }

    /**
     * 删除测试项目（<strong>高危 + 二次确认</strong>）。
     *
     * <p>⚠️ <strong>前置条件：它下面不能有套件</strong>——否则会被
     * {@code fk_test_suite_test_project} 挡住，用户看到的是外键错误
     * 而不是可读提示。
     *
     * @param testProjectId 测试项目标识
     * @param command       命令（{@code confirmed} 必须为 {@code true}）
     * @throws NexoraException 未二次确认（428）／不存在（404）／还有套件（409）
     */
    @Transactional
    public void delete(long testProjectId, DeleteTestProjectCommand command) {
        CommandSupport.requireConfirmed(command.confirmed(), "删除测试项目");
        long tenantId = guard.tenantId();
        TestProject testProject = requireVisibleTestProject(testProjectId);
        long suiteCount = testProjectRepository.countSuites(tenantId, testProjectId);
        if (suiteCount > 0) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_PROJECT_NOT_EMPTY,
                    "该测试项目下还有 " + suiteCount + " 个测试套件，请先删除它们");
        }
        testProjectRepository.deleteById(tenantId, testProjectId);
        writeSupport.auditResource(testProjectId, "testcase.project.delete", true,
                "asRole=" + guard.roleOf(testProject.projectId()));
    }

    /**
     * 按可见性加载测试项目（不存在或不可见一律 404）。
     *
     * @param testProjectId 测试项目标识
     * @return 测试项目
     * @throws NexoraException 不存在或不可见（404）
     */
    private TestProject requireVisibleTestProject(long testProjectId) {
        return testProjectRepository.findById(guard.tenantId(), testProjectId)
                .orElseThrow(() -> new NexoraException(
                        TestCaseErrorCode.TEST_PROJECT_NOT_FOUND,
                        "测试项目不存在或无权访问：" + testProjectId));
    }
}

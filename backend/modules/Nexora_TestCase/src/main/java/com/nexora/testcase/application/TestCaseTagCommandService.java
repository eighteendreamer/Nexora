package com.nexora.testcase.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.testcase.application.command.ReplaceTagsCommand;
import com.nexora.testcase.domain.TestCaseErrorCode;
import com.nexora.testcase.domain.model.TestCase;
import com.nexora.testcase.domain.repository.TestCaseTagRepository;
import com.nexora.testcase.infrastructure.ProjectFacadeAdapter;
import com.nexora.testcase.infrastructure.TestCaseSettings;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用例标签的整体替换（对应 {@code PUT /api/v1/test-cases/{id}/tags}）。
 *
 * <p>对应 {@code 04-api-contract.md} §7.2。
 *
 * <p><strong>★ 三条规则</strong>（{@code 02-domain-model.md} §9.2）：
 * <ol>
 *   <li><strong>整体替换</strong>：传完整的 {@code labelIds} 列表</li>
 *   <li><strong>写时校验</strong>：每个 {@code labelId} 必须<strong>属于用例的项目</strong>
 *       （经 M06 的 {@code ProjectQueryFacade.labelsOf}）</li>
 *   <li><strong>数量上限 20</strong></li>
 * </ol>
 *
 * <p><strong>为什么标签变更<u>不</u>触发版本快照</strong>（D4b）：
 * 标签是<strong>元数据</strong>——{@code test_case_change_log} 能回答「谁改了什么」；
 * 为此生成版本会让版本数爆炸（每次调标签都产生一版）。
 * 但它<strong>会</strong>让用例行的 {@code updated_at} / {@code version} 跟着动
 * （并发场景下「改标签」与「改标题」不能互相覆盖）。
 *
 * <p><strong>为什么标签没有独立事件</strong>（{@code 06-event-contract.md}）：
 * 它由 {@code TestCaseUpdatedEvent} 的 {@code changedFields} 承载
 * （字段名 {@code tagIds}）。契约里<strong>没有</strong> {@code TestCaseTagChangedEvent}——
 * 「标签是元数据」与 D4b「元数据变更不触发版本」是同一判断。
 */
@Service("testCaseTagCommandService")
public class TestCaseTagCommandService {

    private final TestCaseAccessGuard guard;
    private final TestCaseWriteSupport writeSupport;
    private final TestCaseTagRepository tagRepository;
    private final ProjectFacadeAdapter projectAdapter;
    private final TestCaseSettings settings;

    /**
     * 构造服务。
     *
     * @param guard          访问守卫
     * @param writeSupport   写操作公共动作
     * @param tagRepository  标签关联仓储
     * @param projectAdapter M06 适配器（校验标签属于项目）
     * @param settings       本模块配置（标签数上限）
     */
    public TestCaseTagCommandService(
            TestCaseAccessGuard guard,
            TestCaseWriteSupport writeSupport,
            TestCaseTagRepository tagRepository,
            ProjectFacadeAdapter projectAdapter,
            TestCaseSettings settings) {
        this.guard = guard;
        this.writeSupport = writeSupport;
        this.tagRepository = tagRepository;
        this.projectAdapter = projectAdapter;
        this.settings = settings;
    }

    /**
     * 整体替换用例的标签。
     *
     * @param testCaseId 用例标识
     * @param command    命令
     * @throws NexoraException 不可见（404）／容器已归档或角色不足（403）／
     *                         版本冲突（409）／标签不属于该项目（400）／标签过多（400）
     */
    @Transactional
    public void replaceTags(long testCaseId, ReplaceTagsCommand command) {
        long tenantId = guard.tenantId();
        TestCase testCase = guard.requireWritableTestCase(testCaseId).testCase();
        writeSupport.requireVersion(testCase, command.version());

        // 先去重再校验：重复的 labelId 会让 (test_case_id, label_id) 复合主键冲突，
        // 而用户看到的会是「保存失败」这种没有信息量的错误。
        // 去重是「规范化」，仓储层也会兜底一次——两处都做是刻意的
        LinkedHashSet<Long> labelIds = command.labelIds() == null
                ? new LinkedHashSet<>() : new LinkedHashSet<>(command.labelIds());
        labelIds.remove(null);

        int maxTags = Math.min(
                settings.tagsMaxCount(tenantId), TestCase.MAX_TAGS);
        if (labelIds.size() > maxTags) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_TAG_TOO_MANY,
                    "单个用例的标签不能超过 " + maxTags + " 个（当前 " + labelIds.size() + " 个）");
        }
        // 写时校验：标签是**项目内私有**的，跨项目引用不会报错、只会语义无意义
        projectAdapter.requireLabelsInProject(
                tenantId, testCase.projectId(), labelIds);

        List<Long> oldLabelIds = tagRepository.findLabelIds(tenantId, testCaseId);
        tagRepository.replaceAll(tenantId, testCaseId, labelIds);

        testCase.recordTagChange(oldLabelIds.size(), labelIds.size(),
                guard.operator(), Instant.now());
        writeSupport.persist(testCase, command.version(), writeSupport.updatedEvent(testCase));
        writeSupport.audit(testCaseId, "testcase.tag.replace", false,
                "asRole=" + guard.roleOf(testCase.projectId())
                        + "; tagCount=" + labelIds.size());
    }
}

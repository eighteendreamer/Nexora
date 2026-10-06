package com.nexora.testcase.application;

import com.nexora.testcase.application.command.ReplaceLinksCommand;
import com.nexora.testcase.domain.model.TestCase;
import com.nexora.testcase.domain.model.TestCaseLink;
import com.nexora.testcase.domain.repository.TestCaseLinkRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用例<strong>外部链接</strong>的整体替换
 * （对应 {@code PUT /api/v1/test-cases/{id}/links}）。
 *
 * <p>对应 {@code 04-api-contract.md} §7.3。
 *
 * <p>⚠️ <strong>本服务的「链接」是外部 URL</strong>（脑图 / 设计稿 / 外部平台的用例页），
 * <strong>不是</strong>需求 / 任务关联——那两项在
 * {@link TestCaseLinkCommandService}。
 * 两个服务名字相近但语义完全不同，这一处命名混淆是
 * {@code TestCaseLinkRepository}（外部链接）与 {@code TestCaseLinkPolicy}
 * （需求/任务的同项目校验）在表与策略上的历史差异造成的——
 * <strong>已在仓储与策略的 Javadoc 里各自写明</strong>。
 *
 * <p><strong>整体替换的算法</strong>：先删该用例的全部旧链接，再按列表顺序插入。
 * 两步在<strong>同一事务内</strong>——中途失败会留下
 * 「旧链接已删、新链接未插」的空窗。
 *
 * <p><strong>{@code sortOrder} 由服务端按列表顺序生成</strong>：
 * 让客户端传会让「列表顺序」与「排序值」两个真相并存，
 * 而它们迟早会不一致。
 *
 * <p>⚠️ <strong>{@code url} 的 scheme 校验在领域对象里</strong>
 * （{@code TestCaseLink.create}），不在本服务——那是安全边界
 * （防 {@code javascript:} 存储型 XSS），必须只有一处实现。
 */
@Service("testCaseExternalLinkCommandService")
public class TestCaseExternalLinkCommandService {

    /** 排序值的步长（与 {@code TestSuite.SORT_ORDER_STEP} 同源：留间隔便于将来插入）。 */
    private static final int SORT_ORDER_STEP = 10;

    private final TestCaseAccessGuard guard;
    private final TestCaseWriteSupport writeSupport;
    private final TestCaseLinkRepository linkRepository;

    /**
     * 构造服务。
     *
     * @param guard          访问守卫
     * @param writeSupport   写操作公共动作
     * @param linkRepository 外部链接仓储
     */
    public TestCaseExternalLinkCommandService(
            TestCaseAccessGuard guard,
            TestCaseWriteSupport writeSupport,
            TestCaseLinkRepository linkRepository) {
        this.guard = guard;
        this.writeSupport = writeSupport;
        this.linkRepository = linkRepository;
    }

    /**
     * 整体替换用例的外部链接。
     *
     * @param testCaseId 用例标识
     * @param command    命令
     * @throws com.nexora.core.common.exception.NexoraException
     *         不可见（404）／容器已归档或角色不足（403）／版本冲突（409）／
     *         链接标题为空或 URL scheme 非法（400）
     */
    @Transactional
    public void replaceLinks(long testCaseId, ReplaceLinksCommand command) {
        long tenantId = guard.tenantId();
        TestCase testCase = guard.requireWritableTestCase(testCaseId).testCase();
        writeSupport.requireVersion(testCase, command.version());

        List<TestCaseLink> oldLinks = linkRepository.listByTestCase(tenantId, testCaseId);
        // ① 先删（顺序不可反：先插后删会让「保留的旧链接」与新增的冲突）
        linkRepository.deleteByTestCase(tenantId, testCaseId);

        // ② 再插（sortOrder 按列表顺序生成）
        Instant now = Instant.now();
        String operator = guard.operator();
        List<ReplaceLinksCommand.LinkInput> inputs =
                command.links() == null ? List.of() : command.links();
        List<TestCaseLink> saved = new ArrayList<>(inputs.size());
        int order = SORT_ORDER_STEP;
        for (ReplaceLinksCommand.LinkInput input : inputs) {
            // TestCaseLink.create 会校验 title 非空与 url 的 scheme
            saved.add(linkRepository.insert(TestCaseLink.create(
                    tenantId, testCaseId, input.title(), input.url(), order, operator, now)));
            order += SORT_ORDER_STEP;
        }

        testCase.recordLinkChange(oldLinks.size(), saved.size(), operator, now);
        writeSupport.persist(testCase, command.version(), writeSupport.updatedEvent(testCase));
        writeSupport.audit(testCaseId, "testcase.link.replace", false,
                "asRole=" + guard.roleOf(testCase.projectId()) + "; linkCount=" + saved.size());
    }
}

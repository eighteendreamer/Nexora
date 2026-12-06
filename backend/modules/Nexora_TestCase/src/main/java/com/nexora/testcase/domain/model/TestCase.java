package com.nexora.testcase.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.testcase.domain.TestCaseErrorCode;
import com.nexora.testcase.domain.service.TestCaseStatusPolicy;
import java.time.Instant;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * 测试用例聚合根。
 *
 * <p>依据 {@code 02-domain-model.md} §§2–3。
 *
 * <p><strong>两个 {@code version} 必须分清</strong>（§2.1.2，<strong>本模块最易混淆的一处命名</strong>）：
 *
 * <table border="1">
 *   <caption>两个版本号</caption>
 *   <tr><th>字段</th><th>列</th><th>语义</th><th>何时 +1</th></tr>
 *   <tr><td>{@link #version()}</td><td>{@code version}</td>
 *       <td><strong>乐观锁</strong></td><td><strong>每次 UPDATE 都 +1</strong></td></tr>
 *   <tr><td>{@link #currentVersionNo()}</td><td>{@code current_version_no}</td>
 *       <td><strong>业务版本号</strong></td>
 *       <td><strong>仅在关键变更时 +1</strong>（D4b）</td></tr>
 * </table>
 *
 * <p>API 契约里的名字（{@code 04-api-contract.md}）：
 * {@code version} → {@code version}（请求体要带，做乐观锁）；
 * {@code currentVersionNo} → {@code versionNo}（只读，响应体返回）。
 * <strong>为什么不把乐观锁改名为 {@code lockVersion}</strong>：
 * 会更清晰，但 M07 / M08 都叫 {@code version}，
 * 三个模块的契约不一致对调用方的伤害大于本模块内部的一点清晰度。
 * 本模块的做法是<strong>名字不改，但用上表 + Javadoc 把它钉死</strong>。
 *
 * <p><strong>两个 {@code expectedResult} 也必须分清</strong>（§2.1.1）：
 * 步骤级的（{@link TestCaseStep#expectedResult()}，<strong>必填</strong>）
 * 与用例级的（{@link #expectedResult()}，<strong>可空</strong>）。
 * 只有步骤级 → 「这条用例验的是什么」被埋在第 N 步里；
 * 只有用例级 → 步骤就没有对错判据，那叫操作说明不叫测试步骤。
 *
 * <p><strong>不可变字段</strong>：{@code tenantId} / {@code projectId} /
 * {@code testProjectId} / {@code code}。<strong>没有 setter</strong>——
 * 换项目会让可见性、标签集合、项目角色全部失效；
 * 换测试项目会让编号连续性失效；改编码会打断全部外部引用。
 * 「不可变」由「类型里没有修改方法」保证，而不是靠约定与评审。
 */
public class TestCase {

    /** 标题上限（与库层 {@code varchar(256)} 一致）。 */
    public static final int MAX_TITLE_LENGTH = 256;

    /** 文本字段上限（描述 / 前置条件 / 预期结果，与库层 {@code varchar(20000)} 一致）。 */
    public static final int MAX_TEXT_LENGTH = 20000;

    /** 标签数上限（{@code 04-api-contract.md} §2.1 的 {@code TEST_CASE_TAG_TOO_MANY}）。 */
    public static final int MAX_TAGS = 20;

    /** 允许的用例类型。 */
    public static final Set<String> ALLOWED_CASE_TYPES =
            Set.of("FUNCTIONAL", "API", "PERFORMANCE", "SMOKE");

    /** 允许的自动化状态。 */
    public static final Set<String> ALLOWED_AUTOMATION_STATUSES =
            Set.of("MANUAL", "AUTOMATED");

    public static final String DEFAULT_CASE_TYPE = "FUNCTIONAL";
    public static final String DEFAULT_AUTOMATION_STATUS = "MANUAL";

    private static final TestCaseStatusPolicy STATUS_POLICY = new TestCaseStatusPolicy();

    // ── 不可变标识 ──────────────────────────────────────────────

    private final Long id;
    private final long tenantId;
    private final long projectId;
    private final long testProjectId;
    private final TestCaseCode code;

    // ── 可变状态 ────────────────────────────────────────────────

    private Long testSuiteId;
    private String title;
    private String description;
    private String precondition;
    private String expectedResult;
    private TestCaseStatus status;
    private String priority;
    private String caseType;
    private String automationStatus;
    private Long requirementId;
    private Long taskId;

    /** 乐观锁版本，每次变更 +1。 */
    private long version;

    /** 业务版本号，关键变更时 +1。 */
    private int currentVersionNo;

    // ── 内嵌集合与审计 ──────────────────────────────────────────

    private TestCaseStepList steps;

    private Instant createdAt;
    private String createdBy;
    private Instant updatedAt;
    private String updatedBy;

    // ── 本次变更累积（由聚合产生，供命令服务写库与发事件） ────────

    private ChangeSet changeSet = ChangeSet.empty();

    @SuppressWarnings("ParameterNumber")
    private TestCase(
            Long id,
            long tenantId,
            long projectId,
            long testProjectId,
            Long testSuiteId,
            TestCaseCode code,
            String title,
            String description,
            String precondition,
            String expectedResult,
            TestCaseStatus status,
            String priority,
            String caseType,
            String automationStatus,
            Long requirementId,
            Long taskId,
            long version,
            int currentVersionNo,
            TestCaseStepList steps,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy) {
        this.id = id;
        this.tenantId = tenantId;
        this.projectId = projectId;
        this.testProjectId = testProjectId;
        this.testSuiteId = testSuiteId;
        this.code = code;
        this.title = title;
        this.description = description;
        this.precondition = precondition;
        this.expectedResult = expectedResult;
        this.status = status;
        this.priority = priority;
        this.caseType = (caseType == null || caseType.isBlank()) ? DEFAULT_CASE_TYPE : caseType;
        this.automationStatus = (automationStatus == null || automationStatus.isBlank())
                ? DEFAULT_AUTOMATION_STATUS : automationStatus;
        this.requirementId = requirementId;
        this.taskId = taskId;
        this.version = version;
        this.currentVersionNo = currentVersionNo;
        this.steps = steps == null ? TestCaseStepList.empty() : steps;
        this.createdAt = createdAt;
        this.createdBy = createdBy;
        this.updatedAt = updatedAt;
        this.updatedBy = updatedBy;
    }

    /**
     * 创建新用例（<strong>唯一的创建入口</strong>）。
     *
     * <p>新用例的状态恒为 {@link TestCaseStatus#DRAFT}，
     * {@code version = 0}，{@code currentVersionNo = 0}（还没生成过任何版本）。
     * <strong>不接受 {@code status} 参数</strong>：允许「创建即 ACTIVE」
     * 会让「至少 1 个步骤」这个前提被绕过。
     *
     * <p><strong>{@code DRAFT} 允许 0 个步骤</strong>（§6.2 的说明）：
     * 真实用法是「先建个空壳记下来，回头补」。
     * 「至少 1 步」是 {@code ACTIVE} 的门槛，不是创建的门槛。
     *
     * @param tenantId       租户标识
     * @param projectId      所属 M06 项目
     * @param testProjectId  所属 M09 测试项目
     * @param testSuiteId    所属套件，可空（未分组）
     * @param code           用例编码（由编码序列生成）
     * @param title          标题
     * @param description    描述，可空
     * @param precondition   前置条件，可空
     * @param expectedResult 用例级预期结果，可空
     * @param priority       M04 PRIORITY 字典的 item code，可空
     * @param operator       操作人账号标识
     * @param now            当前时间
     * @return 新用例
     * @throws NexoraException 参数非法
     */
    @SuppressWarnings("ParameterNumber")
    public static TestCase create(
            long tenantId,
            long projectId,
            long testProjectId,
            Long testSuiteId,
            TestCaseCode code,
            String title,
            String description,
            String precondition,
            String expectedResult,
            String priority,
            String operator,
            Instant now) {
        return create(tenantId, projectId, testProjectId, testSuiteId, code, title, description,
                precondition, expectedResult, priority, DEFAULT_CASE_TYPE,
                DEFAULT_AUTOMATION_STATUS, operator, now);
    }

    @SuppressWarnings("ParameterNumber")
    public static TestCase create(
            long tenantId,
            long projectId,
            long testProjectId,
            Long testSuiteId,
            TestCaseCode code,
            String title,
            String description,
            String precondition,
            String expectedResult,
            String priority,
            String caseType,
            String automationStatus,
            String operator,
            Instant now) {
        if (tenantId <= 0) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "用例必须归属某个租户：tenantId=" + tenantId);
        }
        if (projectId <= 0 || testProjectId <= 0) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "用例必须归属某个项目与测试项目：projectId=" + projectId
                            + "、testProjectId=" + testProjectId);
        }
        Objects.requireNonNull(code, "用例编码不能为空");

        TestCase testCase = new TestCase(
                null, tenantId, projectId, testProjectId, testSuiteId, code,
                requireTitle(title), blankToNull(description), blankToNull(precondition),
                blankToNull(expectedResult), TestCaseStatus.DRAFT, blankToNull(priority),
                normalizeCaseType(caseType), normalizeAutomationStatus(automationStatus),
                null, null, 0L, 0, TestCaseStepList.empty(), now, operator, now, operator);
        testCase.changeSet = ChangeSet.placeholder("status", null, TestCaseStatus.DRAFT.name());
        return testCase;
    }

    /**
     * 从持久化层重建（<strong>不做业务校验</strong>，数据已被库层约束过）。
     *
     * <p>该方法专供仓储实现，<strong>不应用于业务代码</strong>。
     * 它接受任意字段组合（含 {@code ARCHIVED} 状态、非 0 版本号），
     * 因为库里的数据是既成事实——重建失败会让历史数据无法读取。
     *
     * @return 重建的用例
     */
    @SuppressWarnings("ParameterNumber")
    public static TestCase restore(
            Long id, long tenantId, long projectId, long testProjectId, Long testSuiteId,
            TestCaseCode code, String title, String description, String precondition,
            String expectedResult, TestCaseStatus status, String priority,
            Long requirementId, Long taskId, long version, int currentVersionNo,
            TestCaseStepList steps, Instant createdAt, String createdBy,
            Instant updatedAt, String updatedBy) {
        return restore(id, tenantId, projectId, testProjectId, testSuiteId, code, title,
                description, precondition, expectedResult, status, priority,
                DEFAULT_CASE_TYPE, DEFAULT_AUTOMATION_STATUS,
                requirementId, taskId, version, currentVersionNo, steps,
                createdAt, createdBy, updatedAt, updatedBy);
    }

    @SuppressWarnings("ParameterNumber")
    public static TestCase restore(
            Long id, long tenantId, long projectId, long testProjectId, Long testSuiteId,
            TestCaseCode code, String title, String description, String precondition,
            String expectedResult, TestCaseStatus status, String priority,
            String caseType, String automationStatus,
            Long requirementId, Long taskId, long version, int currentVersionNo,
            TestCaseStepList steps, Instant createdAt, String createdBy,
            Instant updatedAt, String updatedBy) {
        return new TestCase(id, tenantId, projectId, testProjectId, testSuiteId, code,
                title, description, precondition, expectedResult, status, priority,
                caseType, automationStatus,
                requirementId, taskId, version, currentVersionNo, steps,
                createdAt, createdBy, updatedAt, updatedBy);
    }

    // ── 状态流转 ────────────────────────────────────────────────

    /**
     * 校验并执行状态流转（<strong>先校验状态，再产生副作用</strong>，§3.4）。
     *
     * <p><strong>本方法不校验「至少 1 个步骤」</strong>——
     * 它由命令服务在读完步骤后单独校验（{@link #canActivate()} 提供判据）。
     * 两者刻意不合并（§3.4 第 ⑤ 步的说明）：
     * {@code STATUS_TRANSITION_INVALID} 与 {@code STEPS_REQUIRED}
     * 是两个不同的用户问题。
     *
     * <p><strong>未要求「可写」</strong>：那是命令服务在第 ③ 步做的
     * （需要 M06 的 Facade 判定项目是否归档）。聚合只做它自己能判的。
     *
     * @param target   目标状态
     * @param steps    当前步骤（用于校验 {@code ACTIVE} 的前提）
     * @param operator 操作人
     * @param now      当前时间
     * @throws NexoraException 终态 / 无变化 / 非法边 / 缺步骤
     */
    public void transitionTo(TestCaseStatus target, TestCaseStepList steps,
                             String operator, Instant now) {
        TestCaseStatus from = this.status;
        // ① 状态机（终态 / 无变化 / 非法边，判定顺序在 Policy 内）
        STATUS_POLICY.requireTransition(from, target);
        // ② 前置条件：目标状态要求步骤时，必须有合规的步骤
        if (target.requiresStepsToActivate()) {
            TestCaseStepList effective = steps == null ? this.steps : steps;
            if (!effective.satisfiesActivation()) {
                throw new NexoraException(
                        TestCaseErrorCode.TEST_CASE_STEPS_REQUIRED,
                        "提交生效前需要至少 1 个测试步骤，且每一步都要填预期结果");
            }
            // 调用方传了步骤就顺带落上（避免「先流转再替换步骤」的两次写）
            if (steps != null) {
                this.steps = steps;
            }
        }
        // ③ 副作用
        this.status = target;
        this.updatedAt = now;
        this.updatedBy = operator;
        this.changeSet = this.changeSet.plus("status", from.name(), target.name());
    }

    /**
     * 当前是否满足「可以提交生效」的前提（供 {@code allowedActions} 与提示使用）。
     *
     * @return 满足返回 {@code true}
     */
    public boolean canActivate() {
        return !status.isTerminal() && steps.satisfiesActivation();
    }

    // ── 基本信息更新 ────────────────────────────────────────────

    /**
     * 更新基本信息（<strong>{@code PATCH} 语义，由 {@link TestCaseEditor} 表达</strong>）。
     *
     * <p><strong>「字段缺失」与「字段为 {@code null}」由
     * {@link TestCaseEditor#presents(String)} 区分</strong>
     * （{@code 04-api-contract.md} §4.6 第 1 条）：
     * <ul>
     *   <li>不在集合里 → <strong>不改这一项</strong></li>
     *   <li>在集合里且值为 {@code null} → <strong>清空</strong>
     *       （{@code title} 例外：它是必填，传 {@code null} 会抛
     *       {@code TEST_CASE_TITLE_REQUIRED}）</li>
     * </ul>
     *
     * <p>⚠️ <strong>为什么不能用「{@code null} 表示不改」</strong>
     * （本方法此前的形态）：那样<strong>无法清空</strong>可空列——
     * 用户删掉描述后保存，描述会原样留着，而<strong>没有任何报错</strong>。
     *
     * <p><strong>关键变更会累积到 {@link #changeSet}</strong>，
     * 空变更集合表示「什么都没改」（调用方据此<strong>不写库、不发事件</strong>）。
     *
     * <p>⚠️ <strong>值未变时<u>不</u>计入变更集</strong>：契约 §4.6 明确
     * 「值未变即使字段出现在请求体里<strong>也不触发版本</strong>」——
     * 否则「前端把整个表单 PATCH 一遍」会让每次保存都产生一个版本。
     *
     * @param editor   编辑意图（含「哪些字段被提供」）
     * @param operator 操作人
     * @param now      当前时间
     * @throws NexoraException 标题为空或超长 / 文本超长 / 用例已归档
     */
    public void updateBasicInfo(TestCaseEditor editor, String operator, Instant now) {
        requireEditable();
        if (editor.isEmpty()) {
            return;
        }
        if (editor.presents(TestCaseEditor.FIELD_TITLE)) {
            // 标题不可清空：requireTitle 对 null 抛 TEST_CASE_TITLE_REQUIRED
            String normalized = requireTitle(editor.title());
            if (!Objects.equals(this.title, normalized)) {
                changeSet = changeSet.plus("title", this.title, normalized);
                this.title = normalized;
            }
        }
        if (editor.presents(TestCaseEditor.FIELD_DESCRIPTION)) {
            applyText(editor.description(), this.description, "description",
                    v -> this.description = v);
        }
        if (editor.presents(TestCaseEditor.FIELD_PRECONDITION)) {
            applyText(editor.precondition(), this.precondition, "precondition",
                    v -> this.precondition = v);
        }
        if (editor.presents(TestCaseEditor.FIELD_EXPECTED_RESULT)) {
            applyText(editor.expectedResult(), this.expectedResult, "expectedResult",
                    v -> this.expectedResult = v);
        }
        if (editor.presents(TestCaseEditor.FIELD_PRIORITY)) {
            String normalized = blankToNull(editor.priority());
            if (!Objects.equals(this.priority, normalized)) {
                changeSet = changeSet.plus("priority", this.priority, normalized);
                this.priority = normalized;
            }
        }
        if (editor.presents(TestCaseEditor.FIELD_CASE_TYPE)) {
            String normalized = normalizeCaseType(editor.caseType());
            if (!Objects.equals(this.caseType, normalized)) {
                changeSet = changeSet.plus("caseType", this.caseType, normalized);
                this.caseType = normalized;
            }
        }
        if (editor.presents(TestCaseEditor.FIELD_AUTOMATION_STATUS)) {
            String normalized = normalizeAutomationStatus(editor.automationStatus());
            if (!Objects.equals(this.automationStatus, normalized)) {
                changeSet = changeSet.plus(
                        "automationStatus", this.automationStatus, normalized);
                this.automationStatus = normalized;
            }
        }
        if (!changeSet.isEmpty()) {
            touch(operator, now);
        }
    }

    /**
     * 整组替换步骤（<strong>唯一的步骤写方法</strong>）。
     *
     * <p>序号由 {@link TestCaseStepList} 构造器重排，
     * <strong>忽略客户端传入的 {@code stepNo}</strong>（不变式 #8）。
     *
     * <p><strong>内容完全相同时不做任何改动</strong>
     * （{@link TestCaseStepList#hasSameContent}）：调用方据此不发
     * {@code TestCaseStepsReplacedEvent}（{@code 06-event-contract.md} §5.1
     * 的「内容不变不发事件」三落点之一）。
     *
     * @param newSteps 新步骤列表
     * @param operator 操作人
     * @param now      当前时间
     * @return 是否真的发生了变化
     */
    public boolean replaceSteps(TestCaseStepList newSteps, String operator, Instant now) {
        requireEditable();
        TestCaseStepList normalized = newSteps == null ? TestCaseStepList.empty() : newSteps;
        if (this.steps.hasSameContent(normalized)) {
            return false;
        }
        changeSet = changeSet.plus("steps",
                this.steps.size() + " 步", normalized.size() + " 步");
        this.steps = normalized;
        touch(operator, now);
        return true;
    }

    /**
     * 移动套件归属（{@code null} = 未分组）。
     *
     * <p><strong>不校验套件是否属于同一测试项目</strong>——
     * 那需要查套件表（聚合不持有仓储），由命令服务负责。
     * 但<strong>库层的复合外键会兜底</strong>（{@code fk_test_case_suite}），
     * 因此即使调用方漏校验，也不会产生脏数据（只是报错不够可读）。
     *
     * @param newSuiteId 新套件标识，{@code null} 表示未分组
     * @param operator   操作人
     * @param now        当前时间
     */
    public void moveToSuite(Long newSuiteId, String operator, Instant now) {
        requireEditable();
        if (Objects.equals(this.testSuiteId, newSuiteId)) {
            return;
        }
        changeSet = changeSet.plus("testSuiteId",
                this.testSuiteId == null ? null : String.valueOf(this.testSuiteId),
                newSuiteId == null ? null : String.valueOf(newSuiteId));
        this.testSuiteId = newSuiteId;
        touch(operator, now);
    }

    /**
     * 关联 / 解除关联需求。
     *
     * <p><strong>可写性与「同项目」由命令服务校验</strong>（§9.1）：
     * 本模块无法访问 M07 的数据（硬约束 1），必须经 Facade。
     *
     * @param newRequirementId 需求标识，{@code null} 表示解除关联
     * @param operator         操作人
     * @param now              当前时间
     */
    public void linkRequirement(Long newRequirementId, String operator, Instant now) {
        requireEditable();
        if (Objects.equals(this.requirementId, newRequirementId)) {
            return;
        }
        changeSet = changeSet.plus("requirementId",
                this.requirementId == null ? null : String.valueOf(this.requirementId),
                newRequirementId == null ? null : String.valueOf(newRequirementId));
        this.requirementId = newRequirementId;
        touch(operator, now);
    }

    /**
     * 关联 / 解除关联任务或缺陷。
     *
     * @param newTaskId 任务标识，{@code null} 表示解除关联
     * @param operator  操作人
     * @param now       当前时间
     */
    public void linkTask(Long newTaskId, String operator, Instant now) {
        requireEditable();
        if (Objects.equals(this.taskId, newTaskId)) {
            return;
        }
        changeSet = changeSet.plus("taskId",
                this.taskId == null ? null : String.valueOf(this.taskId),
                newTaskId == null ? null : String.valueOf(newTaskId));
        this.taskId = newTaskId;
        touch(operator, now);
    }

    /**
     * 推进业务版本号（<strong>只在生成版本快照时调用</strong>）。
     *
     * <p>⚠️ <strong>本方法不改乐观锁 {@code version}</strong>——
     * 后者由仓储的 {@code updateWithVersion} 在写库时 +1。
     * 两个版本号的分工见类注释。
     *
     * @param operator 操作人
     * @param now      当前时间
     * @return 新的业务版本号
     */
    public int advanceVersionNo(String operator, Instant now) {
        int next = this.currentVersionNo + 1;
        changeSet = changeSet.plus("versionNo",
                String.valueOf(this.currentVersionNo), String.valueOf(next));
        this.currentVersionNo = next;
        touch(operator, now);
        return next;
    }

    /**
     * 记录「标签集合变了」（<strong>只记录，不持有状态</strong>）。
     *
     * <p><strong>为什么标签不进聚合的字段</strong>：标签在
     * {@code test_case_tag} 这张<strong>独立表</strong>里（多对多），
     * 而 {@link TestCase} 只持有 {@code test_case} 这一行的状态。
     * 把 {@code labelIds} 塞进聚合会让「加载一条用例」变成「必须同时读标签表」，
     * 而绝大多数用例不需要标签。
     *
     * <p><strong>那为什么还要在本聚合上记一笔</strong>：三个原因——
     * <ol>
     *   <li>{@code TestCaseUpdatedEvent} 的 {@code changedFields} 要带 {@code tagIds}
     *       （契约 §7.2：标签变更<strong>没有</strong>独立事件，由它承载）</li>
     *   <li>{@code ChangeType.fromFieldName("tagIds")} → {@code TAG}，
     *       历史页要按这个分类展示</li>
     *   <li>用例行的 {@code updated_at} / {@code version} 必须跟着动——
     *       否则并发场景下「改标签」与「改标题」会互相覆盖</li>
     * </ol>
     *
     * <p>⚠️ <strong>只记数量，不记 id 列表</strong>（脱敏纪律与长度上限）：
     * {@code old_value} / {@code new_value} 是 {@code varchar(1000)}，
     * 20 个 id 拼起来可能超长，而截断后的列表比没有更误导。
     * 需要精确 diff 的一方回查标签接口。
     *
     * @param oldCount 变更前的标签数
     * @param newCount 变更后的标签数
     * @param operator 操作人
     * @param now      当前时间
     */
    public void recordTagChange(int oldCount, int newCount, String operator, Instant now) {
        requireEditable();
        changeSet = changeSet.plus("tagIds", oldCount + " 个", newCount + " 个");
        touch(operator, now);
    }

    /**
     * 记录「外部链接集合变了」（<strong>只记录，不持有状态</strong>）。
     *
     * <p>与 {@link #recordTagChange} 同源：外部链接也在独立表
     * （{@code test_case_link}），聚合只负责记一笔变更。
     *
     * @param oldCount 变更前的链接数
     * @param newCount 变更后的链接数
     * @param operator 操作人
     * @param now      当前时间
     */
    public void recordLinkChange(int oldCount, int newCount, String operator, Instant now) {
        requireEditable();
        changeSet = changeSet.plus("linkIds", oldCount + " 个", newCount + " 个");
        touch(operator, now);
    }

    // ── 供仓储写库使用 ──────────────────────────────────────────

    /**
     * 记录一次持久化完成（由仓储在 UPDATE 后调用）。
     *
     * <p><strong>乐观锁 +1 在这里</strong>而不是在业务方法里：
     * 业务方法可能被多次调用而只写库一次（如「先改标题再改状态」合并成一次 UPDATE），
     * 把 +1 放在业务方法里会让版本号虚增。
     *
     * @param newVersion 写库后的版本号
     */
    public void onPersisted(long newVersion) {
        this.version = newVersion;
    }

    /**
     * 清空本次累积的变更（由仓储在写库后调用，避免重复写变更记录）。
     */
    public void clearChangeSet() {
        this.changeSet = ChangeSet.empty();
    }

    // ── 校验辅助 ────────────────────────────────────────────────

    /** 用例已归档时不可改内容。 */
    private void requireEditable() {
        if (!status.isEditable()) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_NOT_WRITABLE,
                    "该用例已归档（" + status + "），归档后内容不可修改");
        }
    }

    private void touch(String operator, Instant now) {
        this.updatedAt = now;
        this.updatedBy = operator;
    }

    /**
     * 应用一个可空文本字段的更新（<strong>调用方已确认「该字段被提供」</strong>）。
     *
     * <p>⚠️ <strong>本方法不再判断「{@code incoming == null} 表示不改」</strong>——
     * 那个判断已上移到 {@link TestCaseEditor#presents(String)}。
     * 这里 {@code incoming == null}（或全空白）的含义是<strong>清空</strong>。
     *
     * <p><strong>正文不入变更记录</strong>（脱敏纪律）：只记 {@code "<已填写>"}，
     * 表示「它变了」这个事实，不记内容本身。
     *
     * @param incoming  客户端传入的新值（{@code null} = 清空）
     * @param current   当前值（用于判断是否真的变了）
     * @param fieldName 字段名（写入变更记录的键）
     * @param setter    写回字段的方式
     */
    private void applyText(String incoming, String current, String fieldName,
                           Consumer<String> setter) {
        String normalized = blankToNull(incoming);
        if (Objects.equals(current, normalized)) {
            return;
        }
        changeSet = changeSet.plus(fieldName,
                current == null ? null : "<已填写>",
                normalized == null ? null : "<已填写>");
        setter.accept(normalized);
    }

    private static String requireTitle(String title) {
        if (title == null || title.isBlank()) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_TITLE_REQUIRED, "用例标题不能为空");
        }
        String trimmed = title.trim();
        if (trimmed.length() > MAX_TITLE_LENGTH) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_TITLE_TOO_LONG,
                    "用例标题不能超过 " + MAX_TITLE_LENGTH + " 个字符");
        }
        return trimmed;
    }

    private static String normalizeCaseType(String value) {
        if (value == null || value.isBlank()) {
            return DEFAULT_CASE_TYPE;
        }
        String normalized = value.trim().toUpperCase();
        if (!ALLOWED_CASE_TYPES.contains(normalized)) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "非法用例类型（允许 FUNCTIONAL/API/PERFORMANCE/SMOKE）：" + value);
        }
        return normalized;
    }

    private static String normalizeAutomationStatus(String value) {
        if (value == null || value.isBlank()) {
            return DEFAULT_AUTOMATION_STATUS;
        }
        String normalized = value.trim().toUpperCase();
        if (!ALLOWED_AUTOMATION_STATUSES.contains(normalized)) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "非法自动化状态（允许 MANUAL/AUTOMATED）：" + value);
        }
        return normalized;
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > MAX_TEXT_LENGTH) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_TEXT_TOO_LONG,
                    "文本内容不能超过 " + MAX_TEXT_LENGTH + " 个字符");
        }
        return trimmed;
    }

    // ── 访问器（**无 setter**：可变性只经上述业务方法） ──────────

    /** @return 主键，新建时为 {@code null} */
    public Long id() {
        return id;
    }

    /** @return 租户标识 */
    public long tenantId() {
        return tenantId;
    }

    /** @return 所属 M06 项目 */
    public long projectId() {
        return projectId;
    }

    /** @return 所属 M09 测试项目 */
    public long testProjectId() {
        return testProjectId;
    }

    /** @return 所属套件，{@code null} 表示未分组 */
    public Long testSuiteId() {
        return testSuiteId;
    }

    /** @return 用例编码 */
    public TestCaseCode code() {
        return code;
    }

    /** @return 标题 */
    public String title() {
        return title;
    }

    /** @return 描述，可空 */
    public String description() {
        return description;
    }

    /** @return 前置条件，可空 */
    public String precondition() {
        return precondition;
    }

    /** @return 用例级预期结果，可空（**与步骤级的同名不同物**） */
    public String expectedResult() {
        return expectedResult;
    }

    /** @return 状态 */
    public TestCaseStatus status() {
        return status;
    }

    /** @return 优先级（M04 字典 item code），可空 */
    public String priority() {
        return priority;
    }

    /** @return 用例类型（FUNCTIONAL / API / PERFORMANCE / SMOKE） */
    public String caseType() {
        return caseType;
    }

    /** @return 自动化状态（MANUAL / AUTOMATED） */
    public String automationStatus() {
        return automationStatus;
    }

    /** @return 关联需求，可空 */
    public Long requirementId() {
        return requirementId;
    }

    /** @return 关联任务/缺陷，可空 */
    public Long taskId() {
        return taskId;
    }

    /** @return 乐观锁版本 */
    public long version() {
        return version;
    }

    /** @return 业务版本号（最新一版的 {@code versionNo}，没生成过为 0） */
    public int currentVersionNo() {
        return currentVersionNo;
    }

    /** @return 步骤列表 */
    public TestCaseStepList steps() {
        return steps;
    }

    /** @return 创建时间 */
    public Instant createdAt() {
        return createdAt;
    }

    /** @return 创建人 */
    public String createdBy() {
        return createdBy;
    }

    /** @return 更新时间 */
    public Instant updatedAt() {
        return updatedAt;
    }

    /** @return 更新人 */
    public String updatedBy() {
        return updatedBy;
    }

    /** @return 本次累积的字段级变更（命令服务据此写变更记录与发事件） */
    public ChangeSet changeSet() {
        return changeSet;
    }

    /** @return 当前状态下允许的动作（**由状态机唯一决定**，供 {@code allowedActions}） */
    public Set<String> allowedActions() {
        return STATUS_POLICY.allowedActions(status);
    }
}

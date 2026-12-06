package com.nexora.requirement.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.requirement.domain.RequirementErrorCode;
import com.nexora.requirement.domain.service.RequirementStatusPolicy;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * 需求（聚合根，<strong>8 态状态机的主体</strong>）。
 *
 * <p>它是 M07 的主体。层级结构（{@code parentId} / {@code path} / {@code depth}）
 * <strong>在同一个聚合内</strong>，但父子是<strong>聚合间引用</strong>而不是「树聚合」：
 * 树的不变式（环、树深、同项目）由
 * {@link com.nexora.requirement.domain.service.RequirementHierarchyPolicy}
 * 在命令服务的事务内强制（决策 D21）。
 *
 * <p><strong>状态机：先校验状态，再产生副作用</strong>（决策 D8）——这是本类最重要的纪律。
 * 每个流转方法的结构<strong>不可调换</strong>：
 *
 * <pre>
 * public RequirementMutation approve(...) {
 *     RequirementStatus target = requireTransition(APPROVED);  // ① 状态机校验（不通过直接抛，无任何副作用）
 *     ...                                                      // ② 其它单行不变式校验
 *     return new RequirementMutation(新实例, changeSet);        // ③ 校验通过才产生副作用
 * }
 * </pre>
 *
 * <table border="1">
 *   <caption>若把「产生副作用」提到「状态机校验」之前会怎样</caption>
 *   <tr><th>动作</th><th>后果</th></tr>
 *   <tr><td>{@code cancel} + 级联</td>
 *       <td>先级联取消子需求，再校验「父是否可取消」→ 父校验失败时子需求已经被改了
 *           （若事务边界写错或用了 {@code REQUIRES_NEW}）</td></tr>
 *   <tr><td>{@code complete}</td>
 *       <td>先改状态为 {@code DONE}，再检查子需求 → 检查失败抛异常，
 *           若异常被吞掉（例如在 {@code @ApplicationModuleListener} 里），状态已落库</td></tr>
 *   <tr><td>{@code approve}</td>
 *       <td>先写变更记录 + 发事件，再做四眼校验 → 校验失败时变更记录已经追加</td></tr>
 * </table>
 *
 * <p><strong>为什么聚合自己校验，而不只靠应用层的 Policy</strong>（双重保险）：
 * 应用层的 Policy 调用给出<strong>明确的失败原因</strong>；聚合的自校验防止
 * <strong>新增的命令服务忘记调用 Policy</strong>。领域对象是最后一道防线，
 * 它自己不允许进入非法状态。因此本类持有一个静态的策略实例——
 * 领域对象必须能在没有任何注入的情况下自校验。策略无状态，两个实例行为完全一致。
 *
 * <p><strong>跨聚合不变式不在本类</strong>：{@code complete} 要求「所有子需求终态」，
 * 而子需求是别的聚合实例，本类看不到。该判定由命令服务在调用 {@code complete}
 * <strong>之前</strong>用 {@code RequirementHierarchyPolicy.requireChildrenDone} 完成
 * ——顺序仍然是「先校验、后副作用」。
 *
 * <p><strong>两个标识都存</strong>（{@code 02-domain-model.md} §2.1）：
 *
 * <table border="1">
 *   <caption>createdBy 与 createdByEmployeeId 不能互相推导</caption>
 *   <tr><th>字段</th><th>用途</th><th>标识空间</th></tr>
 *   <tr><td>{@code createdBy}</td>
 *       <td>审计、{@code SELF} 降级路径的匹配、变更记录的 {@code operator_id}</td>
 *       <td><strong>账号标识</strong>（IAM 用户数字主键的字符串）</td></tr>
 *   <tr><td>{@code createdByEmployeeId}</td>
 *       <td><strong>四眼原则比对</strong></td>
 *       <td><strong>员工标识</strong>（M02 的 {@code employee.id}）</td></tr>
 * </table>
 * 若只存 {@code createdBy} 并拿它与「当前操作人的员工 id」比对，会
 * <strong>永不相等或错误相等</strong>，而这类错误不会报错，只表现为「四眼原则失效」。
 *
 * <p><strong>{@code version} 的语义</strong>：它是<strong>加载时的版本</strong>，
 * 由仓储在 SQL 里做 {@code version = version + 1}。聚合本身不递增它——
 * 递增后如果事务回滚，内存里的版本与库里的不一致，而调用方通常还会继续用这个对象。
 *
 * <p><strong>刻意不在本聚合上的字段</strong>：{@code organizationId}
 * （归属 = 项目的归属，单一真相，决策 D44）、{@code childCount} / {@code commentCount}
 * （派生计数会漂移，用子查询）、{@code customFields}（权威在 M04）、
 * 自定义字段取值（走 M04 的 Facade）。
 *
 * @param id                   主键，未持久化时为 {@code null}
 * @param tenantId             租户标识（隔离第一维，必须为正数）
 * @param projectId            项目归属；{@code DRAFT} 时可为 {@code null}
 * @param code                 需求编码（租户内唯一，后端生成）
 * @param title                标题
 * @param description          正文（Markdown 纯文本），可为 {@code null}，≤ 20000 字符
 * @param requirementType      类型
 * @param status               状态
 * @param priority             优先级（M04 {@code PRIORITY} 字典的 item code），可为 {@code null}
 * @param parentId             父需求；{@code null} = 根
 * @param path                 物化路径（{@code /12/45/}，首尾都有斜杠，末段是自身 id）
 * @param depth                深度（0 / 1 / 2）
 * @param ownerEmployeeId      负责人（<strong>锚定员工</strong>），可为 {@code null}
 * @param dueDate              截止日期，可为 {@code null}
 * @param createdByEmployeeId  创建者的<strong>员工标识</strong>（四眼原则比对用），可为 {@code null}
 * @param submittedAt          首次提交时间（{@code resubmit} 不更新它，决策 D46）
 * @param approvedAt           批准时间（记录「曾经批准过」这一历史事实）
 * @param rejectReason         驳回理由；{@code status = REJECTED} 时必有值
 * @param completedAt          完成时间；{@code status = DONE} 时必有值
 * @param cancelledAt          取消时间；{@code status = CANCELLED} 时必有值
 * @param cancelledReason      取消理由；{@code status = CANCELLED} 时必有值
 * @param version              乐观锁版本（加载时的值）
 * @param createdAt            创建时间
 * @param createdBy            创建人（<strong>账号标识</strong>），可为 {@code null}
 * @param updatedAt            更新时间
 * @param updatedBy            更新人（账号标识），可为 {@code null}
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record Requirement(
        Long id,
        long tenantId,
        Long projectId,
        RequirementCode code,
        RequirementTitle title,
        String description,
        RequirementType requirementType,
        RequirementStatus status,
        RequirementPriority priority,
        Long parentId,
        RequirementPath path,
        int depth,
        Long ownerEmployeeId,
        LocalDate dueDate,
        Long createdByEmployeeId,
        Instant submittedAt,
        Instant approvedAt,
        String rejectReason,
        Instant completedAt,
        Instant cancelledAt,
        String cancelledReason,
        long version,
        Instant createdAt,
        String createdBy,
        Instant updatedAt,
        String updatedBy,
        String acceptanceCriteria,
        Integer storyPoints) {

    /** 正文最大长度，与库层 {@code requirement.description varchar(20000)} 一致。 */
    public static final int MAX_DESCRIPTION_LENGTH = 20000;

    /** 验收标准最大长度。 */
    public static final int MAX_ACCEPTANCE_CRITERIA_LENGTH = 10000;

    /** 故事点上限。 */
    public static final int MAX_STORY_POINTS = 1000;

    /**
     * 状态机策略实例。
     *
     * <p>领域对象必须能在<strong>没有任何注入</strong>的情况下自校验——它是
     * 「新增的命令服务忘了调用 Policy」时的最后一道防线。本类无状态策略因此
     * 持有一个静态实例；应用层从容器拿到的同类实例行为完全一致
     * （{@code RequirementStatusPolicy} 没有任何字段）。
     */
    private static final RequirementStatusPolicy STATUS_POLICY = new RequirementStatusPolicy();

    /**
     * 构造需求并校验<strong>单行内可判定</strong>的不变式。
     *
     * <p>需要跨行（编码唯一、子需求是否终态）或需要跨聚合（树深、环、同项目）
     * 的规则分别由仓储与领域服务承担。
     *
     * <p><strong>关于物化路径的中间态</strong>：创建走「两步插入」（决策 D53），
     * 第一步的 {@code path} 是占位值 {@code /0/}，此时
     * 「{@code path} 的段数 − 1 = {@code depth}」与「末段 = 自身 id」都<strong>还不成立</strong>。
     * 因此这两条只在路径<strong>不是占位值</strong>时校验；第二步回填后由
     * {@link #withPersistedIdentity(long, RequirementPath)} 重新构造并校验。
     *
     * @throws NexoraException 违反不变式
     */
    public Requirement {
        Objects.requireNonNull(code, "需求编码不能为空");
        Objects.requireNonNull(title, "需求标题不能为空");
        Objects.requireNonNull(requirementType, "需求类型不能为空");
        Objects.requireNonNull(status, "需求状态不能为空");
        Objects.requireNonNull(path, "需求路径不能为空");

        if (tenantId <= 0) {
            // 不支持平台级需求：需求必然属于某个租户（03-database-design.md §2.1）。
            // 库层也没有 DEFAULT 0——给默认值会让「忘了带租户」静默落成平台级数据。
            // 用平台的 TENANT_REQUIRED（契约里没有「租户非法」这一项，而它正是该场景的语义）
            throw new NexoraException(
                    ErrorCode.TENANT_REQUIRED,
                    "需求必须归属某个租户（tenantId > 0），实际：" + tenantId);
        }
        if (description != null && description.length() > MAX_DESCRIPTION_LENGTH) {
            // 契约里没有「正文非法」这一项错误码，用平台通用 400 而不是借用一个语义不符的
            // 业务码（借 REQUIREMENT_TITLE_INVALID 会让前端把正文问题提示成「标题不合法」）。
            // M06 对「描述超长 / 起止日期颠倒」采用了同样的处理
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "需求正文长度不能超过 " + MAX_DESCRIPTION_LENGTH
                            + "，实际：" + description.length());
        }
        if (depth < 0) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_PATH_INVALID, "深度不能为负数：" + depth);
        }
        if ((parentId == null) != (depth == 0)) {
            // 双向蕴含：两个字段必须一致，否则「读代码的人不知道该信哪个」
            // （库层 ck_requirement_depth_parent 同一条规则）
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_PATH_INVALID,
                    "父需求与深度必须一致：parentId=" + parentId + "、depth=" + depth);
        }
        if (path.isPlaceholder()) {
            if (id != null) {
                // 占位路径配已分配的 id，说明「两步插入」的第二步漏执行了。
                // 这是**可被巡检发现**的异常（SELECT ... WHERE path = '/0/'），
                // 而不是静默的树节点消失
                throw new NexoraException(
                        RequirementErrorCode.REQUIREMENT_PATH_INVALID,
                        "占位路径 /0/ 不应出现在已持久化（id=" + id + "）的需求上");
            }
        } else {
            if (path.depth() != depth) {
                throw new NexoraException(
                        RequirementErrorCode.REQUIREMENT_PATH_INVALID,
                        "深度与路径段数不一致：depth=" + depth + "、path=" + path.value());
            }
            if (id != null && !path.lastSegment().equals(String.valueOf(id))) {
                throw new NexoraException(
                        RequirementErrorCode.REQUIREMENT_PATH_INVALID,
                        "路径末段必须等于自身 id：path=" + path.value() + "、id=" + id);
            }
        }
        if (status != RequirementStatus.DRAFT && projectId == null) {
            // 库层 ck_requirement_project_required_after_draft 同一条规则：
            // 没有项目的需求提交后除了创建者没人看得见，评审永远无法完成且不报错
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_PROJECT_REQUIRED,
                    "状态 " + status + " 的需求必须关联项目");
        }
        if (status == RequirementStatus.REJECTED
                && (rejectReason == null || rejectReason.isBlank())) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_REJECT_REASON_REQUIRED,
                    "REJECTED 状态必须有驳回理由");
        }
        if ((status == RequirementStatus.CANCELLED) != (cancelledAt != null)) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_CANCEL_REASON_REQUIRED,
                    "取消状态与取消时间必须同时成立或同时不成立，当前 status=" + status
                            + "、cancelledAt=" + cancelledAt);
        }
        if (status == RequirementStatus.CANCELLED
                && (cancelledReason == null || cancelledReason.isBlank())) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_CANCEL_REASON_REQUIRED,
                    "CANCELLED 状态必须有取消理由");
        }
        if ((status == RequirementStatus.DONE) != (completedAt != null)) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_STATUS_TRANSITION_INVALID,
                    "完成状态与完成时间必须同时成立或同时不成立，当前 status=" + status
                            + "、completedAt=" + completedAt);
        }
        if (status.requiresApprovalStamp() && approvedAt == null) {
            // **单向蕴含**：这三个状态要求「曾经批准过」；反过来不成立
            // （APPROVED → CANCELLED 之后 approvedAt 仍然保留）
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_STATUS_TRANSITION_INVALID,
                    "状态 " + status + " 必须有批准时间（批准是不可撤销的历史事实）");
        }
        if (acceptanceCriteria != null
                && acceptanceCriteria.length() > MAX_ACCEPTANCE_CRITERIA_LENGTH) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "验收标准长度不能超过 " + MAX_ACCEPTANCE_CRITERIA_LENGTH
                            + "，实际：" + acceptanceCriteria.length());
        }
        if (storyPoints != null && (storyPoints < 0 || storyPoints > MAX_STORY_POINTS)) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "故事点必须在 0 到 " + MAX_STORY_POINTS + " 之间，实际：" + storyPoints);
        }
    }

    /** 兼容旧 26 参构造。 */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public Requirement(
            Long id,
            long tenantId,
            Long projectId,
            RequirementCode code,
            RequirementTitle title,
            String description,
            RequirementType requirementType,
            RequirementStatus status,
            RequirementPriority priority,
            Long parentId,
            RequirementPath path,
            int depth,
            Long ownerEmployeeId,
            LocalDate dueDate,
            Long createdByEmployeeId,
            Instant submittedAt,
            Instant approvedAt,
            String rejectReason,
            Instant completedAt,
            Instant cancelledAt,
            String cancelledReason,
            long version,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy) {
        this(id, tenantId, projectId, code, title, description, requirementType, status, priority,
                parentId, path, depth, ownerEmployeeId, dueDate, createdByEmployeeId, submittedAt,
                approvedAt, rejectReason, completedAt, cancelledAt, cancelledReason, version,
                createdAt, createdBy, updatedAt, updatedBy, null, null);
    }

    /**
     * 创建草稿需求（{@code DRAFT}，版本 0）。
     *
     * <p><strong>路径用占位值 {@code /0/}</strong>：{@code path} 的末段必须等于自身 id，
     * 而 id 由序列在 {@code INSERT} 时生成，因此仓储走两步插入，拿到 id 后回填
     * （决策 D53）。{@code depth} 则在创建时就确定——子需求的 depth 由父推得，
     * 与 {@code path} 的中间态无关（库层只约束「depth 与 parentId 是否为空一致」）。
     *
     * <p><strong>编码由 {@code RequirementCodePolicy} 生成</strong>（决策 D22），
     * 不由用户输入。若编码生成失败（如序列不可用），调用方应在事务内失败，
     * 不落任何数据。
     *
     * @param tenantId            租户标识
     * @param code                需求编码
     * @param title               标题
     * @param description         正文，可为 {@code null}
     * @param requirementType     类型
     * @param priority            优先级，可为 {@code null}
     * @param projectId           项目归属，可为 {@code null}（草稿可以没有项目）
     * @param parentId            父需求，可为 {@code null}
     * @param depth               深度（根为 0，子为父深度 + 1）
     * @param ownerEmployeeId     负责人，可为 {@code null}
     * @param dueDate             截止日期，可为 {@code null}
     * @param createdBy           创建人账号标识，可为 {@code null}
     * @param createdByEmployeeId 创建人员工标识，可为 {@code null}
     * @return 新草稿需求
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static Requirement createDraft(
            long tenantId,
            RequirementCode code,
            RequirementTitle title,
            String description,
            RequirementType requirementType,
            RequirementPriority priority,
            Long projectId,
            Long parentId,
            int depth,
            Long ownerEmployeeId,
            LocalDate dueDate,
            String createdBy,
            Long createdByEmployeeId) {
        return createDraft(
                tenantId, code, title, description, requirementType, priority, projectId,
                parentId, depth, ownerEmployeeId, dueDate, null, null,
                createdBy, createdByEmployeeId);
    }

    /** 创建草稿需求（含验收标准与故事点）。 */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static Requirement createDraft(
            long tenantId,
            RequirementCode code,
            RequirementTitle title,
            String description,
            RequirementType requirementType,
            RequirementPriority priority,
            Long projectId,
            Long parentId,
            int depth,
            Long ownerEmployeeId,
            LocalDate dueDate,
            String acceptanceCriteria,
            Integer storyPoints,
            String createdBy,
            Long createdByEmployeeId) {
        Instant now = Instant.now();
        return new Requirement(
                null,
                tenantId,
                projectId,
                code,
                title,
                description,
                requirementType,
                RequirementStatus.DRAFT,
                priority,
                parentId,
                RequirementPath.placeholder(),
                depth,
                ownerEmployeeId,
                dueDate,
                createdByEmployeeId,
                null,
                null,
                null,
                null,
                null,
                null,
                0L,
                now,
                createdBy,
                now,
                createdBy,
                acceptanceCriteria,
                storyPoints);
    }

    /**
     * 回填持久化标识与物化路径（「两步插入」的第二步，决策 D53）。
     *
     * <p>仓储在 {@code INSERT ... RETURNING id} 之后调用本方法得到<strong>完整</strong>的聚合，
     * 再回填 {@code path}。返回新实例而不是改字段——聚合是不可变的。
     *
     * <p>回填后会<strong>重新执行全部不变式校验</strong>（构造器），因此
     * 「末段 = 自身 id」「段数 − 1 = depth」这两条在此时才第一次真正生效。
     *
     * @param persistedId 数据库生成的 id
     * @param newPath     回填后的路径（根为 {@code /id/}，子为父路径 + id + {@code /}）
     * @return 带完整标识的聚合
     * @throws NexoraException 路径与 id / depth 不一致
     */
    public Requirement withPersistedIdentity(long persistedId, RequirementPath newPath) {
        if (newPath.isPlaceholder()) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_PATH_INVALID,
                    "回填路径不能仍是占位值 /0/");
        }
        return new Requirement(
                persistedId, tenantId, projectId, code, title, description, requirementType,
                status, priority, parentId, newPath, depth, ownerEmployeeId, dueDate,
                createdByEmployeeId, submittedAt, approvedAt, rejectReason, completedAt,
                cancelledAt, cancelledReason, version, createdAt, createdBy, updatedAt, updatedBy,
                acceptanceCriteria, storyPoints);
    }

    // ── 8 态流转（每个方法：先校验状态 → 再校验其它不变式 → 最后产生副作用）──────

    /**
     * 提交（{@code DRAFT → SUBMITTED}）。
     *
     * <p>副作用：写 {@code submittedAt}（<strong>只在首次提交时写</strong>，决策 D46——
     * 每次 {@code resubmit} 都更新会让它变成「最后一次提交时间」，
     * 而「首次提交时间」对「从提出到批准花了多久」的度量有用）。
     *
     * @param operator 操作人账号标识
     * @param now      操作时间
     * @return 变更后的聚合 + 变更集
     * @throws NexoraException 状态非法，或没有关联项目
     */
    public RequirementMutation submit(String operator, Instant now) {
        RequirementStatus target = requireTransition(RequirementStatus.SUBMITTED);
        if (projectId == null) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_PROJECT_REQUIRED,
                    "提交前必须关联项目（没有项目的需求提交后只有创建者可见，评审无法进行）");
        }
        List<ChangeSet.FieldChange> changes = new ArrayList<>();
        changes.add(new ChangeSet.FieldChange(FIELD_STATUS, status.name(), target.name()));
        Instant submitted = submittedAt != null ? submittedAt : now;
        if (submittedAt == null) {
            changes.add(new ChangeSet.FieldChange(
                    "submittedAt", null, String.valueOf(submitted)));
        }
        return mutate(
                b -> b.status(target).submittedAt(submitted).updatedAt(now).updatedBy(operator),
                changes);
    }

    /**
     * 开始评审（{@code SUBMITTED → REVIEWING}）。
     *
     * <p>副作用：无（仅状态）。{@code REVIEWING} 表达的是「评审人已接单」，
     * 因此它不改变任何时间戳。
     *
     * @param operator 操作人账号标识
     * @param now      操作时间
     * @return 变更后的聚合 + 变更集
     * @throws NexoraException 状态非法
     */
    public RequirementMutation startReview(String operator, Instant now) {
        RequirementStatus target = requireTransition(RequirementStatus.REVIEWING);
        return mutate(
                b -> b.status(target).updatedAt(now).updatedBy(operator),
                List.of(new ChangeSet.FieldChange(FIELD_STATUS, status.name(), target.name())));
    }

    /**
     * 批准（{@code SUBMITTED} / {@code REVIEWING} → {@code APPROVED}）。
     *
     * <p>副作用：写 {@code approvedAt}。它是<strong>历史事实</strong>——
     * 即使之后取消，它仍然保留（库层 {@code ck_requirement_approved_required}
     * 是单向蕴含，刻意如此）。
     *
     * <p><strong>四眼原则不在本方法内校验</strong>：它需要查 M02 才能判定例外
     * （创建者已离职），且「同一条规则只能有一处实现」——判定在
     * {@link com.nexora.requirement.domain.service.RequirementReviewPolicy}，
     * 由命令服务在本方法<strong>之前</strong>调用。顺序仍是先校验后副作用。
     *
     * @param operator 操作人账号标识
     * @param now      操作时间
     * @return 变更后的聚合 + 变更集
     * @throws NexoraException 状态非法
     */
    public RequirementMutation approve(String operator, Instant now) {
        RequirementStatus target = requireTransition(RequirementStatus.APPROVED);
        return mutate(
                b -> b.status(target).approvedAt(now).updatedAt(now).updatedBy(operator),
                List.of(new ChangeSet.FieldChange(FIELD_STATUS, status.name(), target.name())));
    }

    /**
     * 驳回（{@code SUBMITTED} / {@code REVIEWING} → {@code REJECTED}）。
     *
     * <p>副作用：写 {@code rejectReason}（必填）。
     *
     * <p><strong>理由全文不进变更记录的值</strong>：它与正文同理——理由可达 1000 字符，
     * 而 {@code old_value} / {@code new_value} 是 {@code varchar(512)}，
     * 截断后的「旧值」比没有更误导。因此变更记录只记「理由变了」。
     * 事件里更不放理由全文（可能含对个人的评价，{@code 02-domain-model.md} §11.2）。
     *
     * @param reason   驳回理由（必填）
     * @param operator 操作人账号标识
     * @param now      操作时间
     * @return 变更后的聚合 + 变更集
     * @throws NexoraException 状态非法，或理由为空
     */
    public RequirementMutation reject(RejectReason reason, String operator, Instant now) {
        RequirementStatus target = requireTransition(RequirementStatus.REJECTED);
        List<ChangeSet.FieldChange> changes = new ArrayList<>();
        changes.add(new ChangeSet.FieldChange(FIELD_STATUS, status.name(), target.name()));
        changes.add(new ChangeSet.FieldChange("rejectReason", null, null));
        return mutate(
                b -> b.status(target)
                        .rejectReason(reason.value())
                        .updatedAt(now)
                        .updatedBy(operator),
                changes);
    }

    /**
     * 重新提交（{@code REJECTED → SUBMITTED}）。
     *
     * <p>副作用：<strong>清空 {@code rejectReason}</strong>（旧理由不再适用于新一轮评审），
     * 并再次要求 {@code projectId} 非空。{@code submittedAt} <strong>不更新</strong>（决策 D46）。
     *
     * @param operator 操作人账号标识
     * @param now      操作时间
     * @return 变更后的聚合 + 变更集
     * @throws NexoraException 状态非法，或没有关联项目
     */
    public RequirementMutation resubmit(String operator, Instant now) {
        RequirementStatus target = requireTransition(RequirementStatus.SUBMITTED);
        if (projectId == null) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_PROJECT_REQUIRED,
                    "重新提交前必须关联项目");
        }
        List<ChangeSet.FieldChange> changes = new ArrayList<>();
        changes.add(new ChangeSet.FieldChange(FIELD_STATUS, status.name(), target.name()));
        if (rejectReason != null) {
            changes.add(new ChangeSet.FieldChange("rejectReason", null, null));
        }
        return mutate(
                b -> b.status(target).rejectReason(null).updatedAt(now).updatedBy(operator),
                changes);
    }

    /**
     * 开始实现（{@code APPROVED → IN_PROGRESS}）。
     *
     * @param operator 操作人账号标识
     * @param now      操作时间
     * @return 变更后的聚合 + 变更集
     * @throws NexoraException 状态非法
     */
    public RequirementMutation start(String operator, Instant now) {
        RequirementStatus target = requireTransition(RequirementStatus.IN_PROGRESS);
        return mutate(
                b -> b.status(target).updatedAt(now).updatedBy(operator),
                List.of(new ChangeSet.FieldChange(FIELD_STATUS, status.name(), target.name())));
    }

    /**
     * 完成（{@code IN_PROGRESS → DONE}）。
     *
     * <p>副作用：写 {@code completedAt}。
     *
     * <p><strong>「所有子需求终态」不在本方法内校验</strong>：子需求是别的聚合实例，
     * 本类看不到。命令服务必须在调用本方法<strong>之前</strong>用
     * {@code RequirementHierarchyPolicy.requireChildrenDone} 校验——
     * 顺序仍是先校验后副作用。
     *
     * @param operator 操作人账号标识
     * @param now      操作时间
     * @return 变更后的聚合 + 变更集
     * @throws NexoraException 状态非法
     */
    public RequirementMutation complete(String operator, Instant now) {
        RequirementStatus target = requireTransition(RequirementStatus.DONE);
        return mutate(
                b -> b.status(target).completedAt(now).updatedAt(now).updatedBy(operator),
                List.of(new ChangeSet.FieldChange(FIELD_STATUS, status.name(), target.name())));
    }

    /**
     * 重开（{@code DONE → IN_PROGRESS}，<strong>二次确认</strong>）。
     *
     * <p>副作用：<strong>清空 {@code completedAt}</strong>（库层
     * {@code ck_requirement_completed_consistency} 是双向蕴含：
     * 非 {@code DONE} 就不能有完成时间）。
     *
     * <p>二次确认由命令服务通过 {@code CommandSupport.requireConfirmed} 校验。
     *
     * @param operator 操作人账号标识
     * @param now      操作时间
     * @return 变更后的聚合 + 变更集
     * @throws NexoraException 状态非法
     */
    public RequirementMutation reopen(String operator, Instant now) {
        RequirementStatus target = requireTransition(RequirementStatus.IN_PROGRESS);
        List<ChangeSet.FieldChange> changes = new ArrayList<>();
        changes.add(new ChangeSet.FieldChange(FIELD_STATUS, status.name(), target.name()));
        if (completedAt != null) {
            changes.add(new ChangeSet.FieldChange(
                    "completedAt", String.valueOf(completedAt), null));
        }
        return mutate(
                b -> b.status(target).completedAt(null).updatedAt(now).updatedBy(operator),
                changes);
    }

    /**
     * 取消（六态 → {@code CANCELLED}，终态，<strong>二次确认</strong>）。
     *
     * <p>副作用：写 {@code cancelledAt} + {@code cancelledReason}（必填）。
     *
     * <p><strong>级联取消不在本方法内</strong>：它要改别的聚合实例，由命令服务在
     * 本方法<strong>之后</strong>对未终态的后代逐条调用 {@code cancel} 并逐条写变更记录与审计
     * （{@code 01-module-design.md} §4.3.5）。注意顺序——本方法先校验「父是否可取消」，
     * 校验通过后命令服务才去动子需求，避免「子被改了但父校验失败」。
     *
     * @param reason   取消理由（必填）
     * @param operator 操作人账号标识
     * @param now      操作时间
     * @return 变更后的聚合 + 变更集
     * @throws NexoraException 状态非法，或理由为空
     */
    public RequirementMutation cancel(CancelReason reason, String operator, Instant now) {
        RequirementStatus target = requireTransition(RequirementStatus.CANCELLED);
        List<ChangeSet.FieldChange> changes = new ArrayList<>();
        changes.add(new ChangeSet.FieldChange(FIELD_STATUS, status.name(), target.name()));
        changes.add(new ChangeSet.FieldChange("cancelledReason", null, null));
        return mutate(
                b -> b.status(target)
                        .cancelledAt(now)
                        .cancelledReason(reason.value())
                        .updatedAt(now)
                        .updatedBy(operator),
                changes);
    }

    /**
     * 更新基本信息（{@code PATCH} 语义：<strong>未提供的字段不修改</strong>）。
     *
     * <p>变更集由<strong>本方法</strong>产生（决策 D35）：逐字段比较当前值与
     * {@link RequirementEditor} 提供的值，只有真的变了才记一条。
     * 因此「打开详情页再保存」不会产生空变更记录
     * （{@link ChangeSet#isEmpty()} 为 {@code true} 时命令服务不写库）。
     *
     * <p><strong>正文只记「变了」</strong>：{@code description} 的
     * {@code oldValue} / {@code newValue} 都是 {@code null}——
     * 正文可能几千字，写进 {@code varchar(512)} 会被截断，截断后的「旧值」比没有更误导。
     *
     * <p><strong>只读状态拒绝</strong>：{@code DONE} / {@code CANCELLED} 的需求
     * 所有写操作都返回 {@code REQUIREMENT_STATUS_TRANSITION_INVALID}（409），
     * 但评论 / 附件仍可查看。
     *
     * @param editor   修改意图（含「哪些字段被提供」）
     * @param operator 操作人账号标识
     * @param now      操作时间
     * @return 变更后的聚合 + 变更集
     * @throws NexoraException 需求处于只读状态
     */
    public RequirementMutation updateBasicInfo(
            RequirementEditor editor, String operator, Instant now) {
        requireNotReadOnly("更新基本信息");
        List<ChangeSet.FieldChange> changes = new ArrayList<>();
        Builder builder = new Builder(this);

        String newTitle = title.value();
        if (editor.isPresent(RequirementEditor.FIELD_TITLE) && editor.title() != null) {
            RequirementTitle candidate = new RequirementTitle(editor.title());
            if (!candidate.equals(title)) {
                changes.add(new ChangeSet.FieldChange(
                        RequirementEditor.FIELD_TITLE, title.value(), candidate.value()));
                newTitle = candidate.value();
            }
        }

        // description 用「提供了就算变」的判定：null 表示清空，无法与旧值比较出「没变」
        String newDescription = description;
        if (editor.isPresent(RequirementEditor.FIELD_DESCRIPTION)
                && !Objects.equals(editor.description(), description)) {
            changes.add(new ChangeSet.FieldChange(
                    RequirementEditor.FIELD_DESCRIPTION, null, null));
            newDescription = editor.description();
        }

        RequirementPriority newPriority = priority;
        if (editor.isPresent(RequirementEditor.FIELD_PRIORITY)) {
            RequirementPriority candidate =
                    editor.priority() == null ? null : new RequirementPriority(editor.priority());
            if (!Objects.equals(candidate, priority)) {
                changes.add(new ChangeSet.FieldChange(
                        RequirementEditor.FIELD_PRIORITY,
                        priority == null ? null : priority.code(),
                        candidate == null ? null : candidate.code()));
                newPriority = candidate;
            }
        }

        Long newOwner = ownerEmployeeId;
        if (editor.isPresent(RequirementEditor.FIELD_OWNER_EMPLOYEE_ID)
                && !Objects.equals(editor.ownerEmployeeId(), ownerEmployeeId)) {
            // 负责人变更是高危动作（决策 D64）：命令服务需要额外写一条
            // highRisk 审计 requirement.owner-change
            changes.add(new ChangeSet.FieldChange(
                    RequirementEditor.FIELD_OWNER_EMPLOYEE_ID,
                    ownerEmployeeId == null ? null : String.valueOf(ownerEmployeeId),
                    editor.ownerEmployeeId() == null
                            ? null : String.valueOf(editor.ownerEmployeeId())));
            newOwner = editor.ownerEmployeeId();
        }

        LocalDate newDueDate = dueDate;
        if (editor.isPresent(RequirementEditor.FIELD_DUE_DATE)
                && !Objects.equals(editor.dueDate(), dueDate)) {
            changes.add(new ChangeSet.FieldChange(
                    RequirementEditor.FIELD_DUE_DATE,
                    dueDate == null ? null : String.valueOf(dueDate),
                    editor.dueDate() == null ? null : String.valueOf(editor.dueDate())));
            newDueDate = editor.dueDate();
        }

        RequirementType newType = requirementType;
        if (editor.isPresent(RequirementEditor.FIELD_REQUIREMENT_TYPE)
                && editor.requirementType() != null
                && editor.requirementType() != requirementType) {
            // 类型与深度**不绑定**（决策 D24）：改类型不校验 expectedDepth，
            // 否则「把子需求提升为独立需求」会变成两步操作
            changes.add(new ChangeSet.FieldChange(
                    RequirementEditor.FIELD_REQUIREMENT_TYPE,
                    requirementType.name(), editor.requirementType().name()));
            newType = editor.requirementType();
        }

        Long newProjectId = projectId;
        if (editor.isPresent(RequirementEditor.FIELD_PROJECT_ID)
                && !Objects.equals(editor.projectId(), projectId)) {
            if (status != RequirementStatus.DRAFT || projectId != null || editor.projectId() == null) {
                throw new NexoraException(
                        ErrorCode.BAD_REQUEST,
                        "仅支持为未关联项目的草稿需求绑定所属项目");
            }
            changes.add(new ChangeSet.FieldChange(
                    RequirementEditor.FIELD_PROJECT_ID,
                    null,
                    String.valueOf(editor.projectId())));
            newProjectId = editor.projectId();
        }

        String newAcceptanceCriteria = acceptanceCriteria;
        if (editor.isPresent(RequirementEditor.FIELD_ACCEPTANCE_CRITERIA)
                && !Objects.equals(editor.acceptanceCriteria(), acceptanceCriteria)) {
            changes.add(new ChangeSet.FieldChange(
                    RequirementEditor.FIELD_ACCEPTANCE_CRITERIA, null, null));
            newAcceptanceCriteria = editor.acceptanceCriteria();
        }

        Integer newStoryPoints = storyPoints;
        if (editor.isPresent(RequirementEditor.FIELD_STORY_POINTS)
                && !Objects.equals(editor.storyPoints(), storyPoints)) {
            changes.add(new ChangeSet.FieldChange(
                    RequirementEditor.FIELD_STORY_POINTS,
                    storyPoints == null ? null : String.valueOf(storyPoints),
                    editor.storyPoints() == null ? null : String.valueOf(editor.storyPoints())));
            newStoryPoints = editor.storyPoints();
        }

        return mutate(
                builder.projectId(newProjectId)
                        .title(new RequirementTitle(newTitle))
                        .description(newDescription)
                        .priority(newPriority)
                        .ownerEmployeeId(newOwner)
                        .dueDate(newDueDate)
                        .requirementType(newType)
                        .acceptanceCriteria(newAcceptanceCriteria)
                        .storyPoints(newStoryPoints)
                        .updatedAt(now)
                        .updatedBy(operator),
                changes);
    }

    /**
     * 移动需求（改父）。
     *
     * <p><strong>层级校验不在本方法内</strong>：环检测 / 树深 / 跨项目 / 子数上限需要
     * 看到父与子，由 {@code RequirementHierarchyPolicy.checkMove} 在命令服务里
     * <strong>先</strong>执行；本方法只负责在校验通过后改字段。
     * 后代的 {@code path} 前缀替换由仓储的批量 SQL 完成（同一事务）。
     *
     * @param newParentId 新父 id，{@code null} 表示提升为根
     * @param newPath     新路径（根为 {@code /id/}，子为父路径 + id + {@code /}）
     * @param newDepth    新深度（根为 0）
     * @param operator    操作人账号标识
     * @param now         操作时间
     * @return 变更后的聚合 + 变更集
     * @throws NexoraException 需求处于只读状态，或新路径与父 / 深度不一致
     */
    public RequirementMutation move(
            Long newParentId, RequirementPath newPath, int newDepth, String operator, Instant now) {
        requireNotReadOnly("移动需求");
        if ((newParentId == null) != (newDepth == 0)) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_PATH_INVALID,
                    "新父与深度必须一致：newParentId=" + newParentId + "、newDepth=" + newDepth);
        }
        if (newPath.depth() != newDepth) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_PATH_INVALID,
                    "新深度与路径段数不一致：newDepth=" + newDepth + "、newPath=" + newPath.value());
        }
        List<ChangeSet.FieldChange> changes = new ArrayList<>();
        changes.add(new ChangeSet.FieldChange(
                "parentId", parentId == null ? null : String.valueOf(parentId),
                newParentId == null ? null : String.valueOf(newParentId)));
        changes.add(new ChangeSet.FieldChange("path", path.value(), newPath.value()));
        changes.add(new ChangeSet.FieldChange(
                "depth", String.valueOf(depth), String.valueOf(newDepth)));
        return mutate(
                b -> b.parentId(newParentId)
                        .path(newPath)
                        .depth(newDepth)
                        .updatedAt(now)
                        .updatedBy(operator),
                changes);
    }

    // ── 派生判断 ──────────────────────────────────────────────────────

    /**
     * 是否为根需求。
     *
     * @return 无父返回 {@code true}
     */
    public boolean isRoot() {
        return parentId == null;
    }

    /**
     * 是否只读（{@code DONE} / {@code CANCELLED}）。
     *
     * @return 只读返回 {@code true}
     */
    public boolean isReadOnly() {
        return status.readOnly();
    }

    /**
     * 子树前缀（供仓储的 {@code LIKE :prefix || '%'} 使用，<strong>带尾斜杠</strong>）。
     *
     * @return 子树前缀
     */
    public String subtreePrefix() {
        return path.subtreePrefix();
    }

    /**
     * 是否尚未回填物化路径（创建事务的中间态）。
     *
     * @return 未回填返回 {@code true}
     */
    public boolean isPathPending() {
        return path.isPlaceholder();
    }

    // ── 内部 ─────────────────────────────────────────────────────────

    /** 变更记录里的状态字段名（命令服务据此把 change_type 映射为 {@code STATUS}）。 */
    private static final String FIELD_STATUS = "status";

    /**
     * 状态机校验（<strong>必须最先调用</strong>）。
     *
     * @param target 目标状态
     * @return {@code target}
     * @throws NexoraException 流转非法
     */
    private RequirementStatus requireTransition(RequirementStatus target) {
        return STATUS_POLICY.requireTransition(status, target);
    }

    /**
     * 只读状态拒绝写操作。
     *
     * @param action 动作描述，用于错误信息
     * @throws NexoraException 需求处于 {@code DONE} / {@code CANCELLED}
     */
    private void requireNotReadOnly(String action) {
        if (status.readOnly()) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_STATUS_TRANSITION_INVALID,
                    "需求处于 " + status + " 状态（只读），不允许" + action);
        }
    }

    /**
     * 用 {@link Builder} 应用变更并打包变更集。
     *
     * <p>所有流转方法都经由本方法返回——它保证「校验通过之后才构造新实例」，
     * 且新实例会重新执行全部不变式校验（构造器），因此不可能返回一个非法状态。
     *
     * @param mutator 变更应用函数
     * @param changes 变更集内容
     * @return 变更后的聚合 + 变更集
     */
    private RequirementMutation mutate(
            Consumer<Builder> mutator, List<ChangeSet.FieldChange> changes) {
        Builder builder = new Builder(this);
        mutator.accept(builder);
        return mutate(builder, changes);
    }

    /**
     * 用已填好字段的 {@link Builder} 打包变更集。
     *
     * <p><strong>为什么需要这个重载</strong>：{@code updateBasicInfo} 的
     * 「先逐字段比较、再决定改不改」无法写成一个 lambda——它的有效值是在
     * 若干个 {@code if} 分支里逐步确定的，而 Java 的 lambda
     * <strong>只能捕获最终变量</strong>。若为了绕过它而引入六个
     * {@code final} 影子变量，读者就得同时跟踪两套名字。
     * 直接构造 {@code Builder} 则让「哪些字段被改成了什么」只有一份表达。
     *
     * <p>它与上一个重载共享同一句返回，因此「变更集与聚合一定同批产生」
     * 这条约束仍然只有一处实现。
     *
     * @param builder 已填好字段的构造器
     * @param changes 变更集内容
     * @return 变更后的聚合 + 变更集
     */
    private RequirementMutation mutate(
            Builder builder, List<ChangeSet.FieldChange> changes) {
        return new RequirementMutation(builder.build(), new ChangeSet(changes));
    }

    /**
     * 需求的可变构造器（仅供本聚合的变更方法使用）。
     *
     * <p><strong>为什么需要它</strong>：聚合有 26 个组件，而一次变更通常只改 2–4 个。
     * 直接调用 26 个位置参数的构造器<strong>无法自证正确</strong>（把
     * {@code approvedAt} 与 {@code submittedAt} 写反了编译器不会报错），
     * 而按字段名逐个赋值把「改了哪几个字段」写在了调用点上。
     *
     * <p>它是 {@code private} 的嵌套类：可变状态<strong>不离开</strong>聚合边界，
     * 对外暴露的仍是不可变 record。
     */
    private static final class Builder {

        private Long id;
        private long tenantId;
        private Long projectId;
        private RequirementCode code;
        private RequirementTitle title;
        private String description;
        private RequirementType requirementType;
        private RequirementStatus status;
        private RequirementPriority priority;
        private Long parentId;
        private RequirementPath path;
        private int depth;
        private Long ownerEmployeeId;
        private LocalDate dueDate;
        private Long createdByEmployeeId;
        private Instant submittedAt;
        private Instant approvedAt;
        private String rejectReason;
        private Instant completedAt;
        private Instant cancelledAt;
        private String cancelledReason;
        private long version;
        private Instant createdAt;
        private String createdBy;
        private Instant updatedAt;
        private String updatedBy;
        private String acceptanceCriteria;
        private Integer storyPoints;

        Builder(Requirement source) {
            this.id = source.id();
            this.tenantId = source.tenantId();
            this.projectId = source.projectId();
            this.code = source.code();
            this.title = source.title();
            this.description = source.description();
            this.requirementType = source.requirementType();
            this.status = source.status();
            this.priority = source.priority();
            this.parentId = source.parentId();
            this.path = source.path();
            this.depth = source.depth();
            this.ownerEmployeeId = source.ownerEmployeeId();
            this.dueDate = source.dueDate();
            this.createdByEmployeeId = source.createdByEmployeeId();
            this.submittedAt = source.submittedAt();
            this.approvedAt = source.approvedAt();
            this.rejectReason = source.rejectReason();
            this.completedAt = source.completedAt();
            this.cancelledAt = source.cancelledAt();
            this.cancelledReason = source.cancelledReason();
            this.version = source.version();
            this.createdAt = source.createdAt();
            this.createdBy = source.createdBy();
            this.updatedAt = source.updatedAt();
            this.updatedBy = source.updatedBy();
            this.acceptanceCriteria = source.acceptanceCriteria();
            this.storyPoints = source.storyPoints();
        }

        Builder projectId(Long value) {
            this.projectId = value;
            return this;
        }

        Builder status(RequirementStatus value) {
            this.status = value;
            return this;
        }

        Builder title(RequirementTitle value) {
            this.title = value;
            return this;
        }

        Builder description(String value) {
            this.description = value;
            return this;
        }

        Builder requirementType(RequirementType value) {
            this.requirementType = value;
            return this;
        }

        Builder priority(RequirementPriority value) {
            this.priority = value;
            return this;
        }

        Builder parentId(Long value) {
            this.parentId = value;
            return this;
        }

        Builder path(RequirementPath value) {
            this.path = value;
            return this;
        }

        Builder depth(int value) {
            this.depth = value;
            return this;
        }

        Builder ownerEmployeeId(Long value) {
            this.ownerEmployeeId = value;
            return this;
        }

        Builder dueDate(LocalDate value) {
            this.dueDate = value;
            return this;
        }

        Builder submittedAt(Instant value) {
            this.submittedAt = value;
            return this;
        }

        Builder approvedAt(Instant value) {
            this.approvedAt = value;
            return this;
        }

        Builder rejectReason(String value) {
            this.rejectReason = value;
            return this;
        }

        Builder completedAt(Instant value) {
            this.completedAt = value;
            return this;
        }

        Builder cancelledAt(Instant value) {
            this.cancelledAt = value;
            return this;
        }

        Builder cancelledReason(String value) {
            this.cancelledReason = value;
            return this;
        }

        Builder updatedAt(Instant value) {
            this.updatedAt = value;
            return this;
        }

        Builder updatedBy(String value) {
            this.updatedBy = value;
            return this;
        }

        Builder acceptanceCriteria(String value) {
            this.acceptanceCriteria = value;
            return this;
        }

        Builder storyPoints(Integer value) {
            this.storyPoints = value;
            return this;
        }

        Requirement build() {
            return new Requirement(
                    id, tenantId, projectId, code, title, description, requirementType, status,
                    priority, parentId, path, depth, ownerEmployeeId, dueDate,
                    createdByEmployeeId, submittedAt, approvedAt, rejectReason, completedAt,
                    cancelledAt, cancelledReason, version, createdAt, createdBy, updatedAt,
                    updatedBy, acceptanceCriteria, storyPoints);
        }
    }
}

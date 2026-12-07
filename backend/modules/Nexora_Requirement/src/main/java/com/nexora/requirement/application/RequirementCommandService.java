package com.nexora.requirement.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import com.nexora.requirement.application.command.CreateRequirementCommand;
import com.nexora.requirement.application.command.UpdateRequirementCommand;
import com.nexora.requirement.domain.RequirementErrorCode;
import com.nexora.requirement.domain.event.RequirementCreatedEvent;
import com.nexora.requirement.domain.event.RequirementOwnerChangedEvent;
import com.nexora.requirement.domain.event.RequirementUpdatedEvent;
import com.nexora.requirement.domain.model.ChangeSet;
import com.nexora.requirement.domain.model.ProjectRole;
import com.nexora.requirement.domain.model.Requirement;
import com.nexora.requirement.domain.model.RequirementCode;
import com.nexora.requirement.domain.model.RequirementEditor;
import com.nexora.requirement.domain.model.RequirementMutation;
import com.nexora.requirement.domain.model.RequirementPriority;
import com.nexora.requirement.domain.model.RequirementStatus;
import com.nexora.requirement.domain.model.RequirementTemplate;
import com.nexora.requirement.domain.model.RequirementTitle;
import com.nexora.requirement.domain.model.RequirementType;
import com.nexora.requirement.domain.repository.RequirementRepository;
import com.nexora.requirement.domain.repository.RequirementTemplateRepository;
import com.nexora.requirement.domain.service.HierarchyCheckResult;
import com.nexora.requirement.domain.service.RequirementCodePolicy;
import com.nexora.requirement.domain.service.RequirementHierarchyPolicy;
import com.nexora.requirement.domain.service.RequirementPriorityValidator;
import com.nexora.requirement.infrastructure.OrganizationFacadeAdapter;
import com.nexora.requirement.infrastructure.SystemFacadeAdapter;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 需求主体字段的写用例（创建 / 更新基本信息）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.1 / §3.4。移动在
 * {@link RequirementMoveCommandService}，状态流转在
 * {@link RequirementTransitionService}，评审决策在
 * {@link RequirementReviewCommandService}；四者共用的落库与留痕动作在
 * {@link RequirementWriteSupport}。
 *
 * <p><strong>为什么按动作分成四个服务</strong>：本模块的写操作有三类<strong>完全不同</strong>
 * 的失败模式——「字段写错了」（本类）、「把整棵子树挪到了错误的位置」
 * （移动，会批量改后代的 {@code path}）、「状态机放过了一次非法流转」
 * （流转，18 条边 + 跨聚合前置条件）、「四眼原则被绕过」（评审，内控例外通道）。
 * 分成四个类之后，「一次改动影响了哪些用例」是一个可以用类名回答的问题；
 * 而「Service 不超过 500 行」的门禁（实施文档 §51）也让这个边界成为硬约束。
 *
 * <p><strong>两处硬约束的落地方式</strong>：
 *
 * <table border="1">
 *   <caption>横切约束</caption>
 *   <tr><th>约束</th><th>落地</th></tr>
 *   <tr><td>租户一律来自 {@code TenantContext}</td>
 *       <td>命令对象<strong>不含</strong> {@code tenantId}，租户由
 *           {@link RequirementAccessGuard#tenantId()} 取</td></tr>
 *   <tr><td>可见性 → 项目可写 → 项目角色 → 状态 → 乐观锁 的顺序</td>
 *       <td>一律走 {@link RequirementAccessGuard}，本类不自己拼条件</td></tr>
 * </table>
 *
 * <p><strong>创建刻意不写变更记录</strong>：{@code requirement_change_log.as_role}
 * 的库层 CHECK 只接受 {@code OWNER / MEMBER / VIEWER / GOVERNOR / SYSTEM}
 * （{@code V701__requirement_collaboration.sql}），而「创建」这一事实已经由
 * 审计动作 {@code requirement.create} / {@code .create-from-template} 与聚合自身的
 * {@code created_by} / {@code created_at} 承载；变更记录表的语义是
 * 「需求<strong>变了</strong>什么」。见汇报中的「与设计文档的差异」。
 */
@Service
public class RequirementCommandService {

    private final RequirementAccessGuard guard;
    private final RequirementRepository requirementRepository;
    private final RequirementTemplateRepository templateRepository;
    private final RequirementCodePolicy codePolicy;
    private final RequirementHierarchyPolicy hierarchyPolicy;
    private final RequirementPriorityValidator priorityValidator;
    private final RequirementCustomFieldService customFieldService;
    private final OrganizationFacadeAdapter organizationAdapter;
    private final SystemFacadeAdapter systemAdapter;
    private final RequirementWriteSupport writeSupport;

    /**
     * 构造服务。
     *
     * @param guard                 需求访问守卫
     * @param requirementRepository 需求仓储
     * @param templateRepository    模板仓储（从模板创建时的默认值来源）
     * @param codePolicy            编码生成策略（决策 D22：编码由后端生成）
     * @param hierarchyPolicy       层级策略（树深 / 子数上限 / 跨项目 / 环检测）
     * @param priorityValidator     优先级字典校验器
     * @param customFieldService    自定义字段用例（同一事务内校验与写入）
     * @param organizationAdapter   M02 适配器（负责人在职校验）
     * @param systemAdapter         M04 适配器（优先级字典）
     * @param writeSupport          公共落库与留痕动作
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public RequirementCommandService(
            RequirementAccessGuard guard,
            RequirementRepository requirementRepository,
            RequirementTemplateRepository templateRepository,
            RequirementCodePolicy codePolicy,
            RequirementHierarchyPolicy hierarchyPolicy,
            RequirementPriorityValidator priorityValidator,
            RequirementCustomFieldService customFieldService,
            OrganizationFacadeAdapter organizationAdapter,
            SystemFacadeAdapter systemAdapter,
            RequirementWriteSupport writeSupport) {
        this.guard = guard;
        this.requirementRepository = requirementRepository;
        this.templateRepository = templateRepository;
        this.codePolicy = codePolicy;
        this.hierarchyPolicy = hierarchyPolicy;
        this.priorityValidator = priorityValidator;
        this.customFieldService = customFieldService;
        this.organizationAdapter = organizationAdapter;
        this.systemAdapter = systemAdapter;
        this.writeSupport = writeSupport;
    }

    // ── 创建 ─────────────────────────────────────────────────────────────

    /**
     * 创建需求（初始状态 {@code DRAFT}）。
     *
     * <p>对应契约 §3.1。行为约定：
     * <ol>
     *   <li>编码由后端生成（决策 D22），用户不可指定；</li>
     *   <li>提供 {@code projectId} 时要求：项目可见 + 未归档 + 角色 {@code ≥ MEMBER}
     *       （治理者豁免）；</li>
     *   <li>提供 {@code templateId} 时用模板的默认值补齐，
     *       <strong>请求里显式给的字段优先</strong>；</li>
     *   <li>自定义字段与需求<strong>同一事务</strong>：校验失败则需求不创建
     *       （不能出现「需求建好了但字段报错」）；</li>
     *   <li>审计 {@code requirement.create}（携带 {@code templateId} 时用
     *       {@code requirement.create-from-template}）并发
     *       {@code RequirementCreatedEvent}。</li>
     * </ol>
     *
     * @param command 创建命令
     * @return 新需求标识
     * @throws NexoraException 标题非法 / 项目不可见或已归档 / 角色不足 /
     *                         父需求非法 / 优先级不在字典 / 自定义字段非法 / 依赖不可用
     */
    @Transactional
    public long create(CreateRequirementCommand command) {
        long tenantId = TenantContext.requireBusinessId(guard.tenantId());
        String operator = guard.operator();
        if (command == null || command.title() == null) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_TITLE_INVALID, "需求标题不能为空");
        }
        RequirementTitle title = new RequirementTitle(command.title());
        guard.requireProjectCreatable(command.projectId());

        RequirementTemplate template = resolveTemplate(tenantId, command);
        String description = command.description() != null
                ? command.description()
                : (template == null ? null : template.description());
        RequirementType type = command.requirementType() != null
                ? requireType(command.requirementType())
                : (template != null && template.defaultType() != null
                        ? template.defaultType() : RequirementType.STORY);
        RequirementPriority priority = resolvePriority(tenantId, command, template);
        Long ownerEmployeeId = command.ownerEmployeeId() != null
                ? command.ownerEmployeeId()
                : (template == null ? null : template.defaultOwnerEmployeeId());
        if (ownerEmployeeId != null) {
            organizationAdapter.requireActiveEmployee(tenantId, ownerEmployeeId);
        }
        LocalDate dueDate = command.dueDate() != null
                ? command.dueDate() : defaultDueDate(template);
        Map<Long, String> customFields = mergeCustomFields(command, template);
        customFieldService.validateValues(command.projectId(), customFields);

        Long parentId = command.parentId();
        int depth = 0;
        if (parentId != null) {
            Requirement parent = guard.requireVisibleRequirement(parentId);
            HierarchyCheckResult check = hierarchyPolicy.checkAttach(
                    parent, command.projectId(), requirementRepository.countChildren(tenantId, parentId));
            if (!check.ok()) {
                throw new NexoraException(check.errorCode(), check.message());
            }
            depth = check.newDepth();
        }

        // ⚠️ 必须用写路径的严格解析（requireCurrentEmployeeId），不能用 currentEmployeeId：
        // 后者在 M02 故障时降级为空，会把 created_by_employee_id 写成 null 而**创建照常成功**，
        // 于是 RequirementReviewPolicy 对该需求**永久放行**四眼原则（01 §4.3.4 的放行只用于
        // 「创建者没有员工档案」），创建者可以自批且无任何报错。
        // 门面返回空 Optional（确实没有员工档案，如平台管理员代建）仍照常创建。
        // 放在生成编码之前：被拒绝的创建不该消耗一个需求编码。
        Long creatorEmployeeId = guard.requireCurrentEmployeeId().orElse(null);

        RequirementCode code = codePolicy.next(tenantId);
        Requirement draft = Requirement.createDraft(
                tenantId, code, title, description, type, priority, command.projectId(),
                parentId, depth, ownerEmployeeId, dueDate,
                command.acceptanceCriteria(), command.storyPoints(),
                operator, creatorEmployeeId);
        Requirement saved = requirementRepository.insert(draft);
        if (!customFields.isEmpty()) {
            customFieldService.writeValues(saved.id(), customFields);
        }

        // 从模板创建是独立的审计动作（01-module-design.md §10）：
        // 「这个需求是从哪个模板来的」是排查「模板配错了」时的第一条线索，
        // 与「凭空创建」共用一条审计会让这条线索只能从 detail 里挖
        writeSupport.audit(
                saved.id(),
                command.templateId() == null
                        ? "requirement.create" : "requirement.create-from-template",
                false,
                "code=" + saved.code().value() + ", projectId=" + saved.projectId()
                        + ", parentId=" + parentId + ", templateId=" + command.templateId()
                        + ", asRole=" + guard.actorOf(saved).auditRoleName());
        writeSupport.publish(
                List.of(new RequirementCreatedEvent(
                        tenantId,
                        saved.id(),
                        saved.projectId(),
                        saved.code().value(),
                        saved.title().value(),
                        saved.requirementType().name(),
                        saved.status().name(),
                        saved.ownerEmployeeId(),
                        operator,
                        Instant.now())));
        return saved.id();
    }

    // ── 更新基本信息 ──────────────────────────────────────────────────────

    /**
     * 更新需求基本信息（{@code PATCH} 语义）。
     *
     * <p>对应契约 §3.4。三处值得单独说明：
     *
     * <table border="1">
     *   <caption>三个决策的落地</caption>
     *   <tr><th>项</th><th>实现</th></tr>
     *   <tr><td>{@code version} 必填</td>
     *       <td>缺失返回 400，<strong>不是</strong>「跳过检查」——
     *           那会让并发保护形同虚设</td></tr>
     *   <tr><td>负责人变更（决策 D64）</td>
     *       <td>不独立接口，但审计记<strong>两条</strong>：
     *           {@code requirement.update}（若还有别的字段变化）+
     *           高危的 {@code requirement.owner-change}</td></tr>
     *   <tr><td>M02 不可用时放行（决策 D63）</td>
     *       <td><strong>仅在负责人未被变更时</strong>：在职校验是增强。
     *           但 {@code ownerEmployeeId} 被<strong>赋值</strong>为一个非空员工时
     *           仍要求 M02 可用——那是核心（不能指派给一个无法验证是否在职的人）</td></tr>
     * </table>
     *
     * <p><strong>空更新不落库</strong>：变更集为空时直接返回，不审计、不发事件。
     * 让版本号凭空 +1 会让客户端的乐观锁在下一次提交时莫名冲突。
     *
     * @param requirementId 需求标识
     * @param command       更新命令
     * @throws NexoraException 不可见（404）／已归档（409）／角色不足（403）／
     *                         终态（409）／版本不匹配（409）／入参非法（400）／依赖不可用（503）
     */
    @Transactional
    public void update(long requirementId, UpdateRequirementCommand command) {
        long tenantId = guard.tenantId();
        String operator = guard.operator();
        if (command == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "更新请求不能为空");
        }
        RequirementAccessGuard.RequirementAccess access =
                guard.requireWritableRequirement(requirementId, ProjectRole.MEMBER);
        Requirement requirement = access.requirement();
        writeSupport.requireVersion(requirement, command.version());

        if (command.presentFields().contains(RequirementEditor.FIELD_PROJECT_ID)
                && !Objects.equals(command.projectId(), requirement.projectId())) {
            if (requirement.status() != RequirementStatus.DRAFT
                    || requirement.projectId() != null
                    || command.projectId() == null) {
                throw new NexoraException(
                        ErrorCode.BAD_REQUEST,
                        "仅支持为未关联项目的草稿需求绑定所属项目");
            }
            if (requirement.parentId() != null
                    || requirementRepository.countChildren(tenantId, requirementId) > 0) {
                throw new NexoraException(
                        ErrorCode.BAD_REQUEST,
                        "存在层级关联的草稿需求不可直接变更所属项目");
            }
            guard.requireProjectCreatable(command.projectId());
        }

        boolean ownerProvided =
                command.presentFields().contains(RequirementEditor.FIELD_OWNER_EMPLOYEE_ID);
        boolean ownerChanged = ownerProvided
                && !Objects.equals(command.ownerEmployeeId(), requirement.ownerEmployeeId());
        if (ownerChanged && command.ownerEmployeeId() != null) {
            organizationAdapter.requireActiveEmployee(tenantId, command.ownerEmployeeId());
        }
        if (command.presentFields().contains(RequirementEditor.FIELD_PRIORITY)
                && command.priority() != null) {
            requirePriorityInDictionary(tenantId, command.priority());
        }

        RequirementType parsedType = requireType(command.requirementType());
        RequirementMutation mutation = requirement.updateBasicInfo(
                command.toEditor(parsedType), operator, Instant.now());
        if (mutation.changeSet().isEmpty()) {
            return;
        }

        List<String> changedFields = mutation.changeSet().changes().stream()
                .map(ChangeSet.FieldChange::fieldName)
                .toList();
        List<String> otherFields = changedFields.stream()
                .filter(name -> !RequirementEditor.FIELD_OWNER_EMPLOYEE_ID.equals(name))
                .toList();

        List<Object> events = new ArrayList<>();
        if (!otherFields.isEmpty()) {
            events.add(new RequirementUpdatedEvent(
                    tenantId, requirementId, changedFields, operator, Instant.now()));
        }
        if (ownerChanged) {
            events.add(new RequirementOwnerChangedEvent(
                    tenantId, requirementId, requirement.ownerEmployeeId(),
                    command.ownerEmployeeId(), operator, Instant.now()));
        }
        writeSupport.persist(access, mutation, command.version(), events);

        if (!otherFields.isEmpty()) {
            writeSupport.audit(requirementId, "requirement.update", false,
                    "changedFields=" + changedFields + ", asRole=" + access.auditRole());
        }
        if (ownerChanged) {
            // 独立的动作名与高危标记（决策 D64）：与「改个标题」共用一条审计
            // 会让排查时无法区分
            writeSupport.audit(requirementId, "requirement.owner-change", true,
                    "oldOwner=" + requirement.ownerEmployeeId()
                            + ", newOwner=" + command.ownerEmployeeId()
                            + ", asRole=" + access.auditRole());
        }
    }

    // ── 内部 ─────────────────────────────────────────────────────────────

    /**
     * 解析模板（不存在 / 已停用 / 不适用于该项目时返回 404）。
     *
     * @param tenantId 租户标识
     * @param command  创建命令
     * @return 模板；未指定时为空
     * @throws NexoraException 模板不存在、已停用或不可用于该项目
     */
    private RequirementTemplate resolveTemplate(long tenantId, CreateRequirementCommand command) {
        if (command.templateId() == null) {
            return null;
        }
        return templateRepository.findById(tenantId, command.templateId())
                .filter(template -> template.availableFor(command.projectId()))
                .orElseThrow(() -> new NexoraException(
                        RequirementErrorCode.REQUIREMENT_TEMPLATE_NOT_FOUND,
                        "模板不存在、已停用或不可用于该项目：" + command.templateId()));
    }

    /**
     * 解析优先级（请求优先，其次模板默认值），并做字典校验。
     *
     * @param tenantId 租户标识
     * @param command  创建命令
     * @param template 模板，可为 {@code null}
     * @return 优先级；都为空时返回 {@code null}
     * @throws NexoraException 格式非法（400）／不在字典中（400）／字典不可用（503）
     */
    private RequirementPriority resolvePriority(
            long tenantId, CreateRequirementCommand command, RequirementTemplate template) {
        String code = command.priority() != null
                ? command.priority()
                : (template == null ? null : template.defaultPriority());
        if (code == null || code.isBlank()) {
            return null;
        }
        RequirementPriority priority = new RequirementPriority(code);
        requirePriorityInDictionary(tenantId, code);
        return priority;
    }

    /**
     * 断言优先级在 M04 的 {@code PRIORITY} 字典中。
     *
     * <p>先断言字典可用再读字典项：否则「字典不可用」会被读成
     * 「字典里没有任何优先级」，从而把 503 变成一个 400，把用户引向错误的修复方向。
     *
     * @param tenantId 租户标识
     * @param code     优先级编码
     * @throws NexoraException 不在字典中（400）／字典不可用（503）
     */
    private void requirePriorityInDictionary(long tenantId, String code) {
        systemAdapter.requireDictionaryAvailable();
        priorityValidator.requireValid(
                new RequirementPriority(code),
                systemAdapter.dictionaryItems(tenantId, RequirementPriorityValidator.DICTIONARY_TYPE));
    }

    /**
     * 计算模板的默认截止日期。
     *
     * <p>允许早于今天（{@code 02-domain-model.md} §2.10），因此这里不做任何
     * 「不能早于今天」的校验；偏移量范围由 {@code RequirementTemplate} 保证（0–365）。
     *
     * @param template 模板，可为 {@code null}
     * @return 截止日期；模板为空或未设偏移时返回 {@code null}
     */
    private LocalDate defaultDueDate(RequirementTemplate template) {
        if (template == null || template.defaultDueOffsetDays() == null) {
            return null;
        }
        return LocalDate.now().plusDays(template.defaultDueOffsetDays());
    }

    /**
     * 合并模板默认取值与请求取值（<strong>请求优先</strong>）。
     *
     * @param command  创建命令
     * @param template 模板，可为 {@code null}
     * @return 字段标识 → 取值
     */
    private Map<Long, String> mergeCustomFields(
            CreateRequirementCommand command, RequirementTemplate template) {
        Map<Long, String> merged = new LinkedHashMap<>();
        if (template != null && template.defaultCustomFields() != null) {
            merged.putAll(template.defaultCustomFields());
        }
        if (command.customFields() != null) {
            merged.putAll(command.customFields());
        }
        return merged;
    }

    /**
     * 解析需求类型名。
     *
     * <p>这是「外部类型名 → 枚举」的<strong>唯一</strong>转换点。
     *
     * @param raw 原始类型名，可为 {@code null}
     * @return 类型；入参为空时返回 {@code null}（表示「未传」）
     * @throws NexoraException 类型名非法
     */
    private RequirementType requireType(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return RequirementType.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "需求类型非法：" + raw, ex);
        }
    }
}

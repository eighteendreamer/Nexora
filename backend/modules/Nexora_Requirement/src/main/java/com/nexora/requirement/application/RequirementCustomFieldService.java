package com.nexora.requirement.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.Degradation;
import com.nexora.requirement.application.command.ReplaceRequirementCustomFieldValuesCommand;
import com.nexora.requirement.application.query.RequirementCustomFieldDefinitionView;
import com.nexora.requirement.application.query.RequirementCustomFieldView;
import com.nexora.requirement.domain.RequirementErrorCode;
import com.nexora.requirement.domain.model.ProjectRole;
import com.nexora.requirement.domain.model.Requirement;
import com.nexora.requirement.domain.model.RequirementEditor;
import com.nexora.requirement.domain.model.RequirementMutation;
import com.nexora.requirement.domain.repository.RequirementRepository;
import com.nexora.requirement.domain.service.RequirementCustomFieldValidator;
import com.nexora.requirement.infrastructure.OrganizationFacadeAdapter;
import com.nexora.requirement.infrastructure.ProjectFacadeAdapter;
import com.nexora.requirement.infrastructure.SystemFacadeAdapter;
import com.nexora.system.api.CustomFieldDefinitionSnapshot;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 需求级自定义字段用例（读取 + 校验 + 写入编排）。
 *
 * <p>对应 {@code 04-api-contract.md} §8。取值数据的<strong>权威在 M04</strong>
 * （{@code sys_custom_field_value}），M07 只做三件事：读合并、校验语义、编排写入。
 *
 * <p><strong>M07 不直接写 M04 的表</strong>：跨模块直接改数据库属明确禁止。
 * 合规路径是 M04 提供的写入门面（{@code CustomFieldWriteFacade}），
 * 本类只负责在调用它之前把<strong>业务语义</strong>校验完。
 *
 * <p><strong>校验分两层，缺一不可</strong>：
 *
 * <table border="1">
 *   <caption>两层校验</caption>
 *   <tr><th>层</th><th>校验什么</th><th>为什么必须在那一层</th></tr>
 *   <tr><td>M07（本类）</td>
 *       <td>字段存在且启用、必填已填、{@code user} / {@code department} / {@code project}
 *           引用指向本租户的有效对象</td>
 *       <td>引用有效性需要跨模块查询，M04 明确声明不校验业务语义——
 *           放进去会让 M04 依赖 M01–M03</td></tr>
 *   <tr><td>M04</td>
 *       <td>字段定义存在、属于同一个业务对象类型、取值能被字段类型解析（含必填）</td>
 *       <td>「同一规则只能有一个可信实现」：它同时服务 M04 的 HTTP 入口，
 *           在这里另写一遍必然与那边分叉</td></tr>
 * </table>
 *
 * <p><strong>写入通道缺失时直接失败（503）</strong>：拿不到写入门面就抛
 * {@code REQUIREMENT_CUSTOM_FIELD_UNAVAILABLE}，而不是静默丢弃取值——
 * 静默丢弃会让「用户以为填进去了」与「库里没有」同时成立，且无迹可查。
 *
 * <p><strong>乐观锁的实现方式（需要解释）</strong>：自定义字段取值存在 M04 的表里，
 * 本模块的 {@code requirement} 行上没有它们的版本。契约 §8.2 要求
 * 「自定义字段的写入也走需求的 {@code version}」，因此本类在写入前用一次
 * <strong>空变更的基本信息更新</strong>（{@code updateBasicInfo} + 空
 * {@link RequirementEditor}）把版本推进并刷新 {@code updated_at}：
 * 空变更不会写变更记录，但会让 {@code version} +1，于是并发的两次写入
 * 只有一次能成功（第二次拿到 {@code REQUIREMENT_CONCURRENT_MODIFICATION}）。
 * 若不推进版本，「两个标签页各改一半字段」会<strong>静默互相覆盖</strong>。
 */
@Service
public class RequirementCustomFieldService {

    /** 审计资源类型。 */
    private static final String RESOURCE_TYPE = "requirement";

    private final RequirementAccessGuard guard;
    private final RequirementRepository requirementRepository;
    private final RequirementCustomFieldValidator validator;
    private final ProjectFacadeAdapter projectAdapter;
    private final OrganizationFacadeAdapter organizationAdapter;
    private final SystemFacadeAdapter systemAdapter;
    private final AuditEventPublisher auditPublisher;

    /**
     * 构造服务。
     *
     * @param guard                 需求访问守卫
     * @param requirementRepository 需求仓储（推进乐观锁版本）
     * @param validator             自定义字段取值校验器（领域服务）
     * @param projectAdapter        M06 适配器（校验 {@code project} 类型引用）
     * @param organizationAdapter   M02 适配器（校验 {@code department} 引用）
     * @param systemAdapter         M04 适配器（定义 / 取值 / 写入门面）
     * @param auditPublisher        审计发布器
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public RequirementCustomFieldService(
            RequirementAccessGuard guard,
            RequirementRepository requirementRepository,
            RequirementCustomFieldValidator validator,
            ProjectFacadeAdapter projectAdapter,
            OrganizationFacadeAdapter organizationAdapter,
            SystemFacadeAdapter systemAdapter,
            AuditEventPublisher auditPublisher) {
        this.guard = guard;
        this.requirementRepository = requirementRepository;
        this.validator = validator;
        this.projectAdapter = projectAdapter;
        this.organizationAdapter = organizationAdapter;
        this.systemAdapter = systemAdapter;
        this.auditPublisher = auditPublisher;
    }

    /**
     * 读取需求的自定义字段（定义 + 取值合并）。
     *
     * <p>只返回<strong>启用中</strong>的定义：停用的定义不再展示，
     * 但历史取值不删——删掉会让「这条需求曾经填过什么」无从追溯。
     *
     * <p>M04 不可用时返回空结果（读降级），而不是让详情接口整体失败。
     *
     * @param requirementId 需求标识
     * @return 读模型；M04 不可用时为空
     * @throws NexoraException 需求不可见（404）／项目模块不可用（503）
     */
    @Transactional(readOnly = true)
    public RequirementCustomFieldView list(long requirementId) {
        long tenantId = guard.tenantId();
        guard.requireVisibleRequirement(requirementId);
        if (!systemAdapter.customFieldAvailable()) {
            return RequirementCustomFieldView.empty();
        }
        List<CustomFieldDefinitionSnapshot> definitions = systemAdapter.customFieldDefinitions(
                tenantId, RequirementCustomFieldValidator.ENTITY_TYPE);
        Map<Long, String> values = systemAdapter.customFieldValues(
                tenantId, RequirementCustomFieldValidator.ENTITY_TYPE, requirementId);
        return merge(definitions, values);
    }

    /**
     * 整体替换需求自定义字段取值（权限 {@code requirement:custom-field:manage}）。
     *
     * <p>顺序是「校验取值 → 断言写入通道 → 推进版本 → 写入」：
     * 取值本身不合法（类型不符 / 引用无效 / 必填缺失）必须先得到它应有的 400，
     * 而不是被依赖不可用的 503 掩盖。
     *
     * <p><strong>终态需求拒绝写入</strong>（决策 D66）：自定义字段是需求本身的属性，
     * 因此与 {@code PATCH} 一样受 {@code DONE} / {@code CANCELLED} 限制
     * （而评论与附件是协作痕迹，不受限制）。
     *
     * <p><strong>{@code values} 为空表示「不修改」，不是「清空全部」</strong>（2026-10-28 修正）：
     * 空集合不会写 M04、不推进版本、也不触发必填校验。要清空某个字段，提交该字段的空白值，
     * 它仍受必填与类型校验约束。原先把空集合当作「清空全部」，会绕过必填并删掉全部取值，
     * 与「必填字段缺失 → 400」的契约自相矛盾。
     *
     * @param requirementId 需求标识
     * @param command       替换命令
     * @throws NexoraException 不可见（404）／已归档（409）／角色不足（403）／
     *                         终态（409）／取值不合法（400）／版本不匹配（409）／依赖不可用（503）
     */
    @Transactional
    public void replaceValues(long requirementId, ReplaceRequirementCustomFieldValuesCommand command) {
        long tenantId = guard.tenantId();
        String operator = guard.operator();
        RequirementAccessGuard.RequirementAccess access =
                guard.requireWritableRequirement(requirementId, ProjectRole.MEMBER);
        Requirement requirement = access.requirement();
        if (requirement.isReadOnly()) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_STATUS_TRANSITION_INVALID,
                    "需求处于 " + requirement.status() + " 状态（只读），不允许修改自定义字段");
        }
        if (command == null || command.version() == null) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "替换自定义字段取值必须提供 version（乐观锁）");
        }
        Map<Long, String> values = command.values();
        if (values == null || values.isEmpty()) {
            // 空集合表示「不修改」，不是「清空全部」。
            //
            // 2026-10-28 用真实入口实测确认过两条相反结果：空集合会走到 M04 的
            // replaceValues，先 delete 该需求的全部取值，同时绕过必填校验；
            // 而同一字段传空白值却被 REQUIREMENT_CUSTOM_FIELD_REQUIRED 拒绝。
            // 对同一条规则给出两个答案，会让「必填」在清空路径上形同虚设。
            //
            // 因此这里直接返回：既不改数据，也不推进 version（没有发生变更，
            // 推进版本会让并发方误以为有人改过）。要清空某个字段，请提交
            // 该字段的空白值——那仍走整体替换，并照常受必填与类型校验约束。
            return;
        }
        validateValues(requirement.projectId(), values);
        systemAdapter.requireCustomFieldAvailable();
        requireVersion(requirement, command.version());

        // 空变更的「基本信息更新」：只推进 version 与 updated_at，不写变更记录
        RequirementMutation touch = requirement.updateBasicInfo(
                new RequirementEditor(Set.of(), null, null, null, null, null, null),
                operator,
                Instant.now());
        if (!requirementRepository.update(touch.requirement(), command.version())) {
            throw concurrent();
        }
        systemAdapter.replaceCustomFieldValues(
                tenantId, RequirementCustomFieldValidator.ENTITY_TYPE, requirementId, values);

        CommandSupport.audit(
                auditPublisher,
                RESOURCE_TYPE,
                "requirement.custom-field.update",
                String.valueOf(requirementId),
                false,
                // 只记「改了哪些字段标识」，**不含取值**：取值可能含敏感信息
                "fieldIds=" + values.keySet()
                        + ", asRole=" + access.auditRole());
    }

    /**
     * 校验一批取值（不落库）。
     *
     * <p>创建需求时也要走这里：契约 §3.1 要求「自定义字段与需求同一事务，
     * 若校验失败，需求不创建」——<strong>不能出现「需求建好了但字段报错」</strong>。
     * 因此创建路径先校验、后落库，让用户在没有任何写入发生时就拿到可修正的错误。
     *
     * @param projectId 需求（或将要创建的需求）的项目，用于 {@code project} 引用校验的旁证
     * @param values    字段标识 → 取值；{@code null} 或空表示本次不提交取值，无需校验
     * @throws NexoraException 取值不合法（400）／依赖不可用（503）
     */
    public void validateValues(Long projectId, Map<Long, String> values) {
        if (values == null || values.isEmpty()) {
            return;
        }
        long tenantId = guard.tenantId();
        systemAdapter.requireCustomFieldAvailable();
        // 写路径用 require* 版本：M04 调用抛异常时必须 503，
        // 不能降级成空列表——那会把「依赖挂了」报成「字段不存在」（400），
        // 让用户去改一个本来正确的输入。
        List<CustomFieldDefinitionSnapshot> definitions =
                systemAdapter.requireCustomFieldDefinitions(
                        tenantId, RequirementCustomFieldValidator.ENTITY_TYPE);
        validator.validate(
                tenantId,
                definitions,
                values,
                this::userExists,
                this::departmentExists,
                this::projectExistsAndNotArchived);
    }

    /**
     * 把取值写入 M04（调用其写入门面）。
     *
     * @param requirementId 需求标识
     * @param values        字段标识 → 取值；调用方保证非空（空集合在替换入口已按「不修改」返回）
     * @throws NexoraException 写入通道缺失（503）或取值被 M04 拒绝
     */
    public void writeValues(long requirementId, Map<Long, String> values) {
        systemAdapter.replaceCustomFieldValues(
                guard.tenantId(),
                RequirementCustomFieldValidator.ENTITY_TYPE,
                requirementId,
                values);
    }

    /**
     * 校验 {@code user} 类型引用。
     *
     * <p><strong>本模块不依赖 M03</strong>（{@code pom.xml} 刻意未引入 {@code iam.api}），
     * 因此用 M02 的「该账号在本租户内有员工档案」作为「用户引用有效」的判据。
     * 这比 M03 的判定<strong>更严</strong>（一个存在但没有员工档案的账号会被判无效），
     * 方向指向「拒绝写入」，不会造成越权。
     *
     * <p>M02 不可用时<strong>抛 503 而不是返回 {@code false}</strong>：
     * 后者会把「模块挂了」报成「引用的用户不存在」（400），把用户引向错误的修复方向。
     *
     * @param tenantId 租户标识
     * @param userId   用户标识
     * @return 存在返回 {@code true}
     */
    private boolean userExists(long tenantId, long userId) {
        organizationAdapter.requireAvailable();
        // ⚠️ 必须用 require* 版本，不能用 findEmployeeByUserIdQuietly（读路径）：
        // 后者在门面运行期抛异常时会降级成「查不到」，于是这里返回 false，
        // 上游把「组织模块挂了」报成 400「引用的用户不存在」——与本方法的 javadoc
        // 和 04 §1.7.2 都相反，用户会去改一个本来正确的输入。
        return organizationAdapter
                .requireEmployeeByUserId(tenantId, String.valueOf(userId))
                .isPresent();
    }

    /**
     * 校验 {@code department} 类型引用。
     *
     * <p>需求不挂企业，因此直接按部门标识查（M02 的 {@code findDepartment}）。
     * 租户隔离由 M02 保证——它不会返回别的租户的部门。
     *
     * @param tenantId     租户标识
     * @param departmentId 部门标识
     * @return 存在返回 {@code true}
     */
    private boolean departmentExists(long tenantId, long departmentId) {
        return organizationAdapter.requireDepartment(tenantId, departmentId).isPresent();
    }

    /**
     * 校验 {@code project} 类型引用。
     *
     * <p>刻意用「项目存在且未归档」而不是「项目对当前用户可见」：引用校验问的是
     * 「这个 id 指向的项目能不能挂上去」，而可见性是「当前用户能不能看见它」。
     * 两者混用会让「引用了不可见但合法的项目」被误判为无效。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @return 存在且未归档返回 {@code true}
     */
    private boolean projectExistsAndNotArchived(long tenantId, long projectId) {
        projectAdapter.requireAvailable();
        return projectAdapter.findProjectQuietly(tenantId, projectId)
                .filter(snapshot -> !"ARCHIVED".equals(snapshot.status()))
                .isPresent();
    }

    /**
     * 合并定义与取值。
     *
     * @param definitions 字段定义（M04 权威给出）
     * @param values      取值
     * @return 读模型
     */
    private RequirementCustomFieldView merge(
            List<CustomFieldDefinitionSnapshot> definitions, Map<Long, String> values) {
        Map<Long, String> actual = values == null ? Map.of() : values;
        List<RequirementCustomFieldDefinitionView> views = new ArrayList<>();
        Map<String, String> valueViews = new LinkedHashMap<>();
        for (CustomFieldDefinitionSnapshot definition : definitions) {
            if (definition == null || definition.id() == null || !definition.enabled()) {
                continue;
            }
            views.add(new RequirementCustomFieldDefinitionView(
                    definition.id(),
                    definition.code(),
                    definition.label(),
                    definition.fieldType(),
                    definition.required()));
            if (actual.containsKey(definition.id())) {
                valueViews.put(String.valueOf(definition.id()), actual.get(definition.id()));
            }
        }
        views.sort(Comparator.comparingLong(RequirementCustomFieldDefinitionView::id));
        return new RequirementCustomFieldView(views, valueViews);
    }

    /**
     * 校验乐观锁版本。
     *
     * @param requirement 需求
     * @param version     请求携带的版本
     * @throws NexoraException 版本不匹配
     */
    private void requireVersion(Requirement requirement, long version) {
        if (requirement.version() != version) {
            throw concurrent();
        }
    }

    /**
     * 构造并发冲突异常。
     *
     * @return 异常
     */
    private NexoraException concurrent() {
        return new NexoraException(
                RequirementErrorCode.REQUIREMENT_CONCURRENT_MODIFICATION,
                "需求已被他人修改，请刷新后重试");
    }

    /**
     * 本次读响应的降级记录（无降级时为空列表）。
     *
     * <p>与数据一起返回而不是只在日志里记：契约 §1.7 要求「前端必须展示降级提示」，
     * 而前端唯一的输入就是响应体。降级文案的定义在适配器里
     * （「同一规则只能有一个可信实现」），本方法只做转发。
     *
     * @return 降级记录
     */
    public List<Degradation> degradations() {
        return guard.degradations();
    }
}

package com.nexora.project.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.api.IamQueryFacade;
import com.nexora.project.application.command.ReplaceCustomFieldValuesCommand;
import com.nexora.project.application.query.ProjectCustomFieldView;
import com.nexora.project.domain.ProjectErrorCode;
import com.nexora.project.domain.model.ProjectRole;
import com.nexora.project.domain.model.ProjectVisibility;
import com.nexora.project.domain.repository.ProjectRepository;
import com.nexora.project.domain.service.ProjectCustomFieldValidator;
import com.nexora.project.infrastructure.OrganizationFacadeAdapter;
import com.nexora.system.api.CustomFieldDefinitionSnapshot;
import com.nexora.system.api.CustomFieldFacade;
import com.nexora.system.api.CustomFieldWriteFacade;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 项目级自定义字段用例（读取 + 校验 + 写入编排）。
 *
 * <p>对应 {@code 04-api-contract.md} §7。取值数据的<strong>权威在 M04</strong>
 * （{@code sys_custom_field_value}），M06 只做三件事：读合并、校验语义、编排写入。
 *
 * <p><strong>M06 不直接写 M04 的表</strong>（决策 D4）：跨模块直接改数据库属
 * §4.2 明确禁止。合规路径是 M04 提供写入门面——即
 * {@link CustomFieldWriteFacade}（{@code 01-module-design.md} §12 的「M04 必做改动」），
 * 本类只负责在调用它之前把<strong>业务语义</strong>校验完。
 *
 * <p><strong>校验分两层，缺一不可</strong>：
 *
 * <table border="1">
 *   <caption>两层校验</caption>
 *   <tr><th>层</th><th>校验什么</th><th>为什么必须在那一层</th></tr>
 *   <tr><td>M06（本类）</td>
 *       <td>字段存在且启用、必填已填、{@code user} / {@code department} / {@code project}
 *           引用指向本租户的有效对象</td>
 *       <td>引用有效性需要跨模块查询，M04 明确声明不校验业务语义（决策 D14）——
 *           放进去会让 M04 依赖 M01–M03</td></tr>
 *   <tr><td>M04（{@code CustomFieldCommandService}）</td>
 *       <td>字段定义存在、属于同一个业务对象类型、取值能被字段类型解析（含必填）</td>
 *       <td>「同一规则只能有一个可信实现」：它同时服务 M04 的 HTTP 入口，
 *           在这里另写一遍必然与那边分叉</td></tr>
 * </table>
 *
 * <p><strong>写入通道缺失时直接失败（503）</strong>：M04 的门面是可选依赖
 * （{@code ObjectProvider}），拿不到就抛 {@code PROJECT_DEPENDENCY_UNAVAILABLE}，
 * 而不是静默丢弃取值——静默丢弃会让「用户以为填进去了」与「库里没有」
 * 同时成立，且无迹可查。写路径在依赖不可用时必须失败，读路径才降级（§1.6）。
 */
@Service
public class ProjectCustomFieldService {

    private static final Logger log = LoggerFactory.getLogger(ProjectCustomFieldService.class);

    private final ProjectAccessGuard guard;
    private final ProjectRepository projectRepository;
    private final ProjectCustomFieldValidator validator;
    private final OrganizationFacadeAdapter organizationAdapter;
    private final ObjectProvider<CustomFieldFacade> customFieldFacadeProvider;
    private final ObjectProvider<CustomFieldWriteFacade> customFieldWriteFacadeProvider;
    private final ObjectProvider<IamQueryFacade> iamQueryFacadeProvider;

    /**
     * 构造服务。
     *
     * @param guard                          项目访问守卫
     * @param projectRepository              项目仓储（校验 {@code project} 类型引用）
     * @param validator                      自定义字段取值校验器（领域服务）
     * @param organizationAdapter            M02 适配器（校验 {@code department} 类型引用）
     * @param customFieldFacadeProvider      M04 自定义字段读取门面（可选依赖）
     * @param customFieldWriteFacadeProvider M04 自定义字段写入门面（可选依赖）
     * @param iamQueryFacadeProvider         M03 查询门面（校验 {@code user} 类型引用）
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public ProjectCustomFieldService(
            ProjectAccessGuard guard,
            ProjectRepository projectRepository,
            ProjectCustomFieldValidator validator,
            OrganizationFacadeAdapter organizationAdapter,
            ObjectProvider<CustomFieldFacade> customFieldFacadeProvider,
            ObjectProvider<CustomFieldWriteFacade> customFieldWriteFacadeProvider,
            ObjectProvider<IamQueryFacade> iamQueryFacadeProvider) {
        this.guard = guard;
        this.projectRepository = projectRepository;
        this.validator = validator;
        this.organizationAdapter = organizationAdapter;
        this.customFieldFacadeProvider = customFieldFacadeProvider;
        this.customFieldWriteFacadeProvider = customFieldWriteFacadeProvider;
        this.iamQueryFacadeProvider = iamQueryFacadeProvider;
    }

    /**
     * 读取项目的自定义字段（定义 + 取值合并）。
     *
     * <p>只返回<strong>启用中</strong>的定义（§2.3）：停用的定义不再展示，
     * 但历史取值不删——删掉会让「这个项目曾经填过什么」无从追溯。
     *
     * @param projectId 项目标识
     * @return 字段读模型列表（按排序序号）
     */
    @Transactional(readOnly = true)
    public List<ProjectCustomFieldView> list(long projectId) {
        long tenantId = guard.tenantId();
        guard.requireReadableProject(projectId);
        CustomFieldFacade facade = customFieldFacadeProvider.getIfAvailable();
        if (facade == null) {
            // 读路径降级：不渲染自定义字段区，而不是让详情接口整体失败（§4.6.3）
            log.warn("系统自定义字段模块不可用，项目 {} 的自定义字段无法读取（租户 {}）",
                    projectId, tenantId);
            return List.of();
        }
        List<CustomFieldDefinitionSnapshot> definitions =
                facade.definitions(tenantId, ProjectCustomFieldValidator.ENTITY_TYPE);
        Map<Long, String> values =
                facade.values(tenantId, ProjectCustomFieldValidator.ENTITY_TYPE, projectId);
        return merge(definitions, values);
    }

    /**
     * 替换项目自定义字段取值（整体替换）。
     *
     * <p>权限：{@code project:custom-field:manage} + 项目角色 {@code ≥ MEMBER}
     * （§7.2）。项目角色阈值是 {@code MEMBER} 而不是 {@code OWNER}：
     * 填字段是日常协作动作，不是设置变更。
     *
     * <p>顺序是「校验 → 写入」：取值本身不合法（类型不符 / 引用无效 / 必填缺失）
     * 必须先得到它应有的 400，而不是被依赖不可用的 503 掩盖。
     *
     * <p><strong>{@code values} 为空表示「不修改」，不是「清空全部」</strong>（2026-10-28 修正）：
     * 与 M07 的 {@code RequirementCustomFieldService#replaceValues} 同一语义。空集合不写 M04、
     * 不触发必填校验；要清空某个字段，提交该字段的空白值，它仍受必填与类型校验约束。
     * 原先把空集合当「清空全部」，会在绕过必填的同时删掉全部取值。
     *
     * @param projectId 项目标识
     * @param command   替换命令
     * @throws NexoraException 不可见（404）／已归档（409）／角色不足（403）／
     *                         取值不合法（400）／写入通道缺失（503）
     */
    @Transactional
    public void replaceValues(long projectId, ReplaceCustomFieldValuesCommand command) {
        ProjectAccessGuard.ProjectAccess access =
                guard.requireWritableProject(projectId, ProjectRole.MEMBER);
        Map<Long, String> values = command == null ? null : command.values();
        if (values == null || values.isEmpty()) {
            return;
        }
        validateValues(access.project().organizationId(), values);
        writeValues(projectId, values);
    }

    /**
     * 校验一批取值（不落库）。
     *
     * <p>创建项目时也要走这里：契约 §2.1 要求「自定义字段与项目同一事务，
     * 若自定义字段校验失败，项目不创建」——<strong>不能出现「项目建好了但字段报错」</strong>。
     * 因此创建路径先校验、后落库，让用户在没有任何写入发生时就拿到可修正的错误。
     *
     * @param organizationId 项目（或将要创建的项目）的归属企业，用于校验 {@code department} 引用
     * @param values         字段标识 → 取值；{@code null} 或空表示本次不提交取值，无需校验
     * @throws NexoraException 取值不合法
     */
    public void validateValues(long organizationId, Map<Long, String> values) {
        if (values == null || values.isEmpty()) {
            return;
        }
        long tenantId = guard.tenantId();
        CustomFieldFacade facade = customFieldFacadeProvider.getIfAvailable();
        if (facade == null) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_DEPENDENCY_UNAVAILABLE,
                    "系统自定义字段模块不可用，无法校验自定义字段取值");
        }
        List<CustomFieldDefinitionSnapshot> definitions =
                facade.definitions(tenantId, ProjectCustomFieldValidator.ENTITY_TYPE);
        validator.validate(
                tenantId,
                definitions,
                values,
                this::userExists,
                (id, departmentId) -> departmentExists(organizationId, id, departmentId),
                this::projectExistsAndNotArchived);
    }

    /**
     * 把取值写入 M04（调用其写入门面）。
     *
     * <p><strong>本方法不吞异常</strong>：调用方（替换取值、创建项目）都在事务里，
     * 写入失败必须让整个事务回滚——「字段没写进去，项目也不创建」。
     *
     * <p>写入门面缺失时抛 503 而不是静默跳过：跳过等于「用户以为填进去了」，
     * 而库里没有，且没有任何信号。
     *
     * @param projectId 项目标识
     * @param values    字段标识 → 取值；调用方保证非空（空集合在替换入口已按「不修改」返回）
     * @throws NexoraException 写入通道缺失或取值被 M04 拒绝
     */
    public void writeValues(long projectId, Map<Long, String> values) {
        CustomFieldWriteFacade facade = customFieldWriteFacadeProvider.getIfAvailable();
        if (facade == null) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_DEPENDENCY_UNAVAILABLE,
                    "系统自定义字段模块尚未提供取值写入门面（CustomFieldWriteFacade），"
                            + "项目级自定义字段取值暂时无法写入；本次请求已拒绝，未做任何改动");
        }
        facade.replaceValues(
                guard.tenantId(), ProjectCustomFieldValidator.ENTITY_TYPE, projectId, values);
    }

    /**
     * 校验 {@code user} 类型引用。
     *
     * @param tenantId 租户标识
     * @param userId   用户标识
     * @return 存在返回 {@code true}
     */
    private boolean userExists(long tenantId, long userId) {
        IamQueryFacade facade = iamQueryFacadeProvider.getIfAvailable();
        return facade != null && facade.findUser(tenantId, userId).isPresent();
    }

    /**
     * 校验 {@code department} 类型引用。
     *
     * <p>在<strong>项目归属企业</strong>的部门列表里找：M02 的门面没有「按部门标识查部门」
     * 的方法，而项目所属企业是唯一有意义的范围——拿全租户的部门去匹配会让
     * 「引用了别的企业的部门」被误判为有效。
     *
     * @param organizationId 归属企业标识
     * @param tenantId       租户标识
     * @param departmentId   部门标识
     * @return 存在返回 {@code true}
     */
    private boolean departmentExists(long organizationId, long tenantId, long departmentId) {
        if (!organizationAdapter.available()) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_ORGANIZATION_UNAVAILABLE,
                    "组织模块不可用，无法校验自定义字段的部门引用");
        }
        return organizationAdapter.listDepartmentsQuietly(tenantId, organizationId).stream()
                .anyMatch(department -> department.id() == departmentId);
    }

    /**
     * 校验 {@code project} 类型引用。
     *
     * <p>刻意用 {@code ProjectVisibility.all()} 而不是当前用户的可见性：
     * 引用校验问的是「这个 id 指向的项目存不存在」，而可见性是「当前用户能不能看见它」。
     * 两者混用会让「引用了不可见但合法的项目」被误判为无效，
     * 且会把项目存在性泄露给不可见的用户（领域服务里同一取舍）。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @return 存在且未归档返回 {@code true}
     */
    private boolean projectExistsAndNotArchived(long tenantId, long projectId) {
        return projectRepository
                .findByIdVisible(tenantId, projectId, ProjectVisibility.all())
                .filter(project -> !project.isArchived())
                .isPresent();
    }

    /**
     * 合并定义与取值。
     *
     * @param definitions 字段定义（M04 权威给出）
     * @param values      取值
     * @return 读模型列表
     */
    private List<ProjectCustomFieldView> merge(
            List<CustomFieldDefinitionSnapshot> definitions, Map<Long, String> values) {
        Set<Long> valueKeys = values == null ? Set.of() : values.keySet();
        List<ProjectCustomFieldView> views = new ArrayList<>();
        for (CustomFieldDefinitionSnapshot definition : definitions) {
            if (definition == null || definition.id() == null || !definition.enabled()) {
                continue;
            }
            views.add(new ProjectCustomFieldView(
                    definition.id(),
                    definition.code(),
                    definition.label(),
                    definition.fieldType(),
                    valueKeys.contains(definition.id()) ? values.get(definition.id()) : null,
                    definition.required(),
                    definition.enabled(),
                    definition.sortOrder()));
        }
        views.sort(Comparator.comparingInt(ProjectCustomFieldView::sortOrder));
        return views;
    }

    /**
     * 必填字段的填写率（供统计使用）。
     *
     * <p>无必填字段时返回空——<strong>不是 0</strong>：0 会被读成「一个都没填」，
     * 而事实是「没有必填字段」。
     *
     * @param projectId 项目标识
     * @return 填写率；无必填字段或依赖不可用时为空
     */
    @Transactional(readOnly = true)
    public Optional<Double> requiredCompletionRate(long projectId) {
        long tenantId = guard.tenantId();
        CustomFieldFacade facade = customFieldFacadeProvider.getIfAvailable();
        if (facade == null) {
            return Optional.empty();
        }
        List<CustomFieldDefinitionSnapshot> definitions =
                facade.definitions(tenantId, ProjectCustomFieldValidator.ENTITY_TYPE);
        List<CustomFieldDefinitionSnapshot> required = definitions.stream()
                .filter(definition -> definition != null && definition.enabled() && definition.required())
                .toList();
        if (required.isEmpty()) {
            return Optional.empty();
        }
        Map<Long, String> values =
                facade.values(tenantId, ProjectCustomFieldValidator.ENTITY_TYPE, projectId);
        long filled = required.stream()
                .filter(definition -> {
                    String value = values.get(definition.id());
                    return value != null && !value.isBlank();
                })
                .count();
        return Optional.of((double) filled / required.size());
    }
}

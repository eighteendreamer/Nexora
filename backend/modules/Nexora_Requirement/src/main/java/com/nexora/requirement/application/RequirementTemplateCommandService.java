package com.nexora.requirement.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.requirement.application.command.DeleteRequirementTemplateCommand;
import com.nexora.requirement.application.command.SaveRequirementTemplateCommand;
import com.nexora.requirement.application.query.RequirementTemplateView;
import com.nexora.requirement.domain.RequirementErrorCode;
import com.nexora.requirement.domain.model.RequirementPriority;
import com.nexora.requirement.domain.model.RequirementTemplate;
import com.nexora.requirement.domain.repository.RequirementTemplateRepository;
import com.nexora.requirement.infrastructure.ProjectFacadeAdapter;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 需求模板写用例（创建 / 更新 / 删除）。
 *
 * <p>对应 {@code 04-api-contract.md} §10.2 / §10.3，审计动作见
 * {@code 01-module-design.md} §10（{@code requirement.template.save} / {@code .delete}，
 * 均为非高危）。
 *
 * <p><strong>模板名冲突由仓储映射</strong>：库层有两条部分唯一索引
 * （{@code uk_requirement_template_project} 与 {@code uk_requirement_template_tenant}），
 * 仓储在写入时捕获 {@code DuplicateKeyException} 并映射为
 * {@code REQUIREMENT_TEMPLATE_NAME_CONFLICT}（409）。本类<strong>不做「先查后插」</strong>：
 * 那在并发下会漏，而唯一性的可信来源只有库层约束。
 *
 * <p><strong>不做项目角色判定</strong>（契约 §12 注脚 2）：模板是租户级 / 项目级
 * <strong>配置</strong>，它的写权限点是 {@code requirement:template:manage}（租户级），
 * 不再叠加项目角色。但「声明归属某项目」时该项目必须<strong>可见且未归档</strong>——
 * 否则会往一个自己看不见的项目里塞配置，而那些配置会对该项目的人生效。
 *
 * <p><strong>不在保存时校验默认值的业务有效性</strong>：{@code defaultPriority} 只校验
 * <strong>格式</strong>（{@code RequirementPriority}），{@code defaultOwnerEmployeeId}
 * 不校验在职。理由：模板的默认值是<strong>创建需求时才消费</strong>的引用，
 * 字典与组织数据都会变（契约 §10.2 明确「定义会变」）；
 * 在保存时把它们钉死会让「模板改不动」——而创建需求时的校验
 * （{@code RequirementCommandService} 的 {@code requireActiveEmployee} 与字典校验）
 * 才是真正的关卡。这也让模板的写路径不依赖 M02，避免「组织模块抖动时模板改不了」。
 */
@Service
public class RequirementTemplateCommandService {

    /** 审计资源类型。 */
    private static final String RESOURCE_TYPE = "requirement";

    private final RequirementAccessGuard guard;
    private final RequirementTemplateRepository templateRepository;
    private final ProjectFacadeAdapter projectAdapter;
    private final AuditEventPublisher auditPublisher;

    /**
     * 构造服务。
     *
     * @param guard              需求访问守卫
     * @param templateRepository 模板仓储
     * @param projectAdapter     M06 适配器（项目可见性与归档状态）
     * @param auditPublisher     审计发布器
     */
    public RequirementTemplateCommandService(
            RequirementAccessGuard guard,
            RequirementTemplateRepository templateRepository,
            ProjectFacadeAdapter projectAdapter,
            AuditEventPublisher auditPublisher) {
        this.guard = guard;
        this.templateRepository = templateRepository;
        this.projectAdapter = projectAdapter;
        this.auditPublisher = auditPublisher;
    }

    /**
     * 创建模板（权限 {@code requirement:template:manage}）。
     *
     * <p>{@code projectId} 为 {@code null} 表示<strong>租户级</strong>模板。
     * 提供时要求项目可见且未归档。
     *
     * @param command 保存命令
     * @return 模板读模型
     * @throws NexoraException 项目模块不可用（503）／项目不可见（404）／已归档（409）／
     *                         名称非法或重复（400/409）／默认值格式非法（400）
     */
    @Transactional
    public RequirementTemplateView create(SaveRequirementTemplateCommand command) {
        long tenantId = guard.tenantId();
        String operator = guard.operator();
        if (command == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "模板保存请求不能为空");
        }
        requireWritableProjectIfDeclared(tenantId, command.projectId());
        String defaultPriority = requirePriorityFormat(command.defaultPriority());

        RequirementTemplate created = RequirementTemplate.create(
                tenantId,
                command.projectId(),
                command.name(),
                command.description(),
                command.defaultType(),
                defaultPriority,
                command.defaultOwnerEmployeeId(),
                command.defaultDueOffsetDays(),
                normalizeCustomFields(command.defaultCustomFields()),
                operator);
        RequirementTemplate saved = templateRepository.insert(created);
        audit("requirement.template.save", saved.id(),
                "created=true, projectId=" + saved.projectId() + ", name=" + saved.name());
        return RequirementTemplateQueryService.toView(saved);
    }

    /**
     * 更新模板（权限 {@code requirement:template:manage}）。
     *
     * <p><strong>归属项目不可变更</strong>：领域模型的 {@code update(...)} 不接受
     * {@code projectId}——「把项目级模板改成租户级」会让所有用它的项目突然多出一个
     * 同名模板，而库层的部分唯一索引也会因此冲突。契约 §10.2 的「更新时 {@code null}
     * 表示设为租户级」在当前领域模型下<strong>无法实现</strong>，因此显式拒绝（400），
     * 而不是静默忽略（静默忽略会让用户以为改成功了）。见汇报中的差异清单。
     *
     * <p>{@code version} 必填：缺失返回 400，而不是「跳过检查」——
     * 那会让并发保护形同虚设。
     *
     * @param templateId 模板标识
     * @param command    保存命令
     * @return 模板读模型
     * @throws NexoraException 模板不存在（404）／未提供 version（400）／
     *                         版本不匹配（409）／归属项目变更（400）／
     *                         项目不可见（404）／已归档（409）／名称冲突（409）
     */
    @Transactional
    public RequirementTemplateView update(
            long templateId, SaveRequirementTemplateCommand command) {
        long tenantId = guard.tenantId();
        String operator = guard.operator();
        if (command == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "模板保存请求不能为空");
        }
        RequirementTemplate template = templateRepository.findById(tenantId, templateId)
                .orElseThrow(() -> notFound(templateId));
        if (command.version() == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "必须提供 version（乐观锁）");
        }
        if (template.version() != command.version()) {
            throw concurrent();
        }
        if (command.projectProvided() && !Objects.equals(template.projectId(), command.projectId())) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "模板的归属项目不可变更（当前为 " + template.projectId() + "），"
                            + "请新建一个模板");
        }
        requireWritableProjectIfDeclared(tenantId, template.projectId());
        String defaultPriority = requirePriorityFormat(command.defaultPriority());

        RequirementTemplate updated = template.update(
                command.name(),
                command.description(),
                command.defaultType(),
                defaultPriority,
                command.defaultOwnerEmployeeId(),
                command.defaultDueOffsetDays(),
                normalizeCustomFields(command.defaultCustomFields()),
                operator);
        if (command.enabled() != null && command.enabled() != template.enabled()) {
            updated = updated.changeEnabled(command.enabled(), operator);
        }
        if (!templateRepository.update(updated, command.version())) {
            throw concurrent();
        }
        audit("requirement.template.save", templateId,
                "created=false, projectId=" + updated.projectId()
                        + ", enabled=" + updated.enabled() + ", name=" + updated.name());
        return RequirementTemplateQueryService.toView(updated);
    }

    /**
     * 删除模板（物理删除，<strong>需要二次确认</strong>）。
     *
     * <p>删除模板要确认而删除评论不要（契约 §10.3）：① 它是物理删除，不可逆；
     * ② 模板是<strong>共享配置</strong>，删掉会影响所有用它的人。
     *
     * <p><strong>已用模板创建的需求不受影响</strong>：模板只在创建时被读取一次，
     * 不建立持久关联（{@code 03-database-design.md} §5.1）。
     *
     * @param templateId 模板标识
     * @param command    删除命令
     * @throws NexoraException 模板不存在（404）／未确认（428）
     */
    @Transactional
    public void delete(long templateId, DeleteRequirementTemplateCommand command) {
        long tenantId = guard.tenantId();
        if (command == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "删除模板请求不能为空");
        }
        RequirementTemplate template = templateRepository.findById(tenantId, templateId)
                .orElseThrow(() -> notFound(templateId));
        CommandSupport.requireConfirmed(Boolean.TRUE.equals(command.confirmed()), "删除需求模板");
        if (templateRepository.delete(tenantId, templateId) == 0) {
            throw notFound(templateId);
        }
        audit("requirement.template.delete", templateId,
                "projectId=" + template.projectId() + ", name=" + template.name());
    }

    /**
     * 声明归属项目时校验该项目可写（可见 + 未归档）。
     *
     * <p>刻意<strong>不</strong>要求项目角色（契约 §12 注脚 2：模板的写权限是租户级的
     * {@code requirement:template:manage}），但要求项目存在、可见、未归档——
     * 往一个自己看不见的项目塞配置会让那些配置对该项目的人生效。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识，可为 {@code null}（租户级模板）
     * @throws NexoraException 项目模块不可用（503）／项目不可见（404）／已归档（409）
     */
    private void requireWritableProjectIfDeclared(long tenantId, Long projectId) {
        if (projectId == null) {
            return;
        }
        guard.requireProjectReadable(projectId);
        projectAdapter.requireWritableProject(tenantId, projectId);
    }

    /**
     * 校验默认优先级的格式（不校验是否在字典里）。
     *
     * @param raw 优先级编码，可为 {@code null}
     * @return 归一后的优先级编码；入参为空时返回 {@code null}
     * @throws NexoraException 格式非法（400）
     */
    private String requirePriorityFormat(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return new RequirementPriority(raw).code();
    }

    /**
     * 归一默认自定义字段（{@code null} → 空 Map）。
     *
     * @param raw 原始映射，可为 {@code null}
     * @return 归一后的映射
     */
    private Map<Long, String> normalizeCustomFields(Map<Long, String> raw) {
        return raw == null ? Map.of() : raw;
    }

    /**
     * 审计一次模板写操作。
     *
     * @param action      审计动作名
     * @param templateId  模板标识
     * @param detail      明细（<strong>不得含敏感值</strong>）
     */
    private void audit(String action, long templateId, String detail) {
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, action, String.valueOf(templateId), false, detail);
    }

    /**
     * 构造「模板不存在」异常。
     *
     * @param templateId 模板标识
     * @return 异常
     */
    private NexoraException notFound(long templateId) {
        return new NexoraException(
                RequirementErrorCode.REQUIREMENT_TEMPLATE_NOT_FOUND,
                "模板不存在：" + templateId);
    }

    /**
     * 构造并发冲突异常。
     *
     * @return 异常
     */
    private NexoraException concurrent() {
        return new NexoraException(
                RequirementErrorCode.REQUIREMENT_CONCURRENT_MODIFICATION,
                "模板已被他人修改，请刷新后重试");
    }
}

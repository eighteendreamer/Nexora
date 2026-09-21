package com.nexora.requirement.application;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.Degradation;
import com.nexora.requirement.application.query.RequirementTemplateListView;
import com.nexora.requirement.application.query.RequirementTemplateView;
import com.nexora.requirement.domain.RequirementErrorCode;
import com.nexora.requirement.domain.model.RequirementTemplate;
import com.nexora.requirement.domain.repository.RequirementTemplateRepository;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 需求模板读用例（列表 / 详情）。
 *
 * <p>对应 {@code 04-api-contract.md} §10.1。写用例在
 * {@link RequirementTemplateCommandService}。
 *
 * <p><strong>模板可见性由本类自己判定</strong>（契约 §12 注脚 2）：模板是
 * 租户级 / 项目级<strong>配置</strong>，因此它<strong>不</strong>走需求可见性，
 * 而走项目可见性——项目级模板只对「能看见该项目的人」可见。
 * 租户级模板对所有持有 {@code requirement:view} 的人可见。
 *
 * <p><strong>{@code enabled=false} 的查询当前不支持</strong>：仓储的
 * {@code listAvailable} 恒定过滤 {@code enabled = TRUE}（这是它名字的语义），
 * 没有「列出已停用模板」的入口。提供 {@code enabled=false} 时显式拒绝（400），
 * 与 M06 对不支持的 {@code leadEmployeeId} 的处理同一取舍——
 * 「筛了但没筛干净」比「明确不支持」更难排查。
 *
 * <p><strong>不分页</strong>：模板是配置，一个租户的模板数是个位到十位量级。
 * 分页会引入「第 2 页的模板在创建需求时选不到」这类问题。
 */
@Service
public class RequirementTemplateQueryService {

    private final RequirementAccessGuard guard;
    private final RequirementTemplateRepository templateRepository;

    /**
     * 构造服务。
     *
     * @param guard              需求访问守卫（项目可见性判定）
     * @param templateRepository 模板仓储
     */
    public RequirementTemplateQueryService(
            RequirementAccessGuard guard, RequirementTemplateRepository templateRepository) {
        this.guard = guard;
        this.templateRepository = templateRepository;
    }

    /**
     * 模板列表。
     *
     * <p>{@code projectId} 为空时只返回<strong>租户级</strong>模板；
     * 提供时返回「该项目级模板 + 租户级模板」——这正是仓储
     * {@code listAvailable} 的语义，本类不重复实现过滤。
     *
     * @param projectId 项目标识，可为 {@code null}
     * @param enabled   是否只看启用的模板，可为 {@code null}（默认只看启用的）
     * @return 模板列表读模型
     * @throws NexoraException 项目模块不可用（503）／项目不存在或不可见（404）／
     *                         请求 {@code enabled=false}（400）
     */
    @Transactional(readOnly = true)
    public RequirementTemplateListView list(Long projectId, Boolean enabled) {
        if (Boolean.FALSE.equals(enabled)) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "模板列表暂不支持查询已停用的模板（仓储只提供启用中的模板）");
        }
        if (projectId != null) {
            guard.requireProjectReadable(projectId);
        }
        List<RequirementTemplateView> views =
                templateRepository.listAvailable(guard.tenantId(), projectId).stream()
                        .map(RequirementTemplateQueryService::toView)
                        .toList();
        return new RequirementTemplateListView(views, views.size());
    }

    /**
     * 模板详情。
     *
     * @param templateId 模板标识
     * @return 模板读模型
     * @throws NexoraException 项目模块不可用（503）／模板不存在（404）／
     *                         项目级模板的项目不可见（404）
     */
    @Transactional(readOnly = true)
    public RequirementTemplateView detail(long templateId) {
        long tenantId = guard.tenantId();
        RequirementTemplate template = templateRepository.findById(tenantId, templateId)
                .orElseThrow(() -> new NexoraException(
                        RequirementErrorCode.REQUIREMENT_TEMPLATE_NOT_FOUND,
                        "模板不存在：" + templateId));
        if (template.projectId() != null) {
            guard.requireProjectReadable(template.projectId());
        }
        return toView(template);
    }

    /**
     * 把模板转成读模型。
     *
     * <p>{@code defaultCustomFields} 的键从 {@code Long} 转成字符串：JSON 的对象键
     * 只能是字符串，而契约 §10.1 的示例形状是 {@code {"12": "待填"}}。
     * 转换放在这一处，写用例（保存后回显）复用同一个方法，避免两处形状不一致。
     *
     * @param template 模板
     * @return 读模型
     */
    static RequirementTemplateView toView(RequirementTemplate template) {
        Map<String, String> customFields = new LinkedHashMap<>();
        if (template.defaultCustomFields() != null) {
            template.defaultCustomFields()
                    .forEach((id, value) -> customFields.put(String.valueOf(id), value));
        }
        return new RequirementTemplateView(
                template.id(),
                template.name(),
                template.description(),
                template.projectId(),
                template.defaultType() == null ? null : template.defaultType().name(),
                template.defaultPriority(),
                template.defaultOwnerEmployeeId(),
                template.defaultDueOffsetDays(),
                customFields,
                template.enabled(),
                template.version());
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

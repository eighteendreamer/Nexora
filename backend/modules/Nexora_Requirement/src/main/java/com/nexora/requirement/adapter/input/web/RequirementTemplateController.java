package com.nexora.requirement.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.requirement.adapter.input.web.dto.DeleteRequirementTemplateRequest;
import com.nexora.requirement.adapter.input.web.dto.RequirementTemplateListResponse;
import com.nexora.requirement.adapter.input.web.dto.RequirementTemplateResponse;
import com.nexora.requirement.adapter.input.web.dto.SaveRequirementTemplateRequest;
import com.nexora.requirement.application.RequirementTemplateCommandService;
import com.nexora.requirement.application.RequirementTemplateQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 需求模板接口。
 *
 * <p>对应 {@code 04-api-contract.md} §10，权限点见 {@code 05-permission-matrix.md} §5.2。
 *
 * <p><strong>模板是配置而不是需求</strong>：它挂在 {@code /api/v1/requirement-templates}
 * 而不是需求下，因为它不属于任何一条需求。模板只在<strong>创建需求时被读取一次</strong>，
 * 不建立持久关联（{@code 03-database-design.md} §5.1）——因此删除模板
 * <strong>不影响</strong>已用它创建的需求。
 *
 * <p><strong>读用 {@code requirement:view}，写用 {@code requirement:template:manage}</strong>：
 * 模板是租户级 / 项目级配置，其可见性由列表自己的过滤决定（项目级模板只对项目可见的人可见），
 * 因此<strong>不需要项目角色</strong>（契约 §12 注脚 2）。
 *
 * <p><strong>创建与更新共用一个请求体</strong>：两者形状相同，差别只在
 * {@code projectId} 的语义（创建时 {@code null} 表示租户级；更新时归属项目不可变更）。
 * 各写一份会让「加一个默认值字段」需要改两处，而漏改一处不会有编译错误。
 *
 * <p><strong>{@code enabled = false} 的查询暂不支持</strong>：仓储的
 * {@code listAvailable} 恒过滤 {@code enabled = TRUE}（停用的模板不应出现在
 * 「可用模板」里），请求 {@code enabled = false} 会返回 400 而不是静默返回空列表
 * ——静默返回空列表会让用户以为「没有停用的模板」。
 */
@Tag(name = "需求模板", description = "需求模板的查询与维护")
@RestController
@RequestMapping("/api/v1/requirement-templates")
public class RequirementTemplateController {

    private final RequirementTemplateQueryService queryService;
    private final RequirementTemplateCommandService commandService;

    /**
     * 构造控制器。
     *
     * @param queryService   模板读用例
     * @param commandService 模板写用例
     */
    public RequirementTemplateController(
            RequirementTemplateQueryService queryService,
            RequirementTemplateCommandService commandService) {
        this.queryService = queryService;
        this.commandService = commandService;
    }

    /**
     * 模板列表。
     *
     * <p>{@code projectId} 提供时返回「该项目级模板 + 租户级模板」；
     * 不提供时只返回租户级模板（契约 §10.1）。
     *
     * <p><strong>不是分页结果</strong>：模板数量天然很少（租户级 + 单项目的模板
     * 是个位数量级），分页只会增加一层前端不需要的复杂度。
     * 响应形状是 {@code {items, total}}。
     *
     * @param projectId 归属项目筛选，可为 {@code null}
     * @param enabled   是否只看启用中的模板，默认 {@code true}
     * @return 模板列表
     */
    @Operation(summary = "查询需求模板列表")
    @RequiresPermission("requirement:view")
    @GetMapping
    public Result<RequirementTemplateListResponse> list(
            @RequestParam(required = false) Long projectId,
            @RequestParam(defaultValue = "true") Boolean enabled) {
        return Result.success(
                RequirementTemplateListResponse.from(queryService.list(projectId, enabled)),
                queryService.degradations());
    }

    /**
     * 模板详情。
     *
     * <p>不可见或不存在一律 404：项目级模板只对项目可见的人可见，
     * 「不存在」与「不归你」对外是同一个答案——区分它们会泄露模板的存在。
     *
     * @param id 模板标识
     * @return 模板详情
     */
    @Operation(summary = "查询需求模板详情")
    @RequiresPermission("requirement:view")
    @GetMapping("/{id}")
    public Result<RequirementTemplateResponse> detail(@PathVariable long id) {
        return Result.success(
                RequirementTemplateResponse.from(queryService.detail(id)),
                queryService.degradations());
    }

    /**
     * 创建模板。
     *
     * <p>{@code projectId} 为 {@code null} 表示<strong>租户级</strong>模板；
     * 非空时要求该项目<strong>可见且未归档</strong>（不要求项目角色
     * ——写权限是租户级的 {@code requirement:template:manage}），
     * 否则会往一个自己看不见的项目塞配置，而那些配置对该项目的人生效。
     *
     * <p><strong>{@code defaultCustomFields} 不在这里校验取值合法性</strong>
     * （契约 §10.2）：字段定义会变，创建需求时才校验。
     *
     * @param request 保存请求
     * @return 新模板
     */
    @Operation(summary = "创建需求模板")
    @RequiresPermission("requirement:template:manage")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Result<RequirementTemplateResponse> create(
            @Valid @RequestBody SaveRequirementTemplateRequest request) {
        return Result.success(
                RequirementTemplateResponse.from(commandService.create(request.toCommand(
                        RequirementWebSupport.typeOf(request.defaultType()),
                        RequirementWebSupport.fieldValues(request.defaultCustomFields())))));
    }

    /**
     * 更新模板。
     *
     * <p><strong>归属项目不可变更</strong>：领域模型的 {@code update(...)} 不接受
     * {@code projectId}——「把项目级模板改成租户级」会让所有用它的项目突然多出一个
     * 同名模板，而库层的部分唯一索引也会因此冲突。契约 §10.2 的
     * 「更新时 {@code null} 表示设为租户级」在当前领域模型下<strong>无法实现</strong>，
     * 因此提供不同的 {@code projectId} 会返回 400，而不是静默忽略
     * （静默忽略会让用户以为改成功了）。见汇报中的差异清单。
     *
     * <p>{@code version} 必填：缺失返回 400，而不是「跳过检查」——
     * 那会让并发保护形同虚设。
     *
     * @param id      模板标识
     * @param request 保存请求
     * @return 更新后的模板
     */
    @Operation(summary = "更新需求模板")
    @RequiresPermission("requirement:template:manage")
    @PatchMapping("/{id}")
    public Result<RequirementTemplateResponse> update(
            @PathVariable long id, @Valid @RequestBody SaveRequirementTemplateRequest request) {
        return Result.success(
                RequirementTemplateResponse.from(commandService.update(
                        id,
                        request.toCommand(
                                RequirementWebSupport.typeOf(request.defaultType()),
                                RequirementWebSupport.fieldValues(
                                        request.defaultCustomFields())))));
    }

    /**
     * 删除模板（<strong>需二次确认</strong>，{@code 204}）。
     *
     * <p>不可逆（库层物理删除）且模板是共享配置，因此 {@code confirmed}
     * 必须显式为 {@code true}。已用模板创建的需求不受影响。
     *
     * @param id      模板标识
     * @param request 删除请求（含二次确认）
     * @return 空响应（204）
     */
    @Operation(summary = "删除需求模板")
    @RequiresPermission("requirement:template:manage")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public Result<Void> delete(
            @PathVariable long id,
            @Valid @RequestBody DeleteRequirementTemplateRequest request) {
        commandService.delete(id, request.toCommand());
        return Result.success();
    }
}

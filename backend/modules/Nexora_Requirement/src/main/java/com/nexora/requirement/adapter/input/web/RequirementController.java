package com.nexora.requirement.adapter.input.web;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.requirement.adapter.input.web.dto.CreateRequirementRequest;
import com.nexora.requirement.adapter.input.web.dto.RequirementCreatedResponse;
import com.nexora.requirement.adapter.input.web.dto.RequirementDetailResponse;
import com.nexora.requirement.adapter.input.web.dto.RequirementSummaryResponse;
import com.nexora.requirement.adapter.input.web.dto.UpdateRequirementRequest;
import com.nexora.requirement.application.RequirementCommandService;
import com.nexora.requirement.application.RequirementQueryService;
import com.nexora.requirement.application.query.RequirementSummaryView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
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
 * 需求主聚合接口（需求池列表 / 详情 / 创建 / 更新）。
 *
 * <p>对应 {@code 04-api-contract.md} §3，权限点见 {@code 05-permission-matrix.md} §5.2。
 *
 * <p><strong>租户不接受客户端传入</strong>（契约 §1.2）：一律取自服务端上下文
 * （{@code TenantContext}，由 {@code RequirementAccessGuard} 读取）。
 * 做成可传入的参数会让任何持有 {@code requirement:view} 的用户读到别的租户的需求，
 * 而这类越权不会报错，只会静默串数据。
 *
 * <p><strong>权限点写在方法上而不是类上</strong>（{@code 05-permission-matrix.md} §5.3）：
 * 类级注解 + 方法级覆盖依赖「方法级优先」这一条实现细节，
 * 一旦拦截器实现改成「合并」，写接口会静默降级为只读权限。
 *
 * <p><strong>读接口不要项目角色</strong>（契约 §12 注脚 1）：可见性已由 M06 的数据范围
 * 决定，再要求 {@code ≥ VIEWER} 会产生「列表里看得见、点进去 403」的自相矛盾。
 *
 * <p><strong>数据范围与项目角色的判定不在这里</strong>：拦截器拿不到 {@code {id}}
 * 对应的需求，因此「可见性 → 项目归档 → 项目角色」三步全部在应用层
 * （{@code RequirementAccessGuard}）。控制器只做「解析入参 → 调用例 → 包装响应」。
 *
 * <p><strong>流转、层级、评论、附件、自定义字段、变更记录、模板都不在这里</strong>：
 * 它们有各自的权限点与请求形状，拆到独立控制器可以让每个类都留在
 * Checkstyle 的 300 行门禁内，也让「一个类一个职责」在文件层面可见。
 */
@Tag(name = "需求", description = "需求主聚合的查询与维护")
@RestController
@RequestMapping("/api/v1/requirements")
public class RequirementController {

    private final RequirementCommandService commandService;
    private final RequirementQueryService queryService;

    /**
     * 构造控制器。
     *
     * @param commandService 需求写用例
     * @param queryService   需求读用例
     */
    public RequirementController(
            RequirementCommandService commandService, RequirementQueryService queryService) {
        this.commandService = commandService;
        this.queryService = queryService;
    }

    /**
     * 需求池列表（跨项目）。
     *
     * <p>可见性走 M06 的三分支；M06 不可用时<strong>降级为空列表 + {@code degradations}</strong>
     * （契约 §1.7）。降级方向指向「看得少」而不是「看得多」——
     * 拿不到可见范围时返回空列表是唯一不会泄露数据的选项。
     *
     * @param status          状态筛选（逗号分隔，可多值），可为 {@code null}
     * @param requirementType 类型筛选（逗号分隔，可多值），可为 {@code null}
     * @param priority        优先级筛选（逗号分隔，可多值），可为 {@code null}
     * @param ownerEmployeeId 负责人筛选，可为 {@code null}
     * @param projectId       项目筛选，可为 {@code null}
     * @param keyword         标题关键字，可为 {@code null}
     * @param dueBefore       截止日期上界，可为 {@code null}
     * @param dueAfter        截止日期下界，可为 {@code null}
     * @param mine            只看「我提的 + 我负责的」
     * @param pageNumber      页码，从 1 开始
     * @param pageSize        每页条数（上限 100）
     * @return 分页结果
     */
    @Operation(summary = "查询需求池列表")
    @RequiresPermission("requirement:view")
    @GetMapping
    public Result<PageResult<RequirementSummaryResponse>> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String requirementType,
            @RequestParam(required = false) String priority,
            @RequestParam(required = false) Long ownerEmployeeId,
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate dueBefore,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate dueAfter,
            @RequestParam(defaultValue = "false") boolean mine,
            @RequestParam(defaultValue = "1") int pageNumber,
            @RequestParam(defaultValue = "20") int pageSize) {
        PageSlice<RequirementSummaryView> slice = queryService.list(
                RequirementWebSupport.statusesOf(status),
                RequirementWebSupport.typesOf(requirementType),
                RequirementWebSupport.prioritiesOf(priority),
                ownerEmployeeId,
                projectId,
                keyword,
                dueBefore,
                dueAfter,
                mine,
                pageNumber,
                pageSize);
        return Result.success(
                PageResult.of(
                        slice.items().stream().map(RequirementSummaryResponse::from).toList(),
                        slice.pageNumber(),
                        slice.pageSize(),
                        slice.total()),
                queryService.degradations());
    }

    /**
     * 创建需求。
     *
     * <p><strong>返回 {@code 201} 且响应体是创建结果的详情</strong>（契约 §3.1）：
     * 创建后立刻返回一次详情读，而不是只回一个标识——前端拿到标识后必然要再发一次
     * 详情请求，而两次请求之间需求可能已被他人改动。
     *
     * <p><strong>{@code templateId} 与请求字段的关系</strong>：请求里显式给的字段优先，
     * 模板只补空缺（{@code 01-module-design.md} §4.4.1）。这个合并规则在应用层，
     * 控制器不参与。
     *
     * @param request 创建请求
     * @return 创建结果详情
     */
    @Operation(summary = "创建需求")
    @RequiresPermission("requirement:create")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Result<RequirementCreatedResponse> create(
            @Valid @RequestBody CreateRequirementRequest request) {
        long requirementId = commandService.create(
                request.toCommand(RequirementWebSupport.fieldValues(request.customFields())));
        return Result.success(
                RequirementCreatedResponse.from(queryService.detail(requirementId)));
    }

    /**
     * 需求详情。
     *
     * <p>{@code allowedActions} 由后端给出，前端不判断状态——自己维护一份流转表
     * 必然与后端漂移（契约 §3.3）。
     *
     * <p>M02（姓名）与 M04（优先级标签、自定义字段）不可用时对应字段为 {@code null}
     * 或空，同时响应里带 {@code degradations}；<strong>M06 不可用则整体 503</strong>
     * ——拿不到项目角色就没有可信的 {@code myRole}（契约 §1.7）。
     *
     * @param id 需求标识
     * @return 详情
     */
    @Operation(summary = "查询需求详情")
    @RequiresPermission("requirement:view")
    @GetMapping("/{id}")
    public Result<RequirementDetailResponse> detail(@PathVariable long id) {
        return Result.success(
                RequirementDetailResponse.from(queryService.detail(id)),
                queryService.degradations());
    }

    /**
     * 更新需求基本信息（{@code PATCH} 语义）。
     *
     * <p><strong>「不传」与「传 null」的区别</strong>（契约 §3.4）：前者表示不修改，
     * 后者表示设为空。请求体用显式的 {@code clearXxx} 标志表达后者，
     * 且「同时传值与标志」在命令构造<strong>之前</strong>就被拒绝（400）——
     * 矛盾输入必须在任何数据库交互之前被拒绝。
     *
     * <p><strong>换负责人不需要独立接口</strong>（契约 §3.4）：它只影响谁来推进这条需求，
     * 不涉及权限变更（与 M06 的 {@code transfer-lead} 不同），因此并入本接口。
     * 审计动作仍是 {@code requirement.owner-change}（高危），由应用层按字段判定。
     *
     * @param id      需求标识
     * @param request 更新请求
     * @return 空响应
     */
    @Operation(summary = "更新需求基本信息")
    @RequiresPermission("requirement:update")
    @PatchMapping("/{id}")
    public Result<Void> update(
            @PathVariable long id, @Valid @RequestBody UpdateRequirementRequest request) {
        request.validateExclusive();
        commandService.update(id, request.toCommand());
        return Result.success();
    }
}

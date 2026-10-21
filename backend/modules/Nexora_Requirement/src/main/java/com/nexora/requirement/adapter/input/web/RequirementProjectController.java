package com.nexora.requirement.adapter.input.web;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.requirement.adapter.input.web.dto.RequirementSummaryResponse;
import com.nexora.requirement.adapter.input.web.dto.RequirementTreeResponse;
import com.nexora.requirement.application.RequirementHierarchyQueryService;
import com.nexora.requirement.application.RequirementQueryService;
import com.nexora.requirement.application.query.RequirementSummaryView;
import com.nexora.requirement.application.query.RequirementTreeView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import jakarta.validation.constraints.Positive;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 项目内需求接口（列表 / 树视图）。
 *
 * <p>对应 {@code 04-api-contract.md} §5，权限点见 {@code 05-permission-matrix.md} §5.2。
 *
 * <p><strong>为什么有一部分需求接口挂在 {@code /api/v1/projects/{projectId}/} 下</strong>
 * （契约 §1.4）：项目内的需求列表是本模块的<strong>最热路径</strong>，
 * 且项目已由 URL 指定。把它做成 {@code GET /api/v1/requirements?projectId=12} 会有三个损失：
 * ① 可见性判定从「一次 {@code isProjectVisible}」退化成「枚举全部可见项目再求交」，
 * 从而受 {@code requirement.visible-project.limit} 影响；
 * ② 项目不可见时只能返回空列表（与「这个项目还没有需求」不可区分），
 * 而挂在项目下可以返回 404；
 * ③ 前端路由无法从 URL 直接看出「我在看某个项目的需求」。
 *
 * <p><strong>项目内列表永不因可见性降级</strong>（契约 §5）：项目已确定可见，
 * 可见性条件退化为 {@code project_id = ?}。不可见一律 404
 * {@code REQUIREMENT_PROJECT_NOT_FOUND}，不返回空列表——空列表会让前端把
 * 「这个项目不归你」读成「这个项目还没有需求」。
 * 仍然可能出现的是 <strong>M02 / M04 不可用时的显示降级</strong>（姓名为 {@code null}）。
 *
 * <p><strong>树的节点数保护</strong>：单项目的需求树可能达到数千节点，
 * 一次性返回嵌套结构会产生几 MB 的响应。超过阈值时返回
 * {@code maxDepth = 0} 的顶层节点并带 {@code degradations}——
 * 「降级为只返回顶层」比返回一个超时更友好（契约 §5.1）。
 */
@Tag(name = "项目内需求", description = "项目维度的需求列表与树视图")
@RestController
@RequestMapping("/api/v1/projects/{projectId}/requirements")
public class RequirementProjectController {

    private final RequirementQueryService queryService;
    private final RequirementHierarchyQueryService hierarchyQueryService;

    /**
     * 构造控制器。
     *
     * @param queryService          需求读用例
     * @param hierarchyQueryService 层级读用例
     */
    public RequirementProjectController(
            RequirementQueryService queryService,
            RequirementHierarchyQueryService hierarchyQueryService) {
        this.queryService = queryService;
        this.hierarchyQueryService = hierarchyQueryService;
    }

    /**
     * 项目内需求列表。
     *
     * <p>查询参数与需求池列表一致，<strong>去掉 {@code projectId}</strong>
     * ——它在路径里（契约 §5）。
     *
     * @param projectId       项目标识
     * @param status          状态筛选（逗号分隔，可多值），可为 {@code null}
     * @param requirementType 类型筛选（逗号分隔，可多值），可为 {@code null}
     * @param priority        优先级筛选（逗号分隔，可多值），可为 {@code null}
     * @param ownerEmployeeId 负责人筛选，可为 {@code null}
     * @param keyword         标题关键字，可为 {@code null}
     * @param dueBefore       截止日期上界，可为 {@code null}
     * @param dueAfter        截止日期下界，可为 {@code null}
     * @param mine            只看「我提的 + 我负责的」
     * @param pageNumber      页码，从 1 开始
     * @param pageSize        每页条数（上限 100）
     * @return 分页结果
     */
    @Operation(summary = "查询项目内需求列表")
    @RequiresPermission("requirement:view")
    @GetMapping
    public Result<PageResult<RequirementSummaryResponse>> list(
            @PathVariable @Positive long projectId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String requirementType,
            @RequestParam(required = false) String priority,
            @RequestParam(required = false) Long ownerEmployeeId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate dueBefore,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate dueAfter,
            @RequestParam(defaultValue = "false") boolean mine,
            @RequestParam(defaultValue = "1") int pageNumber,
            @RequestParam(defaultValue = "20") int pageSize) {
        PageSlice<RequirementSummaryView> slice = queryService.projectRequirements(
                projectId,
                RequirementWebSupport.statusesOf(status),
                RequirementWebSupport.typesOf(requirementType),
                RequirementWebSupport.prioritiesOf(priority),
                ownerEmployeeId,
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
     * 需求树视图（嵌套结构）。
     *
     * <p><strong>树不能分页</strong>（契约 §5.1）：分页会切断父子关系。
     * 响应形状是 {@code {items, total}} 而不是 {@code PageSlice}，
     * {@code total} 是<strong>节点总数</strong>。
     *
     * <p>{@code maxDepth} 默认用配置值（{@code requirement.tree.max-depth}，默认 2，
     * 即完整树）。树过大时只返回顶层并带 {@code degradations}，
     * 前端展开某个节点时再带 {@code rootId} 请求该子树。
     *
     * <p><strong>{@code children: []} 而不是 {@code null}</strong>：
     * 前端不需要判空，且 {@code null} 会让 {@code map} 报错。
     *
     * @param projectId 项目标识
     * @param rootId    子树根标识，可为 {@code null}（返回整个项目）
     * @param maxDepth  最大展开深度，可为 {@code null}（用配置值）
     * @return 树视图
     */
    @Operation(summary = "查询需求树")
    @RequiresPermission("requirement:view")
    @GetMapping("/tree")
    public Result<RequirementTreeResponse> tree(
            @PathVariable @Positive long projectId,
            @RequestParam(required = false) Long rootId,
            @RequestParam(required = false) Integer maxDepth) {
        RequirementTreeView tree = hierarchyQueryService.tree(projectId, rootId, maxDepth);
        return Result.success(
                RequirementTreeResponse.from(tree),
                hierarchyQueryService.treeDegradations(tree));
    }
}

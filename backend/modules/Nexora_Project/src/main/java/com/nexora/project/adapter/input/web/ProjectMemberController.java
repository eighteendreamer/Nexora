package com.nexora.project.adapter.input.web;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.project.adapter.input.web.dto.AddProjectMembersRequest;
import com.nexora.project.adapter.input.web.dto.ChangeMemberRoleRequest;
import com.nexora.project.adapter.input.web.dto.ProjectMemberResponse;
import com.nexora.project.application.ProjectMemberCommandService;
import com.nexora.project.application.ProjectMemberQueryService;
import com.nexora.project.application.command.AddProjectMembersCommand;
import com.nexora.project.application.command.ChangeMemberRoleCommand;
import com.nexora.project.application.query.ProjectMemberView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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
 * 项目成员接口。
 *
 * <p>对应 {@code 04-api-contract.md} §3，权限点见 {@code 05-permission-matrix.md} §5.2。
 *
 * <p><strong>读与写用不同的权限点</strong>（{@code project:member:view} /
 * {@code project:member:manage}）：{@code TENANT_MEMBER} 要能看项目成员但不能改
 * （{@code 05-permission-matrix.md} §4.3）。合并成一个 {@code project:member:manage}
 * 就表达不了这个区别。
 *
 * <p><strong>{@code keyword} 的过滤在应用层的内存里完成</strong>（决策 D60）：
 * 库里只有 {@code employeeId} 没有姓名，因此必须「取成员 → 解析姓名 → 过滤 → 分页」。
 * 代价是无法用数据库分页，缓解是成员上限 500。
 *
 * <p><strong>批量添加是「整批失败」</strong>（决策 D63）：同一事务，
 * 任一条校验不过则不写任何一条。这与契约 §3.2 的示例响应形状有一处不一致——
 * 契约给的是 {@code data: { "failed": [{ "employeeId": 90, "code": "..." }] }}`，
 * 而实现是在遇到第一个非法员工时抛业务异常（400 + 该员工的错误码）。
 * <strong>语义（整批失败、不写任何一条）是保留的</strong>，
 * 差别只在「失败明细是否一次给全」；要给出完整明细需要在应用层先做一轮
 * 全量预校验，本次未实现，如实记录。
 */
@Tag(name = "项目成员", description = "项目成员的查询与维护")
@RestController
@RequestMapping("/api/v1/projects/{id}/members")
public class ProjectMemberController {

    private final ProjectMemberQueryService queryService;
    private final ProjectMemberCommandService commandService;

    /**
     * 构造控制器。
     *
     * @param queryService   成员读用例
     * @param commandService 成员写用例
     */
    public ProjectMemberController(
            ProjectMemberQueryService queryService, ProjectMemberCommandService commandService) {
        this.queryService = queryService;
        this.commandService = commandService;
    }

    /**
     * 成员列表。
     *
     * @param id           项目标识
     * @param status       状态筛选（{@code ACTIVE}（默认）/ {@code INACTIVE} / {@code ALL}），可为 {@code null}
     * @param role         项目角色筛选，可为 {@code null}
     * @param departmentId 部门筛选（仅展示用，不做数据范围），可为 {@code null}
     * @param keyword      关键字（匹配姓名），可为 {@code null}
     * @param page         页码
     * @param pageSize     每页条数（上限 200）
     * @return 分页结果
     */
    @Operation(summary = "查询项目成员")
    @RequiresPermission("project:member:view")
    @GetMapping
    public Result<PageResult<ProjectMemberResponse>> list(
            @PathVariable long id,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) Long departmentId,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        PageSlice<ProjectMemberView> slice =
                queryService.list(id, status, role, departmentId, keyword, page, pageSize);
        return Result.success(
                PageResult.of(
                        slice.items().stream().map(ProjectMemberResponse::from).toList(),
                        slice.pageNumber(),
                        slice.pageSize(),
                        slice.total()),
                queryService.degradations());
    }

    /**
     * 批量添加成员（整批成功或整批失败）。
     *
     * <p>每条成员<strong>一条审计</strong>：审计要能回答「谁被加进来了」，
     * 一批一条会让这个问题无法回答（契约 §3.2）。
     *
     * @param id      项目标识
     * @param request 添加请求
     * @return 空响应（201）
     */
    @Operation(summary = "批量添加项目成员")
    @RequiresPermission("project:member:manage")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Result<Void> addMembers(
            @PathVariable long id, @Valid @RequestBody AddProjectMembersRequest request) {
        commandService.addMembers(id, new AddProjectMembersCommand(
                request.employeeIds(), ProjectWebSupport.roleOf(request.role())));
        return Result.success();
    }

    /**
     * 变更成员项目角色（<strong>高危审计</strong>）。
     *
     * <p>目标是 {@code INACTIVE} 成员时返回 {@code PROJECT_MEMBER_NOT_FOUND}：
     * {@code INACTIVE} 不参与角色变更，需先重新加入（契约 §3.3）。
     *
     * @param id       项目标识
     * @param memberId 成员记录标识
     * @param request  变更请求
     * @return 空响应
     */
    @Operation(summary = "变更成员项目角色")
    @RequiresPermission("project:member:manage")
    @PatchMapping("/{memberId}")
    public Result<Void> changeRole(
            @PathVariable long id,
            @PathVariable long memberId,
            @Valid @RequestBody ChangeMemberRoleRequest request) {
        commandService.changeRole(
                id, memberId, new ChangeMemberRoleCommand(ProjectWebSupport.roleOf(request.role())));
        return Result.success();
    }

    /**
     * 移除成员（<strong>高危</strong>，需 {@code confirmed: true}）。
     *
     * <p>行为是 {@code member_status = INACTIVE} + {@code left_at} + {@code left_reason = REMOVED}
     * ——<strong>不删行</strong>（契约 §3.4）。「谁曾经在这个项目里」是审计需要回答的问题。
     *
     * <p><strong>不做任何跨模块副作用</strong>：不动该成员在 M07 / M08 里已指派的工作。
     * 那需要 M06 依赖 M08（禁止），且「转给谁」是猜测。
     *
     * @param id        项目标识
     * @param memberId  成员记录标识
     * @param confirmed 二次确认位，须为 {@code true}
     * @return 空响应（204）
     */
    @Operation(summary = "移除项目成员")
    @RequiresPermission("project:member:manage")
    @DeleteMapping("/{memberId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public Result<Void> removeMember(
            @PathVariable long id,
            @PathVariable long memberId,
            @RequestParam(defaultValue = "false") boolean confirmed) {
        commandService.removeMember(id, memberId, confirmed);
        return Result.success();
    }
}

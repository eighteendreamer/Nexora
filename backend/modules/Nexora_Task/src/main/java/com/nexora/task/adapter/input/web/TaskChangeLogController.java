package com.nexora.task.adapter.input.web;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.task.adapter.input.web.dto.TaskChangeLogResponse;
import com.nexora.task.application.TaskChangeLogQueryService;
import com.nexora.task.application.query.TaskChangeLogView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 任务变更记录接口（只读）。
 *
 * <p>对应 {@code 04-api-contract.md} §10.1，权限点见 {@code 05-permission-matrix.md} §5.2。
 *
 * <p><strong>只读</strong>：变更记录是审计痕迹，没有创建 / 修改 / 删除接口
 * （{@code 02-domain-model.md} §11）。它由领域层在各写路径上自动追加。
 *
 * <p><strong>内容禁令</strong>（{@code 02-domain-model.md} §7.3）：{@code oldValue} /
 * {@code newValue} <strong>不含</strong>任务描述正文、评论正文、自定义字段值与
 * {@code storageKey}。因此前端<strong>不能</strong>靠变更记录「还原历史版本」
 * ——这是刻意的（决策 D59）。
 *
 * <p><strong>{@code changeType} 筛选暂不支持</strong>：仓储接口没有该维度，
 * 传入非空值会返回 400 并提示「请拉取全部分页后在前端过滤」。契约 §10.1 列出了
 * 该参数，但应用层的实现选择是不支持——<strong>以应用层为准，不自行绕过</strong>
 * （多一条按分类查询的路径就是多一条读路径）。
 *
 * <p>排序固定 {@code changed_at DESC, id DESC}（契约 §1.5），不接受客户端排序。
 */
@Tag(name = "任务变更记录", description = "任务的变更记录查询")
@RestController
@RequestMapping("/api/v1/tasks/{taskId}/change-logs")
public class TaskChangeLogController {

    private final TaskChangeLogQueryService queryService;

    /**
     * 构造控制器。
     *
     * @param queryService 变更记录读用例
     */
    public TaskChangeLogController(TaskChangeLogQueryService queryService) {
        this.queryService = queryService;
    }

    /**
     * 变更记录列表（最新的在前）。
     *
     * @param taskId     任务标识
     * @param changeType 分类筛选（当前不支持，非空即 400），可为 {@code null}
     * @param pageNumber 页码，从 1 开始
     * @param pageSize   每页条数（上限 100）
     * @return 分页结果
     */
    @Operation(summary = "查询变更记录")
    @RequiresPermission("task:view")
    @GetMapping
    public Result<PageResult<TaskChangeLogResponse>> list(
            @PathVariable long taskId,
            @RequestParam(required = false) String changeType,
            @RequestParam(defaultValue = "1") int pageNumber,
            @RequestParam(defaultValue = "20") int pageSize) {
        PageSlice<TaskChangeLogView> slice =
                queryService.changeLogs(taskId, changeType, pageNumber, pageSize);
        return Result.success(
                PageResult.of(
                        slice.items().stream().map(TaskChangeLogResponse::from).toList(),
                        slice.pageNumber(),
                        slice.pageSize(),
                        slice.total()),
                queryService.degradations());
    }
}

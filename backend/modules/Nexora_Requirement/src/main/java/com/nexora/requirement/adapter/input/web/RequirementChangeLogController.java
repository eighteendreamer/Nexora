package com.nexora.requirement.adapter.input.web;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.requirement.adapter.input.web.dto.RequirementChangeLogResponse;
import com.nexora.requirement.application.RequirementChangeLogQueryService;
import com.nexora.requirement.application.query.RequirementChangeLogView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 需求变更记录接口。
 *
 * <p>对应 {@code 04-api-contract.md} §9，权限点见 {@code 05-permission-matrix.md} §5.2。
 *
 * <p><strong>受需求可见性约束</strong>（{@code 01-module-design.md} §4.6.1）：
 * 看不见需求就看不见它的变更记录。变更记录里含 {@code oldValue} / {@code newValue}
 * 与操作人，它是一份「谁在什么时候改了什么」的完整流水——
 * 让它绕过可见性等于把需求内容从后门泄出去。
 *
 * <p><strong>它是「变更记录」不是「版本管理」</strong>（{@code 02-domain-model.md} §1.2）：
 * 没有版本快照、没有回滚。要「回到某个版本」需要把当时的字段值一条条改回去，
 * 那是用户的操作，不是系统的能力。
 *
 * <p><strong>{@code fieldName} 返回字段名而不是中文名</strong>：中文名由前端映射
 * （前端已经有字段标签表）。后端返回中文会让「字段名 ↔ 展示名」的映射有两处实现，
 * 而它们在字段改名后必然分叉。
 *
 * <p><strong>本实现暂不支持按 {@code changeType} 筛选</strong>：仓储的查询接口没有
 * 该维度，而「静默忽略」会让用户以为筛过了。请求该参数会返回 400 并说明
 * 「请拉取全部分页后在前端过滤」。
 */
@Tag(name = "需求变更记录", description = "需求字段与状态变更的流水")
@RestController
@RequestMapping("/api/v1/requirements/{id}/change-logs")
public class RequirementChangeLogController {

    private final RequirementChangeLogQueryService queryService;

    /**
     * 构造控制器。
     *
     * @param queryService 变更记录读用例
     */
    public RequirementChangeLogController(RequirementChangeLogQueryService queryService) {
        this.queryService = queryService;
    }

    /**
     * 变更记录列表。
     *
     * <p>{@code oldValue} / {@code newValue} 可能是 {@code null}：① 新增
     * （{@code oldValue = null}）；② {@code description} 的变更（两者都是
     * {@code null}，只表示「变了」——正文可能很长且可能含敏感信息，
     * 把它写进变更记录会让这张表膨胀）。
     *
     * <p>{@code operatorName} 在 M02 不可用时为 {@code null}，
     * 同时响应里带 {@code degradations}。
     *
     * @param id         需求标识
     * @param changeType 变更分类筛选，可为 {@code null}（当前不支持非空值）
     * @param pageNumber 页码，从 1 开始
     * @param pageSize   每页条数（上限 200）
     * @return 分页结果
     */
    @Operation(summary = "查询需求变更记录")
    @RequiresPermission("requirement:view")
    @GetMapping
    public Result<PageResult<RequirementChangeLogResponse>> list(
            @PathVariable long id,
            @RequestParam(required = false) String changeType,
            @RequestParam(defaultValue = "1") int pageNumber,
            @RequestParam(defaultValue = "20") int pageSize) {
        PageSlice<RequirementChangeLogView> slice =
                queryService.changeLogs(id, changeType, pageNumber, pageSize);
        return Result.success(
                PageResult.of(
                        slice.items().stream().map(RequirementChangeLogResponse::from).toList(),
                        slice.pageNumber(),
                        slice.pageSize(),
                        slice.total()),
                queryService.degradations());
    }
}

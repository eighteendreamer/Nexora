package com.nexora.task.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.task.adapter.input.web.dto.ReplaceTaskLabelsRequest;
import com.nexora.task.adapter.input.web.dto.ReplaceTaskRequirementsRequest;
import com.nexora.task.adapter.input.web.dto.TaskLabelListResponse;
import com.nexora.task.adapter.input.web.dto.TaskLinkReplaceResponse;
import com.nexora.task.adapter.input.web.dto.TaskRequirementListResponse;
import com.nexora.task.application.TaskDetailQueryService;
import com.nexora.task.application.TaskLinkCommandService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 任务关联接口（关联需求与标签的查询 / 整体替换）。
 *
 * <p>对应 {@code 04-api-contract.md} §8，权限点见 {@code 05-permission-matrix.md} §5.2。
 *
 * <p><strong>为什么关联与标签共用一个控制器</strong>：它们<strong>都是
 * 「整体替换」语义</strong>（{@code PUT} + {@code version} + 返回 {@code added} /
 * {@code removed} 差集），共用同一个响应形状 {@code TaskLinkReplaceResponse}。
 * 拆成两个类会让「替换的语义」有两处定义。
 *
 * <p><strong>「整体替换」必须在文档里写明</strong>（契约 §8.2）：未出现在请求里的
 * 关联会被<strong>解除</strong>——前端必须先 GET 再改，不能只提交要新增的那几条。
 * 否则「我只加了一条」与「其它关联被静默清空」会同时成立。
 *
 * <p><strong>读走详情读模型</strong>：关联需求与标签的读取由
 * {@code TaskDetailQueryService} 提供（详情里已包含这两块）。M07 / M06 不可用时
 * 对应区块为空列表（详情接口的整体降级策略），而不是 500。
 *
 * <p><strong>列表里的标签含「已删除」占位</strong>（决策 D55）：M06 已删除的标签
 * 在任务上仍留有标识，静默丢弃会让「任务上挂着 3 个标签」变成「显示 2 个」，
 * 而用户无法知道为什么。
 */
@Tag(name = "任务关联", description = "任务的关联需求与标签")
@RestController
@RequestMapping("/api/v1/tasks/{taskId}")
public class TaskLinkController {

    private final TaskDetailQueryService detailQueryService;
    private final TaskLinkCommandService linkCommandService;

    /**
     * 构造控制器。
     *
     * @param detailQueryService 详情读用例（关联区块的来源）
     * @param linkCommandService 关联写用例
     */
    public TaskLinkController(
            TaskDetailQueryService detailQueryService, TaskLinkCommandService linkCommandService) {
        this.detailQueryService = detailQueryService;
        this.linkCommandService = linkCommandService;
    }

    /**
     * 查询关联需求。
     *
     * <p>数据来源是 M07 的 {@code RequirementQueryFacade.findAllByIds}——<strong>一次
     * 批量调用</strong>，不是逐个（契约 §8.1）。响应刻意不含需求的 {@code path} /
     * {@code depth} / {@code description}：M07 的快照不含它们（物化路径是 M07 的
     * 实现细节，暴露它会让调用方开始依赖路径格式）。
     *
     * @param taskId 任务标识
     * @return 关联需求列表
     */
    @Operation(summary = "查询任务关联需求")
    @RequiresPermission("task:view")
    @GetMapping("/requirements")
    public Result<TaskRequirementListResponse> requirements(@PathVariable long taskId) {
        return Result.success(TaskRequirementListResponse.from(
                detailQueryService.detail(taskId).requirements()));
    }

    /**
     * 整体替换关联需求（幂等）。
     *
     * <p>逐条校验（需求存在且可见 / 同项目 / 非草稿 / 可写 / 数量 ≤ 上限）在应用层
     * 完成，失败即 400 / 404 / 409。空数组 = 清空全部关联（合法）。
     *
     * <p>响应返回 {@code added} / {@code removed} 差集（决策 D54）：前端要提示
     * 「已关联 1 条、已解除 1 条」，而前端自己算差集需要维护「原集合」的副本
     * ——那又是一个前端状态副本。
     *
     * @param taskId  任务标识
     * @param request 替换请求
     * @return 替换结果（含差集）
     */
    @Operation(summary = "整体替换任务关联需求")
    @RequiresPermission("task:link:manage")
    @PutMapping("/requirements")
    public Result<TaskLinkReplaceResponse> replaceRequirements(
            @PathVariable long taskId, @Valid @RequestBody ReplaceTaskRequirementsRequest request) {
        return Result.success(
                TaskLinkReplaceResponse.from(
                        linkCommandService.replaceRequirements(taskId, request.toCommand())));
    }

    /**
     * 查询任务标签。
     *
     * <p>数据来源是 M06 的 {@code ProjectQueryFacade.labelsOf} + 在内存里按
     * {@code labelId} 过滤（契约 §8.3）。解析不到的标签返回 {@code deleted: true}
     * 而不是丢弃（决策 D55）。
     *
     * @param taskId 任务标识
     * @return 标签列表
     */
    @Operation(summary = "查询任务标签")
    @RequiresPermission("task:view")
    @GetMapping("/labels")
    public Result<TaskLabelListResponse> labels(@PathVariable long taskId) {
        return Result.success(
                TaskLabelListResponse.from(detailQueryService.detail(taskId).labels()));
    }

    /**
     * 整体替换标签（幂等）。
     *
     * <p>标签必须属于任务所在项目（一次 {@code labelsOf} 比对），数量 ≤ 上限。
     * 空数组 = 清空全部标签（合法）。校验失败返回 {@code TASK_LABEL_NOT_IN_PROJECT}
     * 或 {@code TASK_LABEL_LIMIT_EXCEEDED}。
     *
     * @param taskId  任务标识
     * @param request 替换请求
     * @return 替换结果（含差集）
     */
    @Operation(summary = "整体替换任务标签")
    @RequiresPermission("task:link:manage")
    @PutMapping("/labels")
    public Result<TaskLinkReplaceResponse> replaceLabels(
            @PathVariable long taskId, @Valid @RequestBody ReplaceTaskLabelsRequest request) {
        return Result.success(
                TaskLinkReplaceResponse.from(
                        linkCommandService.replaceLabels(taskId, request.toCommand())));
    }
}

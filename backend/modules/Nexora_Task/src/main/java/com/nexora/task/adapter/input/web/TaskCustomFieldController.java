package com.nexora.task.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.task.adapter.input.web.dto.ReplaceTaskCustomFieldValuesRequest;
import com.nexora.task.adapter.input.web.dto.TaskCustomFieldListResponse;
import com.nexora.task.application.TaskCustomFieldService;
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
 * 任务自定义字段接口（查询 / 整体替换取值）。
 *
 * <p>对应 {@code 04-api-contract.md} §10.2，权限点见 {@code 05-permission-matrix.md} §5.2。
 *
 * <p><strong>M08 只编排，不存值</strong>：读写都走 M04 的 Facade
 * （读 {@code CustomFieldFacade}，写 {@code CustomFieldWriteFacade}），
 * {@code entityType} 是 {@code "TASK"}。M08 没有自定义字段的表——把取值搬进 M08
 * 会让「谁是取值的权威」变成两个答案。
 *
 * <p><strong>写入是整体替换</strong>（决策 D54 的同一手法）：未出现在请求里的字段
 * 会被<strong>清空</strong>。前端必须先 GET 再改，不能只提交要改的字段。
 * 这个语义来自 M04 的 Facade 签名，M08 不自己实现增量合并。
 *
 * <p><strong>校验透传 M04</strong>：取值不合法返回 {@code TASK_CUSTOM_FIELD_INVALID}
 * （透传 M04 的校验结果），M08 不重复实现一份字段类型校验。
 *
 * <p><strong>写入返回更新后的列表</strong>：与「写接口返回详情」一致——前端拿到
 * 归一化后的取值（M04 可能对取值做类型转换），不需要再发一次读请求。
 */
@Tag(name = "任务自定义字段", description = "任务自定义字段的查询与取值替换")
@RestController
@RequestMapping("/api/v1/tasks/{taskId}/custom-fields")
public class TaskCustomFieldController {

    private final TaskCustomFieldService customFieldService;

    /**
     * 构造控制器。
     *
     * @param customFieldService 自定义字段用例
     */
    public TaskCustomFieldController(TaskCustomFieldService customFieldService) {
        this.customFieldService = customFieldService;
    }

    /**
     * 自定义字段列表（定义 + 取值）。
     *
     * <p>M04 不可用时返回空列表 + 降级记录（契约 §1.7 第 6 条）：
     * 「自定义字段不可用」不应该让整个详情页 500。
     *
     * @param taskId 任务标识
     * @return 自定义字段列表
     */
    @Operation(summary = "查询任务自定义字段")
    @RequiresPermission("task:view")
    @GetMapping
    public Result<TaskCustomFieldListResponse> list(@PathVariable long taskId) {
        return Result.success(TaskCustomFieldListResponse.from(customFieldService.list(taskId)));
    }

    /**
     * 整体替换自定义字段取值。
     *
     * <p>字段标识的字符串键在这里被解析成数字键（{@code TaskWebSupport.fieldValues}），
     * 键不是数字时返回 400——静默丢弃会让「我填了但没保存上」无从解释。
     *
     * @param taskId  任务标识
     * @param request 替换请求
     * @return 替换后的自定义字段列表
     */
    @Operation(summary = "整体替换任务自定义字段取值")
    @RequiresPermission("task:custom-field:manage")
    @PutMapping
    public Result<TaskCustomFieldListResponse> replaceValues(
            @PathVariable long taskId,
            @Valid @RequestBody ReplaceTaskCustomFieldValuesRequest request) {
        customFieldService.replaceValues(
                taskId, request.toCommand(TaskWebSupport.fieldValues(request.values())));
        return Result.success(TaskCustomFieldListResponse.from(customFieldService.list(taskId)));
    }
}

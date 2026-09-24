package com.nexora.task.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.task.adapter.input.web.dto.DeleteTaskAttachmentRequest;
import com.nexora.task.adapter.input.web.dto.RegisterTaskAttachmentRequest;
import com.nexora.task.adapter.input.web.dto.TaskAttachmentResponse;
import com.nexora.task.application.TaskAttachmentCommandService;
import com.nexora.task.application.TaskAttachmentQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 任务附件接口（列表 / 元数据登记 / 删除）。
 *
 * <p>对应 {@code 04-api-contract.md} §7，权限点见 {@code 05-permission-matrix.md} §5.2。
 *
 * <p><strong>本模块不代理文件上传</strong>：前端直传对象存储，拿到 {@code storageKey}
 * 后调本接口登记元数据。M08 <strong>不认识存储</strong>——它只保存「这个任务有一个
 * 叫 X 的文件，键是 Y」这一事实。让 M08 参与上传会让「存储供应商」渗进任务的契约。
 *
 * <p><strong>{@code storageKey} 由调用方生成</strong>（决策 D61）：M19 Storage 未交付，
 * 因此第一阶段由前端直传后把最终键登记进来（与 M07 的 {@code requirement_attachment}
 * 相同做法）。接口<strong>不接受 URL</strong>——库层 CHECK 拒绝含 {@code ':'} 的值，
 * 而领域值对象 {@code StorageKey} 会先给出一个可读的 400。
 *
 * <p><strong>附件是协作痕迹，不受任务终态限制</strong>：{@code DONE} / {@code CANCELLED}
 * 的任务仍可追加附件。
 *
 * <p><strong>为什么列表不分页</strong>：单条任务的附件数被配置
 * （{@code nexora.task.attachment.max-count}）封顶，分页只会增加一层前端不需要的复杂度。
 */
@Tag(name = "任务附件", description = "任务附件的元数据登记、查询与删除")
@RestController
@RequestMapping("/api/v1/tasks/{taskId}/attachments")
public class TaskAttachmentController {

    private final TaskAttachmentQueryService queryService;
    private final TaskAttachmentCommandService commandService;

    /**
     * 构造控制器。
     *
     * @param queryService   附件读用例
     * @param commandService 附件写用例
     */
    public TaskAttachmentController(
            TaskAttachmentQueryService queryService, TaskAttachmentCommandService commandService) {
        this.queryService = queryService;
        this.commandService = commandService;
    }

    /**
     * 附件列表。
     *
     * <p>返回 {@code uploadStatus} 与 {@code downloadable}，<strong>不返回
     * {@code storageKey} 也不返回下载 URL</strong>：下载地址由对象存储（M19）协调产生，
     * M08 不生成 URL；{@code storageKey} 是可推断存储布局的内部标识。
     *
     * @param taskId 任务标识
     * @return 附件列表
     */
    @Operation(summary = "查询附件列表")
    @RequiresPermission("task:view")
    @GetMapping
    public Result<List<TaskAttachmentResponse>> list(@PathVariable long taskId) {
        return Result.success(
                queryService.list(taskId).stream().map(TaskAttachmentResponse::from).toList());
    }

    /**
     * 登记附件元数据。
     *
     * <p><strong>{@code fileSize} 的上限来自配置</strong>
     * （{@code nexora.task.attachment.max-size-bytes}，默认 20MB），是租户可调的，
     * 因此不在 {@code @Size} 注解里——硬编码会让「改配置」需要重新发布后端。
     * 数量上限同理。
     *
     * <p>登记的附件状态由请求体的 {@code uploadStatus} 决定（未传时由应用层取默认值）：
     * 「元数据已登记」不等于「文件已上传成功」，只有 {@code READY} 才可下载。
     *
     * @param taskId  任务标识
     * @param request 登记请求
     * @return 新附件
     */
    @Operation(summary = "登记附件元数据")
    @RequiresPermission("task:attachment")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Result<TaskAttachmentResponse> register(
            @PathVariable long taskId,
            @Valid @RequestBody RegisterTaskAttachmentRequest request) {
        return Result.success(
                TaskAttachmentResponse.from(commandService.register(taskId, request.toCommand())));
    }

    /**
     * 删除附件（<strong>高危</strong>，需二次确认，物理删除，{@code 204}）。
     *
     * <p><strong>与评论不同，附件是物理删除</strong>：附件行只保存元数据，真正的内容
     * 在对象存储里，留一行指向已删除对象的记录没有意义。对象存储侧的清理由 M19 负责，
     * 本模块只删自己那一行。因此要求二次确认（契约 §7.2）。
     *
     * <p>漏传 {@code confirmed} 返回 428 {@code CONFIRMATION_REQUIRED}。
     *
     * @param taskId       任务标识
     * @param attachmentId 附件标识
     * @param request      删除请求（含二次确认）
     * @return 空响应（204）
     */
    @Operation(summary = "删除附件")
    @RequiresPermission("task:attachment:delete")
    @DeleteMapping("/{attachmentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public Result<Void> delete(
            @PathVariable long taskId,
            @PathVariable long attachmentId,
            @Valid @RequestBody DeleteTaskAttachmentRequest request) {
        commandService.delete(taskId, attachmentId, request.toCommand());
        return Result.success();
    }
}

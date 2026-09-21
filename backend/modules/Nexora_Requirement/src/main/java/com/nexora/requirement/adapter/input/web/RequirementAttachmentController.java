package com.nexora.requirement.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.requirement.adapter.input.web.dto.RegisterRequirementAttachmentRequest;
import com.nexora.requirement.adapter.input.web.dto.RequirementAttachmentResponse;
import com.nexora.requirement.adapter.input.web.dto.UpdateRequirementAttachmentStatusRequest;
import com.nexora.requirement.application.RequirementAttachmentCommandService;
import com.nexora.requirement.application.RequirementAttachmentQueryService;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 需求附件接口（元数据登记 / 状态回执 / 删除）。
 *
 * <p>对应 {@code 04-api-contract.md} §7，权限点见 {@code 05-permission-matrix.md} §5.2。
 *
 * <p><strong>本模块不代理文件上传</strong>（决策 D67）：前端直传对象存储，
 * 拿到 {@code storageKey} 后调本接口登记元数据。M07 <strong>不认识存储</strong>——
 * 它只保存「这个需求有一个叫 X 的文件，键是 Y」这一事实。
 * 让 M07 参与上传会让「存储供应商」渗进需求的契约。
 *
 * <p><strong>{@code storageKey} 由前端生成</strong>：前端直传时它已经知道最终键。
 * 接口<strong>不接受 URL</strong>——库层 CHECK 拒绝含 {@code ':'} 的值，
 * 而领域值对象 {@code StorageKey} 会先给出一个可读的 400。
 *
 * <p><strong>上传状态机是严格的</strong>（契约 §7.2）：{@code READY} 是终态，
 * 不允许 {@code READY → FAILED}——「就绪」是一个单向的事实，
 * 允许回退会让「用户看到可下载的附件突然变成失败」而文件其实还在。
 *
 * <p><strong>附件是协作痕迹，不受需求终态限制</strong>（决策 D66）：
 * {@code DONE} / {@code CANCELLED} 的需求仍可追加附件。
 *
 * <p><strong>为什么列表不分页</strong>：单条需求的附件数被配置
 * （{@code requirement.attachment.max-count}，默认 50）封顶，
 * 分页只会增加一层前端不需要的复杂度。
 */
@Tag(name = "需求附件", description = "需求附件的元数据登记、状态回执与删除")
@RestController
@RequestMapping("/api/v1/requirements/{id}/attachments")
public class RequirementAttachmentController {

    private final RequirementAttachmentQueryService queryService;
    private final RequirementAttachmentCommandService commandService;

    /**
     * 构造控制器。
     *
     * @param queryService   附件读用例
     * @param commandService 附件写用例
     */
    public RequirementAttachmentController(
            RequirementAttachmentQueryService queryService,
            RequirementAttachmentCommandService commandService) {
        this.queryService = queryService;
        this.commandService = commandService;
    }

    /**
     * 附件列表。
     *
     * <p>返回 {@code storageKey} 而不是下载 URL：下载地址由对象存储（M19）的协调产生，
     * M07 不生成 URL。把 URL 拼在响应里会让「存储实现」渗进本模块的契约。
     *
     * @param id 需求标识
     * @return 附件列表
     */
    @Operation(summary = "查询附件列表")
    @RequiresPermission("requirement:view")
    @GetMapping
    public Result<List<RequirementAttachmentResponse>> list(@PathVariable long id) {
        return Result.success(
                queryService.list(id).stream()
                        .map(RequirementAttachmentResponse::from)
                        .toList(),
                queryService.degradations());
    }

    /**
     * 登记附件元数据。
     *
     * <p><strong>{@code fileSize} 的上限来自配置</strong>
     * （{@code requirement.attachment.max-size-bytes}，默认 20MB），
     * 是租户可调的，因此不在 {@code @Size} 注解里——硬编码会让「改配置」
     * 需要重新发布后端。数量上限同理（{@code requirement.attachment.max-count}）。
     *
     * <p>登记的附件状态为 {@code PENDING}：只有前端回调 {@code READY} 之后才可下载
     * ——「元数据已登记」不等于「文件已上传成功」。
     *
     * @param id      需求标识
     * @param request 登记请求
     * @return 新附件
     */
    @Operation(summary = "登记附件元数据")
    @RequiresPermission("requirement:attachment")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Result<RequirementAttachmentResponse> register(
            @PathVariable long id,
            @Valid @RequestBody RegisterRequirementAttachmentRequest request) {
        return Result.success(
                RequirementAttachmentResponse.from(
                        commandService.register(id, request.toCommand())));
    }

    /**
     * 更新附件上传状态（前端上传完成后的回调）。
     *
     * <p>合法流转：{@code PENDING → READY} / {@code PENDING → FAILED} /
     * {@code FAILED → PENDING}（重试）。其余一律 409
     * {@code REQUIREMENT_ATTACHMENT_STATUS_INVALID}。
     *
     * @param id           需求标识
     * @param attachmentId 附件标识
     * @param request      状态更新请求
     * @return 更新后的附件
     */
    @Operation(summary = "更新附件上传状态")
    @RequiresPermission("requirement:attachment")
    @PatchMapping("/{attachmentId}")
    public Result<RequirementAttachmentResponse> updateStatus(
            @PathVariable long id,
            @PathVariable long attachmentId,
            @Valid @RequestBody UpdateRequirementAttachmentStatusRequest request) {
        return Result.success(
                RequirementAttachmentResponse.from(
                        commandService.updateStatus(id, attachmentId, request.toCommand())));
    }

    /**
     * 删除附件（物理删除，{@code 204}）。
     *
     * <p><strong>与评论不同，附件是物理删除</strong>：附件行只保存元数据，
     * 真正的内容在对象存储里，留一行指向已删除对象的记录没有意义。
     * 对象存储侧的清理由 M19 负责，本模块只删自己那一行。
     *
     * <p>审计记 {@code requirement.attachment.delete}（含附件标识，
     * 不含 {@code storageKey}——它是可推断存储布局的内部标识）。
     *
     * @param id           需求标识
     * @param attachmentId 附件标识
     * @return 空响应（204）
     */
    @Operation(summary = "删除附件")
    @RequiresPermission("requirement:attachment:delete")
    @DeleteMapping("/{attachmentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public Result<Void> delete(@PathVariable long id, @PathVariable long attachmentId) {
        commandService.delete(id, attachmentId);
        return Result.success();
    }
}

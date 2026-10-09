package com.nexora.testcase.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.testcase.adapter.input.web.dto.ConfirmAttachmentRequest;
import com.nexora.testcase.adapter.input.web.dto.LinkRequirementRequest;
import com.nexora.testcase.adapter.input.web.dto.LinkTaskRequest;
import com.nexora.testcase.adapter.input.web.dto.RegisterAttachmentRequest;
import com.nexora.testcase.adapter.input.web.dto.ReplaceLinksRequest;
import com.nexora.testcase.adapter.input.web.dto.ReplaceTagsRequest;
import com.nexora.testcase.adapter.input.web.dto.TestCaseAttachmentResponse;
import com.nexora.testcase.adapter.input.web.dto.TestCaseLinkResponse;
import com.nexora.testcase.application.TestCaseAccessGuard;
import com.nexora.testcase.application.TestCaseAttachmentCommandService;
import com.nexora.testcase.application.TestCaseDetailQueryService;
import com.nexora.testcase.application.TestCaseExternalLinkCommandService;
import com.nexora.testcase.application.TestCaseLinkCommandService;
import com.nexora.testcase.application.TestCaseTagCommandService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用例协作接口（标签 / 外部链接 / 附件 / 关联需求 / 关联任务）。
 *
 * <p>对应 {@code 04-api-contract.md} §7 与 §8。
 *
 * <p>⚠️ <strong>「外部链接」与「关联需求/任务」是两件事</strong>：
 * <ul>
 *   <li>{@code /links} 是<strong>指向外部的 URL</strong>（脑图 / 设计稿 / 外部平台的用例页）</li>
 *   <li>{@code /requirement} 与 {@code /task} 是<strong>跨模块关联</strong>，
 *       要调 M07 / M08 的 Facade 校验「存在 + 同项目 + 可写」</li>
 * </ul>
 * 两者在界面上都叫「关联」，但一个只做 URL 格式校验、另一个要做跨模块判定——
 * 合成一个端点会让「为什么这个关联报 409、那个只报 400」无法解释。
 *
 * <p><strong>查询接口走 {@link TestCaseDetailQueryService}，不直接注入仓储</strong>：
 * 控制器直接注入仓储会让「可见性校验」变成<strong>可选的</strong>——
 * 下一个新增的端点很容易忘记调它，而忘记的表现是
 * <strong>一条绕过可见性的读取路径</strong>，不报错。
 * 放在服务里让「校验 + 查询」成为一个不可分割的动作。
 * （M07 / M08 的控制器也都不直接依赖仓储。）
 */
@Tag(name = "用例协作", description = "标签 / 外部链接 / 附件 / 需求任务关联")
@RestController
@RequestMapping("/api/v1/test-cases/{testCaseId}")
public class TestCaseCollaborationController {

    private final TestCaseTagCommandService tagService;
    private final TestCaseExternalLinkCommandService linkService;
    private final TestCaseAttachmentCommandService attachmentService;
    private final TestCaseLinkCommandService requirementTaskLinkService;
    private final TestCaseDetailQueryService detailQueryService;

    /**
     * 构造控制器。
     *
     * @param tagService                 标签写用例
     * @param linkService                外部链接写用例
     * @param attachmentService          附件写用例
     * @param requirementTaskLinkService 需求 / 任务关联写用例
     * @param detailQueryService         用例详情读用例（查询路径——**含可见性校验**）
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public TestCaseCollaborationController(
            TestCaseTagCommandService tagService,
            TestCaseExternalLinkCommandService linkService,
            TestCaseAttachmentCommandService attachmentService,
            TestCaseLinkCommandService requirementTaskLinkService,
            TestCaseDetailQueryService detailQueryService) {
        this.tagService = tagService;
        this.linkService = linkService;
        this.attachmentService = attachmentService;
        this.requirementTaskLinkService = requirementTaskLinkService;
        this.detailQueryService = detailQueryService;
    }

    /**
     * 查用例的标签标识列表。
     *
     * @param testCaseId 用例标识
     * @return 标签标识列表
     */
    @Operation(summary = "查询用例标签")
    @RequiresPermission("testcase:view")
    @GetMapping("/tags")
    public Result<List<Long>> tags(@PathVariable long testCaseId) {
        return Result.success(detailQueryService.tagIds(testCaseId));
    }

    /**
     * 整体替换用例标签。
     *
     * @param testCaseId 用例标识
     * @param request    请求
     * @return 空结果
     */
    @Operation(summary = "整体替换用例标签")
    @RequiresPermission("testcase:tag:replace")
    @PutMapping("/tags")
    public Result<Void> replaceTags(
            @PathVariable long testCaseId,
            @Valid @RequestBody ReplaceTagsRequest request) {
        tagService.replaceTags(testCaseId, request.toCommand());
        return Result.success();
    }

    /**
     * 查用例的外部链接。
     *
     * @param testCaseId 用例标识
     * @return 链接列表
     */
    @Operation(summary = "查询用例外部链接")
    @RequiresPermission("testcase:view")
    @GetMapping("/links")
    public Result<List<TestCaseLinkResponse>> links(@PathVariable long testCaseId) {
        return Result.success(detailQueryService.links(testCaseId).stream()
                .map(TestCaseLinkResponse::from)
                .toList());
    }

    /**
     * 整体替换用例外部链接。
     *
     * @param testCaseId 用例标识
     * @param request    请求
     * @return 空结果
     */
    @Operation(summary = "整体替换用例外部链接")
    @RequiresPermission("testcase:link:replace")
    @PutMapping("/links")
    public Result<Void> replaceLinks(
            @PathVariable long testCaseId,
            @Valid @RequestBody ReplaceLinksRequest request) {
        linkService.replaceLinks(testCaseId, request.toCommand());
        return Result.success();
    }

    /**
     * 查用例的附件。
     *
     * @param testCaseId 用例标识
     * @return 附件列表
     */
    @Operation(summary = "查询用例附件")
    @RequiresPermission("testcase:view")
    @GetMapping("/attachments")
    public Result<List<TestCaseAttachmentResponse>> attachments(@PathVariable long testCaseId) {
        return Result.success(detailQueryService.attachments(testCaseId).stream()
                .map(TestCaseAttachmentResponse::from)
                .toList());
    }

    /**
     * 登记附件元数据（<strong>不做文件上传</strong>）。
     *
     * @param testCaseId 用例标识
     * @param request    请求
     * @return 新附件的标识
     */
    @Operation(summary = "登记用例附件元数据")
    @RequiresPermission("testcase:attachment:add")
    @PostMapping("/attachments")
    @ResponseStatus(HttpStatus.CREATED)
    public Result<Long> registerAttachment(
            @PathVariable long testCaseId,
            @Valid @RequestBody RegisterAttachmentRequest request) {
        return Result.success(attachmentService.register(testCaseId, request.toCommand()));
    }

    /**
     * 确认附件上传完成（{@code PENDING → READY}）。
     *
     * <p>⚠️ <strong>2026-10-09 新增</strong>：补上契约 §7.4 里一直缺失的「确认动作」
     * （{@code OPEN-DECISIONS} O-45）。此前附件**永远停在 {@code PENDING}**。
     *
     * <p>⚠️ 服务端会拿 {@code storageKey} 去 M19 复核（签发过 + 已核实），
     * **不信**客户端说「传完了」。
     *
     * @param testCaseId   用例标识
     * @param attachmentId 附件标识
     * @param request      请求（只带 {@code storageKey}）
     * @return 空结果
     */
    @Operation(summary = "确认附件上传完成（服务端向对象存储复核）")
    @RequiresPermission("testcase:attachment:add")
    @PatchMapping("/attachments/{attachmentId}")
    public Result<Void> confirmAttachment(
            @PathVariable long testCaseId,
            @PathVariable long attachmentId,
            @Valid @RequestBody ConfirmAttachmentRequest request) {
        attachmentService.confirm(testCaseId, attachmentId, request.toCommand());
        return Result.success();
    }

    /**
     * 删除附件（<strong>高危 + 二次确认</strong>）。
     *
     * @param testCaseId   用例标识
     * @param attachmentId 附件标识
     * @param confirmed    是否已二次确认
     * @return 空结果
     */
    @Operation(summary = "删除用例附件（高危，需二次确认）")
    @RequiresPermission("testcase:attachment:delete")
    @DeleteMapping("/attachments/{attachmentId}")
    public Result<Void> deleteAttachment(
            @PathVariable long testCaseId,
            @PathVariable long attachmentId,
            @RequestParam(required = false) Boolean confirmed) {
        attachmentService.delete(testCaseId, attachmentId,
                new com.nexora.testcase.application.command.DeleteAttachmentCommand(confirmed));
        return Result.success();
    }

    /**
     * 关联 / 解除关联需求。
     *
     * @param testCaseId 用例标识
     * @param request    请求
     * @return 空结果
     */
    @Operation(summary = "关联 / 解除关联需求")
    @RequiresPermission("testcase:link:requirement")
    @PutMapping("/requirement")
    public Result<Void> linkRequirement(
            @PathVariable long testCaseId,
            @Valid @RequestBody LinkRequirementRequest request) {
        requirementTaskLinkService.linkRequirement(testCaseId, request.toCommand());
        return Result.success();
    }

    /**
     * 关联 / 解除关联任务。
     *
     * @param testCaseId 用例标识
     * @param request    请求
     * @return 空结果
     */
    @Operation(summary = "关联 / 解除关联任务")
    @RequiresPermission("testcase:link:task")
    @PutMapping("/task")
    public Result<Void> linkTask(
            @PathVariable long testCaseId,
            @Valid @RequestBody LinkTaskRequest request) {
        requirementTaskLinkService.linkTask(testCaseId, request.toCommand());
        return Result.success();
    }
}

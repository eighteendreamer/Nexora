package com.nexora.audit.adapter.input.web;

import com.nexora.audit.adapter.input.web.dto.ArchiveBatchResponse;
import com.nexora.audit.adapter.input.web.dto.CreateArchiveBatchRequest;
import com.nexora.audit.application.AuditArchiveService;
import com.nexora.audit.domain.model.AuditArchiveBatch;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.security.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 归档批次接口。
 *
 * <p>对应 {@code 04-api-contract.md} §8，权限见 §11。
 *
 * <p>归档是**平台级运维动作**，且 {@code purge} 是本模块唯一能真正删除审计数据的入口，
 * 因此整组接口只给 {@code audit:archive:manage}（仅平台方）。
 *
 * <p><strong>不允许跳步</strong>：{@code PENDING → detach} 会被领域对象的状态机拒绝，
 * 返回 {@code AUDIT_ARCHIVE_STATE_INVALID}。规则放在领域对象而不是控制器里，
 * 是为了让「非法推进」在编译与单元测试层面就无法表达。
 */
@Tag(name = "审计归档", description = "归档批次的生命周期管理（仅平台方）")
@RestController
@RequestMapping("/api/v1/audit/archive-batches")
public class AuditArchiveController {

    private final AuditArchiveService archiveService;
    private final CurrentOperatorResolver operatorResolver;

    /**
     * 构造控制器。
     *
     * @param archiveService     归档用例
     * @param operatorResolver   当前操作人解析
     */
    public AuditArchiveController(
            AuditArchiveService archiveService, CurrentOperatorResolver operatorResolver) {
        this.archiveService = archiveService;
        this.operatorResolver = operatorResolver;
    }

    /**
     * 分页查询归档批次。
     *
     * @param page     页码
     * @param pageSize 每页条数
     * @return 分页结果
     */
    @Operation(summary = "查询归档批次列表")
    @RequiresPermission("audit:archive:manage")
    @GetMapping
    public Result<PageResult<ArchiveBatchResponse>> page(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        PageSlice<AuditArchiveBatch> slice = archiveService.page(page, pageSize);
        return Result.success(
                PageResult.of(
                        slice.items().stream().map(ArchiveBatchResponse::from).toList(),
                        slice.pageNumber(),
                        slice.pageSize(),
                        slice.total()));
    }

    /**
     * 查询归档批次详情。
     *
     * @param batchId 批次标识
     * @return 批次
     */
    @Operation(summary = "查询归档批次详情")
    @RequiresPermission("audit:archive:manage")
    @GetMapping("/{batchId}")
    public Result<ArchiveBatchResponse> detail(@PathVariable long batchId) {
        return Result.success(ArchiveBatchResponse.from(archiveService.detail(batchId)));
    }

    /**
     * 创建归档批次（并立即导出）。
     *
     * @param request 创建请求
     * @return 批次
     */
    @Operation(summary = "创建归档批次")
    @RequiresPermission("audit:archive:manage")
    @PostMapping
    public Result<ArchiveBatchResponse> create(@Valid @RequestBody CreateArchiveBatchRequest request) {
        return Result.success(
                ArchiveBatchResponse.from(
                        archiveService.create(
                                request.partitionName(),
                                request.targetUri(),
                                Boolean.TRUE.equals(request.confirmed()),
                                operatorResolver.resolve())));
    }

    /**
     * 校验归档文件。
     *
     * @param batchId 批次标识
     * @return 批次
     */
    @Operation(summary = "校验归档文件")
    @RequiresPermission("audit:archive:manage")
    @PostMapping("/{batchId}/verify")
    public Result<ArchiveBatchResponse> verify(@PathVariable long batchId) {
        return Result.success(
                ArchiveBatchResponse.from(archiveService.verify(batchId, operatorResolver.resolve())));
    }

    /**
     * 分离归档分区。
     *
     * @param batchId 批次标识
     * @return 批次
     */
    @Operation(summary = "分离归档分区")
    @RequiresPermission("audit:archive:manage")
    @PostMapping("/{batchId}/detach")
    public Result<ArchiveBatchResponse> detach(@PathVariable long batchId) {
        return Result.success(
                ArchiveBatchResponse.from(archiveService.detach(batchId, operatorResolver.resolve())));
    }

    /**
     * 清除归档文件（保留期已过，最终删除）。
     *
     * @param batchId   批次标识
     * @param confirmed 是否已二次确认
     * @return 批次
     */
    @Operation(summary = "清除归档文件")
    @RequiresPermission("audit:archive:manage")
    @PostMapping("/{batchId}/purge")
    public Result<ArchiveBatchResponse> purge(
            @PathVariable long batchId, @RequestParam boolean confirmed) {
        return Result.success(
                ArchiveBatchResponse.from(
                        archiveService.purge(batchId, confirmed, operatorResolver.resolve())));
    }
}

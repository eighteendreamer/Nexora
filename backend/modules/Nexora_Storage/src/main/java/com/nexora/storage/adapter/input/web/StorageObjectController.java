package com.nexora.storage.adapter.input.web;

import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.storage.adapter.input.web.dto.CompleteMultipartRequest;
import com.nexora.storage.adapter.input.web.dto.PresignPartsRequest;
import com.nexora.storage.adapter.input.web.dto.PresignUploadRequest;
import com.nexora.storage.adapter.input.web.dto.PresignUploadResponse;
import com.nexora.storage.adapter.input.web.dto.PresignedPartResponse;
import com.nexora.storage.adapter.input.web.dto.StorageObjectResponse;
import com.nexora.storage.adapter.input.web.dto.UploadedPartResponse;
import com.nexora.storage.application.ObjectQueryService;
import com.nexora.storage.application.ObjectUploadService;
import com.nexora.storage.application.command.PresignUploadCommand;
import com.nexora.storage.application.query.DownloadUrl;
import com.nexora.storage.domain.model.ContentType;
import com.nexora.storage.domain.model.ObjectEtag;
import com.nexora.storage.domain.model.ObjectSize;
import com.nexora.storage.domain.model.StorageStatus;
import com.nexora.storage.domain.port.UploadedPart;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 对象存储端点（{@code 04-api-contract.md} §二）。
 *
 * <h2>⚠️⚠️ 路径里用的是 {@code id}，<u>不是</u> {@code key}</h2>
 * <p>{@code key} 的形状是 {@code t{tenantId}/{yyyy}/{MM}/{ULID}} ——
 * <strong>它含 3 个 {@code /}</strong>，不能做路径变量：
 * <ul>
 *   <li>直接放进去 → Spring 的路径匹配<strong>按 {@code /} 分段</strong>，会切成 4 段；</li>
 *   <li>URL 编码 {@code %2F} → <strong>Spring / Tomcat 默认拒绝并返回 400</strong>，
 *       要绕过必须改容器的 {@code ALLOW_ENCODED_SLASH}。</li>
 * </ul>
 * <p>因此<strong>本模块的 HTTP 层一律用 {@code id}</strong>，
 * 而 {@code key} 只在<strong>响应</strong>里出现（供消费方存）。
 *
 * <h2>⚠️ 本模块<u>没有</u>「上传 / 下载字节」的端点</h2>
 * <p>字节走<strong>预签名 URL 直传</strong>（{@code 00-scope} D5/D6）——
 * 应用服务器不成为大文件通道。
 *
 * <h2>⚠️ 本期实现 6 个端点，另有 3 个随 provider 适配器交付</h2>
 * <p>未实现的三个是<strong>分片续签 / 列出已上传分片 / 完成分片</strong>
 * （{@code 04-api-contract} 端点 4/5/6）——
 * 它们只对 &gt;8 MiB 的上传可达，且服务方法是对 provider 端口的<strong>纯委托</strong>。
 * ⚠️ 见 {@code 09-test-plan} §八：这一条**如实登记**，不冒充已覆盖。
 */
@Tag(name = "对象存储", description = "对象的预分配、核实、查询与删除")
@RestController
@RequestMapping("/api/v1/storage/objects")
public class StorageObjectController {

    private final ObjectUploadService uploadService;
    private final ObjectQueryService queryService;

    /**
     * 构造。
     *
     * @param uploadService 写服务（预分配 / 核实 / 删除）
     * @param queryService  读服务（列表 / 详情 / 下载地址）
     */
    public StorageObjectController(
            ObjectUploadService uploadService, ObjectQueryService queryService) {
        this.uploadService = uploadService;
        this.queryService = queryService;
    }

    /**
     * 预分配：签发对象键与上传地址。
     *
     * @param request 请求体
     * @return 预分配结果（含 {@code id} 与 {@code key}）
     */
    @PostMapping
    @RequiresPermission("storage:upload")
    @Operation(summary = "预分配对象键与上传地址")
    public Result<PresignUploadResponse> presign(@Valid @RequestBody PresignUploadRequest request) {
        return Result.success(
                PresignUploadResponse.from(
                        uploadService.presign(
                                new PresignUploadCommand(
                                        new ObjectSize(request.declaredSize()),
                                        ContentType.orNull(request.contentType())))));
    }

    /**
     * 列表（本租户、未删除）。
     *
     * @param status   状态过滤，可为 {@code null}
     * @param page     页码（从 1 开始）
     * @param pageSize 每页条数
     * @return 分页结果
     */
    @GetMapping
    @RequiresPermission("storage:view")
    @Operation(summary = "对象列表")
    public Result<PageResult<StorageObjectResponse>> list(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        var slice =
                queryService.list(
                        status == null ? null : StorageStatus.valueOf(status), page, pageSize);
        return Result.success(
                PageResult.of(
                        slice.items().stream().map(StorageObjectResponse::from).toList(),
                        page,
                        pageSize,
                        slice.total()));
    }

    /**
     * 详情。
     *
     * @param id 对象标识
     * @return 对象视图
     */
    @GetMapping("/{id}")
    @RequiresPermission("storage:view")
    @Operation(summary = "对象详情")
    public Result<StorageObjectResponse> detail(@PathVariable long id) {
        return Result.success(StorageObjectResponse.from(queryService.detail(id)));
    }

    /**
     * 核实：调对象存储判定「字节真的在不在」。
     *
     * <p>⚠️ <strong>这一步不能省</strong> —— 若客户端直接去 M07 登记元数据，
     * 附件会在「存储里没有字节」的情况下被登记为 {@code READY}。
     *
     * @param id 对象标识
     * @return 核实后的对象视图
     */
    @PostMapping("/{id}/verify")
    @RequiresPermission("storage:upload")
    @Operation(summary = "核实对象（服务端向对象存储确认字节存在）")
    public Result<StorageObjectResponse> verify(@PathVariable long id) {
        return Result.success(StorageObjectResponse.from(uploadService.verify(id)));
    }

    /**
     * 分片续签（{@code 04-api-contract.md} §3.2，端点 4）。
     *
     * <p>⚠️ 只签客户端要的那几个分片 —— 已上传的不需要重签。
     *
     * @param id      对象标识
     * @param request 要签的分片序号
     * @return 分片地址
     */
    @PostMapping("/{id}/parts")
    @RequiresPermission("storage:upload")
    @Operation(summary = "分片续签（只重签指定的分片）")
    public Result<List<PresignedPartResponse>> presignParts(
            @PathVariable long id, @Valid @RequestBody PresignPartsRequest request) {
        return Result.success(
                uploadService.presignParts(id, request.partNumbers()).stream()
                        .map(PresignedPartResponse::from)
                        .toList());
    }

    /**
     * 已上传的分片（{@code 04-api-contract.md} §3.2，端点 5）—— **断点续传用**。
     *
     * @param id 对象标识
     * @return 已上传的分片
     */
    @GetMapping("/{id}/parts")
    @RequiresPermission("storage:view")
    @Operation(summary = "已上传的分片（断点续传用）")
    public Result<List<UploadedPartResponse>> listParts(@PathVariable long id) {
        return Result.success(
                queryService.listParts(id).stream().map(UploadedPartResponse::from).toList());
    }

    /**
     * 完成分片上传（{@code 04-api-contract.md} §3.3，端点 6）。
     *
     * <p>⚠️ 完成后对象<strong>仍是 {@code PENDING}</strong> —— 还要调 {@code verify}。
     *
     * @param id      对象标识
     * @param request 各分片（序号 + ETag + 大小）
     * @return 对象视图
     */
    @PostMapping("/{id}/complete")
    @RequiresPermission("storage:upload")
    @Operation(summary = "完成分片上传（合并分片）")
    public Result<StorageObjectResponse> completeMultipart(
            @PathVariable long id, @Valid @RequestBody CompleteMultipartRequest request) {
        return Result.success(
                StorageObjectResponse.from(
                        uploadService.completeMultipart(
                                id,
                                request.parts().stream()
                                        .map(
                                                part ->
                                                        new UploadedPart(
                                                                part.partNumber(),
                                                                new ObjectSize(part.size()),
                                                                new ObjectEtag(part.etag())))
                                        .toList())));
    }

    /**
     * 按对象键签发下载地址（{@code 04-api-contract} §3.5，端点 10）。
     *
     * <p>⚠️ <strong>消费方的前端用它</strong>：M07/M08/M09 只存了 {@code storageKey}，
     * 不持有本模块的对象 id（{@code OPEN-DECISIONS} O-46）。
     *
     * <p>⚠️ <strong>key 走 query 而非路径</strong> —— 含 {@code /} 的 key 做不了路径变量
     * （§1.1 已核实）。这是 §1.2「key 只出现在响应里」的显式例外，理由见该节。
     *
     * <p>⚠️ 与 {@code GET /storage/objects/{id}} 的路径**同为 2 段**，
     * 但 Spring 的 {@code PathPattern} 匹配<strong>字面量优先于变量</strong>，
     * 因此 {@code /storage/objects/download-url} 不会落到 {@code {id}} 上
     * （否则会把 "download-url" 当 long 转换，得到一个 400）。
     *
     * @param key      对象键
     * @param fileName 建议文件名，可为 {@code null}
     * @return 下载地址
     */
    @GetMapping("/download-url")
    @RequiresPermission("storage:download")
    @Operation(summary = "按对象键签发下载地址（供消费方前端用）")
    public Result<DownloadUrl> downloadUrlByKey(
            @RequestParam String key, @RequestParam(required = false) String fileName) {
        return Result.success(queryService.downloadUrlByKey(key, fileName));
    }

    /**
     * 签发下载地址。
     *
     * @param id       对象标识
     * @param fileName 建议文件名，可为 {@code null}
     * @return 下载地址
     */
    @GetMapping("/{id}/download-url")
    @RequiresPermission("storage:download")
    @Operation(summary = "签发下载地址")
    public Result<DownloadUrl> downloadUrl(
            @PathVariable long id, @RequestParam(required = false) String fileName) {
        return Result.success(queryService.downloadUrl(id, fileName));
    }

    /**
     * 删除对象（**不可逆**）。
     *
     * <p>⚠️ {@code confirmed} 与 {@code version} <strong>都必填</strong> ——
     * 前者是平台的高危操作闸门，后者防并发覆盖。
     *
     * @param id        对象标识
     * @param version   乐观锁版本
     * @param confirmed 二次确认位
     * @return 删除后的对象视图
     */
    @DeleteMapping("/{id}")
    @RequiresPermission("storage:delete")
    @Operation(summary = "删除对象")
    public Result<StorageObjectResponse> delete(
            @PathVariable long id,
            @RequestParam Long version,
            @RequestParam Boolean confirmed) {
        return Result.success(
                StorageObjectResponse.from(uploadService.delete(id, version, confirmed)));
    }
}

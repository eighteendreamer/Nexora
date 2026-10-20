package com.nexora.artifact.adapter.input.web;

import com.nexora.artifact.adapter.input.web.dto.ArtifactResponse;
import com.nexora.artifact.adapter.input.web.dto.DownloadResponse;
import com.nexora.artifact.adapter.input.web.dto.PurgeResponse;
import com.nexora.artifact.adapter.input.web.dto.ReferenceResponse;
import com.nexora.artifact.adapter.input.web.dto.RegisterArtifactRequest;
import com.nexora.artifact.adapter.input.web.dto.VerifyResponse;
import com.nexora.artifact.application.ArtifactCommandService;
import com.nexora.artifact.application.ArtifactQueryService;
import com.nexora.artifact.application.ArtifactView;
import com.nexora.artifact.domain.model.ArtifactKind;
import com.nexora.artifact.domain.model.ArtifactStatus;
import com.nexora.artifact.domain.repository.ArtifactStore;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 制品端点（{@code 04} §2.2 的端点 4–10 + §2.3 的端点 11）。
 *
 * <h2>⚠️⚠️ 没有「把制品标成 DELETED / EXPIRED」的入口</h2>
 * <ul>
 *   <li>删除只有 {@code DELETE}（它同时写审计，且响应里<b>明说字节还在</b>）；</li>
 *   <li><b>过期是派生值</b>，不是状态（{@code 02} §3.2）—— 没有「标过期」这回事；</li>
 *   <li>制品不可变：没有「改版本 / 改校验和」的入口，要改就发新版本（{@code 01} D205）。</li>
 * </ul>
 *
 * <h2>⚠️ 下载是 GET 且<b>不要</b> 428</h2>
 * <p>与 M19 的 {@code download-url} 同款：它是<b>读动作</b>，
 * 确认位放在「删除 / 清理」这类不可逆动作上（{@code 04} §一）。
 */
@Tag(name = "制品", description = "登记 / 查询 / 下载跳转 / 核对 / 清理")
@RestController
@RequestMapping("/api/v1/artifact/artifacts")
public class ArtifactController {

    private final ArtifactQueryService queryService;

    private final ArtifactCommandService commandService;

    /**
     * 构造。
     *
     * @param queryService   读服务
     * @param commandService 写服务
     */
    public ArtifactController(
            ArtifactQueryService queryService, ArtifactCommandService commandService) {
        this.queryService = queryService;
        this.commandService = commandService;
    }

    /**
     * 制品分页（端点 4）。
     *
     * @param repositoryId 仓库（可空）
     * @param kind         类型（可空）
     * @param status       状态（可空 → 只看 AVAILABLE）
     * @param expired      是否过期（可空 —— <b>服务端派生</b>）
     * @param sourceRunId  来源构建（可空）
     * @param q            版本号模糊匹配（可空）
     * @param page         页码
     * @param pageSize     每页条数（超上限 → 夹取）
     * @return 分页
     */
    @GetMapping
    @RequiresPermission("artifact:view")
    @Operation(summary = "制品列表（⚠️ expired 是派生条件，不是状态）")
    public Result<PageResult<ArtifactResponse>> list(
            @RequestParam(required = false) Long repositoryId,
            @RequestParam(required = false) String kind,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Boolean expired,
            @RequestParam(required = false) Long sourceRunId,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        ArtifactStore.ArtifactFilter filter = new ArtifactStore.ArtifactFilter(
                repositoryId,
                requireKind(kind),
                requireStatus(status),
                expired,
                sourceRunId,
                q);
        PageResult<ArtifactView> pageResult = queryService.pageArtifacts(
                TenantContext.requireId(), filter, page, pageSize, Instant.now());
        return Result.success(PageResult.of(
                pageResult.records().stream().map(ArtifactResponse::from).toList(),
                pageResult.page(),
                pageResult.pageSize(),
                pageResult.total()));
    }

    /**
     * 解析 {@code kind}：给了值但解析不出来 → 400。
     *
     * <p>⚠️ 为什么不「解析失败当没传」：那会让 {@code ?kind=OCL}（手误）
     * 静默返回<b>全部类型</b>，用户以为过滤生效了。
     *
     * @param raw 原始值（可空）
     * @return 枚举或 {@code null}（没传）
     */
    private static ArtifactKind requireKind(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        ArtifactKind parsed = ArtifactKind.parseOrNull(raw);
        if (parsed == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "kind 只能是 OCI 或 FILE，实际：" + raw);
        }
        return parsed;
    }

    /**
     * 解析 {@code status}：给了值但解析不出来 → 400。
     *
     * <p>⚠️⚠️ 这一条专门挡住 {@code status=EXPIRED}：过期是<b>派生值</b>，
     * 不是状态（{@code 02} §3.2）。若把它当「没传」处理，用户会得到
     * <b>全部制品</b>，并以为「过期的就是这些」—— 一个不报错的错误答案。
     *
     * @param raw 原始值（可空）
     * @return 枚举或 {@code null}（没传）
     */
    private static ArtifactStatus requireStatus(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        ArtifactStatus parsed = ArtifactStatus.parseOrNull(raw);
        if (parsed == null) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "status 只能是 AVAILABLE 或 DELETED；⚠️ 过期不是状态，请用 expired=true 过滤"
                            + "（实际：" + raw + "）");
        }
        return parsed;
    }

    /**
     * 登记制品（端点 5 —— 201，三段式的第三段）。
     *
     * @param request 请求
     * @return 制品
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequiresPermission("artifact:manage")
    @Operation(summary = "登记制品（⚠️ 高危：登记 = 让别人下载到「不是我们构建的东西」）")
    public Result<ArtifactResponse> register(@RequestBody RegisterArtifactRequest request) {
        return Result.success(ArtifactResponse.from(commandService.register(
                TenantContext.requireId(), request.toCommand(), Instant.now())));
    }

    /**
     * 制品详情（端点 6）。
     *
     * @param id 标识
     * @return 制品
     */
    @GetMapping("/{id}")
    @RequiresPermission("artifact:view")
    @Operation(summary = "制品详情（含存储键 / 坐标 / 校验和）")
    public Result<ArtifactResponse> detail(@PathVariable long id) {
        return Result.success(ArtifactResponse.from(
                queryService.detail(TenantContext.requireId(), id, Instant.now())));
    }

    /**
     * 删除制品（端点 7 —— 软删记录）。
     *
     * @param id        标识
     * @param confirmed 二次确认（缺 → 428）
     * @return 删除后的制品（`status=DELETED`）
     */
    @DeleteMapping("/{id}")
    @RequiresPermission("artifact:manage")
    @Operation(summary = "删除制品（⚠️ 高危：仅删登记记录，字节仍在对象存储里）")
    public Result<ArtifactResponse> delete(
            @PathVariable long id, @RequestParam(required = false) Boolean confirmed) {
        return Result.success(ArtifactResponse.from(
                commandService.delete(TenantContext.requireId(), id, confirmed, Instant.now())));
    }

    /**
     * 签发下载跳转（端点 8）。
     *
     * @param id 标识
     * @return 跳转信息
     */
    @GetMapping("/{id}/download")
    @RequiresPermission("artifact:download")
    @Operation(summary = "签发下载跳转（⚠️ 文件类返回 storageKey，字节走 M19）")
    public Result<DownloadResponse> download(@PathVariable long id) {
        return Result.success(DownloadResponse.from(
                queryService.download(TenantContext.requireId(), id, Instant.now())));
    }

    /**
     * 规范引用（端点 9）。
     *
     * @param id 标识
     * @return 引用
     */
    @GetMapping("/{id}/reference")
    @RequiresPermission("artifact:view")
    @Operation(summary = "规范 artifactRef（只读拼装，不是跨模块契约）")
    public Result<ReferenceResponse> reference(@PathVariable long id) {
        return Result.success(ReferenceResponse.from(
                queryService.reference(TenantContext.requireId(), id)));
    }

    /**
     * 重新核对字节是否还在（端点 10）。
     *
     * @param id 标识
     * @return 核对结果
     */
    @PostMapping("/{id}/verify")
    @RequiresPermission("artifact:view")
    @Operation(summary = "核对字节是否还在（⚠️ 不改状态，只回答事实）")
    public Result<VerifyResponse> verify(@PathVariable long id) {
        return Result.success(VerifyResponse.from(
                queryService.verify(TenantContext.requireId(), id, Instant.now())));
    }

    /**
     * 批量清理过期制品（端点 11 —— ⚠️ 不可逆）。
     *
     * @param repositoryId 仓库（可空 = 全部仓库）
     * @param confirmed    二次确认（缺 → 428）
     * @return 结果（成功 / 失败条数）
     */
    @PostMapping("/purge")
    @RequiresPermission("artifact:purge")
    @Operation(summary = "批量清理过期制品（⚠️ 不可逆；单次最多 200 条）")
    public Result<PurgeResponse> purge(
            @RequestParam(required = false) Long repositoryId,
            @RequestParam(required = false) Boolean confirmed) {
        return Result.success(PurgeResponse.from(commandService.purge(
                TenantContext.requireId(), repositoryId, confirmed, Instant.now())));
    }
}

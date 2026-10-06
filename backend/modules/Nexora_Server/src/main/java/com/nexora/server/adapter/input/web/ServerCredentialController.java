package com.nexora.server.adapter.input.web;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.server.adapter.input.web.dto.CreateServerCredentialRequest;
import com.nexora.server.adapter.input.web.dto.RotateServerCredentialRequest;
import com.nexora.server.adapter.input.web.dto.ServerCredentialResponse;
import com.nexora.server.application.ServerCredentialCommandService;
import com.nexora.server.application.ServerCredentialQueryService;
import com.nexora.server.application.command.CreateServerCredentialCommand;
import com.nexora.server.application.command.RetireServerCredentialCommand;
import com.nexora.server.application.command.RotateServerCredentialCommand;
import com.nexora.server.domain.model.CredentialType;
import com.nexora.server.domain.model.ServerCredential;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Locale;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 服务器凭据接口（{@code 04-api-contract.md} §1.2）。
 *
 * <h2>⚠️⚠️ 本控制器<u>没有</u>任何「读凭据内容」的端点</h2>
 * <p>没有 {@code GET /server-credentials/{id}}，也没有 {@code /secret} 子路径。
 *
 * <p>{@code 00-scope.md} §2.2 的判据：<strong>「不存在」比「置空」强</strong>。
 * 一个「返回空密钥」的端点<strong>将来可能被改成返回真密钥</strong>，
 * 而一个不存在的端点不会。这条在实现上有<strong>结构性保障</strong>：
 * {@link ServerCredentialResponse} 根本没有承载密钥的字段，
 * 因此「某条路径忘了脱敏」在<strong>类型层面不可能</strong>。
 *
 * <h2>⚠️ 列表端点返回 {@code referencedByCount}</h2>
 * <p>退役的前置条件是「无 {@code ACTIVE} 引用」。
 * 前端据此<strong>提前禁用</strong>退役按钮，而不是让用户点了才收到 409。
 */
@Tag(name = "服务器凭据", description = "SSH 凭据的登记、轮换与退役")
@RestController
@RequestMapping("/api/v1/server-credentials")
public class ServerCredentialController {

    private final ServerCredentialCommandService commandService;
    private final ServerCredentialQueryService queryService;

    /**
     * 构造控制器。
     *
     * @param commandService 凭据写用例
     * @param queryService   凭据读用例
     */
    public ServerCredentialController(
            ServerCredentialCommandService commandService,
            ServerCredentialQueryService queryService) {
        this.commandService = commandService;
        this.queryService = queryService;
    }

    /**
     * 凭据列表（<strong>只含元数据，不含密钥</strong>）。
     *
     * @return 凭据列表
     */
    @Operation(summary = "查询凭据列表（不含密钥）")
    @RequiresPermission("server:credential:view")
    @GetMapping
    public Result<List<ServerCredentialResponse>> list() {
        return Result.success(queryService.list().stream()
                .map(ServerCredentialResponse::from)
                .toList());
    }

    /**
     * 新建凭据。
     *
     * <p>⚠️ {@code plaintext} <strong>只进不出</strong>：请求里有，任何响应里都没有。
     *
     * @param request 请求体
     * @return 新凭据的元数据
     */
    @Operation(summary = "新建凭据")
    @RequiresPermission("server:credential:create")
    @PostMapping
    public Result<ServerCredentialResponse> create(
            @Valid @RequestBody CreateServerCredentialRequest request) {
        ServerCredential created = commandService.create(new CreateServerCredentialCommand(
                request.name(),
                credentialTypeOf(request.type()),
                request.plaintext(),
                request.publicKey()));
        return Result.success(viewOf(created));
    }

    /**
     * 轮换凭据（<strong>高危</strong>）。
     *
     * @param id      凭据标识
     * @param request 请求体
     * @return 轮换后的元数据（{@code rotationNo} 已 +1）
     */
    @Operation(summary = "轮换凭据")
    @RequiresPermission("server:credential:rotate")
    @PostMapping("/{id}/rotate")
    public Result<ServerCredentialResponse> rotate(
            @PathVariable long id, @Valid @RequestBody RotateServerCredentialRequest request) {
        ServerCredential rotated = commandService.rotate(new RotateServerCredentialCommand(
                id, request.version(), request.plaintext(), request.publicKey()));
        return Result.success(viewOf(rotated));
    }

    /**
     * 退役凭据（<strong>高危 + 不可逆 + 二次确认</strong>）。
     *
     * <p>⚠️ {@code version} 走 query 参数：部分客户端与代理会丢弃 {@code DELETE} 的 body，
     * 而这里是 {@code POST} —— 保留 query 形态是为了与其它确认类端点<strong>形状一致</strong>。
     *
     * @param id        凭据标识
     * @param version   乐观锁版本
     * @param confirmed 必须为 {@code true}
     * @return 退役后的元数据（状态为 {@code RETIRED}）
     */
    @Operation(summary = "退役凭据")
    @RequiresPermission("server:credential:retire")
    @PostMapping("/{id}/retire")
    public Result<ServerCredentialResponse> retire(
            @PathVariable long id,
            @RequestParam Long version,
            @RequestParam(required = false) Boolean confirmed) {
        ServerCredential retired = commandService.retire(
                new RetireServerCredentialCommand(id, version, confirmed));
        return Result.success(viewOf(retired));
    }

    /**
     * 解析凭据类型。
     *
     * @param type 类型名，可为 {@code null}
     * @return 类型
     * @throws com.nexora.core.common.exception.NexoraException 非法（400）
     */
    private static CredentialType credentialTypeOf(String type) {
        if (type == null || type.isBlank()) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "凭据类型不能为空");
        }
        try {
            return CredentialType.valueOf(type.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "凭据类型非法：" + type, ex);
        }
    }

    /**
     * 取某个凭据的读模型（从列表里筛 —— 凭据数量是小的配置集）。
     *
     * @param credential 凭据
     * @return 读模型
     */
    private ServerCredentialResponse viewOf(ServerCredential credential) {
        Long id = credential.id();
        return queryService.list().stream()
                .filter(view -> id != null && view.id() == id)
                .findFirst()
                .map(ServerCredentialResponse::from)
                .orElseThrow(() -> new IllegalStateException(
                        "凭据落库后查不到 —— 仓储的 insert 没有回填主键或未提交"));
    }
}

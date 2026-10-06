package com.nexora.server.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.server.adapter.input.web.dto.CommandExecutionResponse;
import com.nexora.server.adapter.input.web.dto.ConfirmHostKeyRequest;
import com.nexora.server.adapter.input.web.dto.ConnectionTestResponse;
import com.nexora.server.adapter.input.web.dto.ExecuteCommandRequest;
import com.nexora.server.adapter.input.web.dto.RestartAcceptedResponse;
import com.nexora.server.adapter.input.web.dto.RestartServerRequest;
import com.nexora.server.adapter.input.web.dto.ServerFileResponses;
import com.nexora.server.adapter.input.web.dto.TerminalTicketResponse;
import com.nexora.server.application.ServerConnectionService;
import com.nexora.server.application.ServerFileService;
import com.nexora.server.application.ServerTerminalService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 服务器连接类操作（连接测试 / 主机密钥 / 重启 / 命令 / 终端 / 文件）。
 *
 * <p>对应 {@code 04-api-contract.md} §1.1 端点 6、13、14 与 §1.4 的全部端点。
 *
 * <h2>⚠️ 拆出来的理由与 M09 相同：每个类都要留在 300 行门禁内</h2>
 * <p>更实际的理由是<strong>权限点不同</strong>：
 * 这里的每个端点是一个<strong>不同的能力</strong>
 * （{@code server:test} / {@code server:restart} / {@code server:command:execute}
 * / {@code server:terminal} / {@code server:file:read} / {@code server:file:write}），
 * 放在一起会让人以为它们是一组。
 *
 * <h2>⚠️ 重启返回 <u>202</u> 而不是 200</h2>
 * <p>它是<strong>异步</strong>的：机器不会立刻回来。返回 200 会让前端以为
 * 「已经重启完了」，于是它立刻去查状态、拿到「连不上」并把
 * <strong>正常现象</strong>显示成错误（契约 §2.8）。
 */
@Tag(name = "服务器操作", description = "连接测试、命令执行、终端与文件")
@RestController
@RequestMapping("/api/v1")
public class ServerOperationController {

    private final ServerConnectionService connectionService;
    private final ServerTerminalService terminalService;
    private final ServerFileService fileService;

    /**
     * 构造控制器。
     *
     * @param connectionService 连接与执行门面
     * @param terminalService   终端票据服务
     * @param fileService       文件管理服务
     */
    public ServerOperationController(
            ServerConnectionService connectionService,
            ServerTerminalService terminalService,
            ServerFileService fileService) {
        this.connectionService = connectionService;
        this.terminalService = terminalService;
        this.fileService = fileService;
    }

    /**
     * 连接测试（<strong>只读探测，不执行命令</strong>）。
     *
     * @param serverId 服务器标识
     * @return 测试结果
     */
    @Operation(summary = "测试服务器连接")
    @RequiresPermission("server:test")
    @PostMapping("/servers/{serverId}/connection-test")
    public Result<ConnectionTestResponse> testConnection(@PathVariable long serverId) {
        return Result.success(ConnectionTestResponse.from(connectionService.testConnection(serverId)));
    }

    /**
     * 确认主机密钥变更（<strong>安全决策</strong>）。
     *
     * @param serverId 服务器标识
     * @param request  请求体（**必须带用户核对过的指纹**）
     * @return 空结果
     */
    @Operation(summary = "确认主机密钥变更")
    @RequiresPermission("server:hostkey:confirm")
    @PostMapping("/servers/{serverId}/host-key/confirm")
    public Result<Void> confirmHostKey(
            @PathVariable long serverId, @Valid @RequestBody ConfirmHostKeyRequest request) {
        connectionService.confirmHostKeyChange(
                serverId, request.fingerprint(), request.reason(), request.confirmed());
        return Result.success();
    }

    /**
     * 重启服务器（<strong>202 Accepted</strong>）。
     *
     * @param serverId 服务器标识
     * @param request  请求体
     * @return 受理结果
     */
    @Operation(summary = "重启服务器")
    @RequiresPermission("server:restart")
    @PostMapping("/servers/{serverId}/restart")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public Result<RestartAcceptedResponse> restart(
            @PathVariable long serverId, @RequestBody(required = false) RestartServerRequest request) {
        RestartServerRequest effective = request == null
                ? new RestartServerRequest(null, null) : request;
        connectionService.restart(serverId, effective.graceful(), effective.confirmed());
        return Result.success(new RestartAcceptedResponse(true, serverId));
    }

    /**
     * 执行命令。
     *
     * @param serverId 服务器标识
     * @param request  请求体
     * @return 执行结果
     */
    @Operation(summary = "执行命令")
    @RequiresPermission("server:command:execute")
    @PostMapping("/servers/{serverId}/commands")
    public Result<CommandExecutionResponse> executeCommand(
            @PathVariable long serverId, @Valid @RequestBody ExecuteCommandRequest request) {
        return Result.success(CommandExecutionResponse.from(connectionService.executeCommand(
                serverId, request.command(), request.timeoutSeconds(),
                request.maxOutputBytes(), request.confirmed())));
    }

    /**
     * 签发终端一次性票据（<strong>60 秒、一次性</strong>）。
     *
     * @param serverId 服务器标识
     * @return 票据与过期时间
     */
    @Operation(summary = "签发终端票据")
    @RequiresPermission("server:terminal")
    @PostMapping("/servers/{serverId}/terminal-ticket")
    public Result<TerminalTicketResponse> issueTerminalTicket(@PathVariable long serverId) {
        return Result.success(TerminalTicketResponse.from(terminalService.issueTicket(serverId)));
    }

    /**
     * 列目录。
     *
     * @param serverId 服务器标识
     * @param path     目录路径
     * @return 条目列表
     */
    @Operation(summary = "列出服务器目录")
    @RequiresPermission("server:file:read")
    @GetMapping("/servers/{serverId}/files")
    public Result<List<ServerFileResponses.FileEntry>> listFiles(
            @PathVariable long serverId, @RequestParam String path) {
        return Result.success(fileService.listDirectory(serverId, path).stream()
                .map(ServerFileResponses.FileEntry::from)
                .toList());
    }

    /**
     * 读文件（<strong>限文本预览</strong>）。
     *
     * @param serverId 服务器标识
     * @param path     文件路径
     * @return 预览内容
     */
    @Operation(summary = "预览服务器文件")
    @RequiresPermission("server:file:read")
    @GetMapping("/servers/{serverId}/files/content")
    public Result<ServerFileResponses.FileContent> readFile(
            @PathVariable long serverId, @RequestParam String path) {
        return Result.success(
                ServerFileResponses.FileContent.from(fileService.readFile(serverId, path)));
    }

    /**
     * 上传文件（<strong>限白名单目录</strong>）。
     *
     * <p>⚠️ <strong>本端点之外没有删除 / 移动 / 改权限</strong>
     * （{@code 00-scope.md} D8）：那些操作<strong>绕过命令审计</strong>。
     * 要删文件请走<strong>命令执行</strong>。
     *
     * @param serverId 服务器标识
     * @param path     目标路径
     * @param file     文件内容
     * @return 上传结果
     * @throws IOException 读取上传流失败
     */
    @Operation(summary = "上传文件到服务器")
    @RequiresPermission("server:file:write")
    @PostMapping("/servers/{serverId}/files/upload")
    public Result<ServerFileResponses.UploadResult> uploadFile(
            @PathVariable long serverId,
            @RequestParam String path,
            @RequestParam("file") MultipartFile file) throws IOException {
        long written;
        try (InputStream in = file.getInputStream()) {
            written = fileService.uploadFile(serverId, path, in, file.getSize());
        }
        return Result.success(new ServerFileResponses.UploadResult(path, written));
    }
}

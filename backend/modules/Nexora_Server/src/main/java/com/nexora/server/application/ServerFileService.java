package com.nexora.server.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.server.adapter.output.transport.ServerTransport;
import com.nexora.server.adapter.output.transport.SftpSession;
import com.nexora.server.domain.ServerErrorCode;
import com.nexora.server.domain.model.Server;
import com.nexora.server.domain.model.ServerFilePath;
import com.nexora.server.domain.service.ServerFilePathPolicy;
import com.nexora.server.infrastructure.ServerFileProperties;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 文件管理服务（{@code 00-scope.md} D8）。
 *
 * <h2>⚠️⚠️ 只有「读 + 上传」，<u>没有</u>删除 / 移动 / 改权限</h2>
 * <p>这不是「还没做」，而是<strong>刻意不做</strong>：
 * 那些操作<strong>绕过命令审计</strong>，且后果不可逆。
 * 要删文件请走<strong>命令执行</strong>（那样有 {@code CommandPolicy} 与审计）。
 *
 * <p>⚠️ 这条约束在<strong>接口的形状</strong>上被强制 ——
 * {@link SftpSession} 根本没有删除方法，
 * 因此「某条路径忘了做审计」在<strong>类型层面不可能</strong>
 * （与「{@code ServerCredentialView} 没有密钥字段」同一形态）。
 *
 * <h2>⚠️ 上传是「与命令执行同级」的写操作</h2>
 * <p>因此它：① 过目录白名单（{@link ServerFilePathPolicy}）；
 * ② 写审计（含目标路径与字节数）；③ 需要独立的权限点 {@code server:file:write}。
 */
@Component("serverFileService")
public class ServerFileService {

    /** 审计动作：上传文件。 */
    private static final String ACTION_UPLOAD = "server.file.upload";

    /** 判定二进制时扫描的最大字节数。 */
    private static final int BINARY_SNIFF_BYTES = 8192;

    private final ServerAccessGuard guard;
    private final ServerWriteSupport writeSupport;
    private final ServerConnectionFactory connectionFactory;
    private final ServerTransport transport;
    private final ServerFileProperties properties;

    /**
     * 构造。
     *
     * @param guard             访问守卫
     * @param writeSupport      写操作载体
     * @param connectionFactory 连接参数装配
     * @param transport         传输端口
     * @param properties        文件配置（白名单 / 上限）
     */
    public ServerFileService(
            ServerAccessGuard guard,
            ServerWriteSupport writeSupport,
            ServerConnectionFactory connectionFactory,
            ServerTransport transport,
            ServerFileProperties properties) {
        this.guard = guard;
        this.writeSupport = writeSupport;
        this.connectionFactory = connectionFactory;
        this.transport = transport;
        this.properties = properties;
    }

    /**
     * 列目录。
     *
     * @param serverId 服务器标识
     * @param path     目录路径
     * @return 条目列表
     */
    public List<FileEntryView> listDirectory(long serverId, String path) {
        Server server = requireConnectable(serverId);
        ServerFilePath target = new ServerFilePath(path);
        // ⚠️ **不捕获异常** —— SshSftpSession 已经把 IO 失败包装成 NexoraException
        //    （含 SERVER_FILE_NOT_FOUND / SERVER_UNREACHABLE），
        //    在这里再捕一层只会把「文件不存在」压成「不可达」
        try (SftpSession sftp = transport.openSftp(connectionFactory.forServer(server))) {
            return sftp.list(target.value()).stream()
                    .map(entry -> new FileEntryView(
                            entry.name(), entry.directory(), entry.sizeBytes(),
                            entry.modifiedAt(), entry.permissions()))
                    .toList();
        }
    }

    /**
     * 读文件（<strong>限文本预览</strong>）。
     *
     * @param serverId 服务器标识
     * @param path     文件路径
     * @return 预览内容
     */
    public FileContentView readFile(long serverId, String path) {
        Server server = requireConnectable(serverId);
        ServerFilePath target = new ServerFilePath(path);
        int limit = Math.max(1, properties.getMaxPreviewBytes());
        byte[] bytes;
        try (SftpSession sftp = transport.openSftp(connectionFactory.forServer(server))) {
            bytes = sftp.read(target.value(), limit);
        }
        boolean binary = isBinary(bytes);
        return new FileContentView(
                target.value(),
                bytes.length,
                binary ? "" : new String(bytes, StandardCharsets.UTF_8),
                binary,
                bytes.length >= limit);
    }

    /**
     * 上传文件（<strong>限白名单目录</strong>）。
     *
     * @param serverId 服务器标识
     * @param path     目标路径
     * @param content  内容流（<strong>调用方负责关闭</strong>）
     * @param sizeBytes 字节数
     * @return 实际写入的字节数
     */
    public long uploadFile(long serverId, String path, InputStream content, long sizeBytes) {
        Server server = requireConnectable(serverId);
        ServerFilePath target = new ServerFilePath(path);
        // ⚠️ 白名单校验在形状校验之后 —— 顺序反了会让 /tmp/../etc/x 通过
        ServerFilePathPolicy.requireUploadable(target, properties.getUploadAllowedPrefixes());
        int max = Math.max(1, properties.getMaxUploadBytes());
        if (sizeBytes > max) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_FILE_PATH_INVALID,
                    "上传文件超过上限（" + max + " 字节），实际：" + sizeBytes);
        }
        try (SftpSession sftp = transport.openSftp(connectionFactory.forServer(server))) {
            sftp.upload(target.value(), content, sizeBytes);
        }
        // ⚠️ 审计里只有「路径 + 字节数」，**不含文件内容**（D9）
        writeSupport.audit(server.id(), ACTION_UPLOAD, true,
                "上传到 " + target.value() + "，共 " + sizeBytes + " 字节");
        return sizeBytes;
    }

    /**
     * 取服务器并校验可连接（<strong>未配凭据时提前拒绝</strong>）。
     *
     * @param serverId 服务器标识
     * @return 服务器
     */
    private Server requireConnectable(long serverId) {
        Server server = guard.requireServer(serverId);
        guard.requireCredentialConfigured(server);
        return server;
    }

    /**
     * 判断字节流是否是二进制。
     *
     * <p>用「前 8 KiB 内是否含 {@code NUL}」这个经典启发式 ——
     * 文本文件（含 UTF-8 中文）不会有 {@code NUL}。
     *
     * @param bytes 字节
     * @return {@code true} 表示二进制
     */
    private static boolean isBinary(byte[] bytes) {
        int limit = Math.min(bytes.length, BINARY_SNIFF_BYTES);
        for (int i = 0; i < limit; i++) {
            if (bytes[i] == 0) {
                return true;
            }
        }
        return false;
    }
}

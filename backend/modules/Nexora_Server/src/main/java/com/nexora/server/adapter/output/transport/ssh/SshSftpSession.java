package com.nexora.server.adapter.output.transport.ssh;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.server.adapter.output.transport.SftpSession;
import com.nexora.server.domain.ServerErrorCode;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.sftp.client.SftpClient;
import org.apache.sshd.sftp.client.SftpClientFactory;

/**
 * {@link SftpSession} 的 SSH 实现。
 *
 * <h2>⚠️ 只有读 + 上传，<u>没有</u>删除 / 移动 / 改权限</h2>
 * <p>见 {@link SftpSession} 的说明：那些操作<strong>绕过命令审计</strong>。
 * <p>本类<strong>不提供</strong>那些方法 —— 即使底层 {@code SftpClient} 有。
 * <p>这与「用接口的形状强制约束」同源：**没有方法就无法调用**。
 */
public class SshSftpSession implements SftpSession {

    private final ClientSession session;
    private final SftpClient sftp;

    /**
     * 构造。
     *
     * @param session SSH 会话（**本类负责关闭它**）
     * @param sftp    SFTP 客户端
     */
    private SshSftpSession(ClientSession session, SftpClient sftp) {
        this.session = session;
        this.sftp = sftp;
    }

    /**
     * 打开一个 SFTP 会话。
     *
     * @param session 已认证的 SSH 会话
     * @return 会话
     * @throws IOException 打开失败
     */
    public static SshSftpSession open(ClientSession session) throws IOException {
        return new SshSftpSession(session, SftpClientFactory.instance().createSftpClient(session));
    }

    @Override
    public List<FileEntry> list(String path) {
        List<FileEntry> entries = new ArrayList<>();
        try {
            for (SftpClient.DirEntry entry : sftp.readDir(path)) {
                SftpClient.Attributes attributes = entry.getAttributes();
                entries.add(new FileEntry(
                        entry.getFilename(),
                        attributes.isDirectory(),
                        attributes.getSize(),
                        // ⚠️ getModifyTime() 返回 FileTime，不是 epoch 秒
                        attributes.getModifyTime() == null
                                ? null
                                : attributes.getModifyTime().toInstant(),
                        formatPermissions(attributes.getPermissions())));
            }
        } catch (IOException ex) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_FILE_NOT_FOUND, "列目录失败：" + path, ex);
        }
        return entries;
    }

    @Override
    public byte[] read(String path, int maxBytes) {
        try (InputStream in = sftp.read(path)) {
            // ⚠️ 用 readNBytes 而不是 readAllBytes —— 后者会把一个大日志整个读进内存
            return in.readNBytes(maxBytes);
        } catch (IOException ex) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_FILE_NOT_FOUND, "读文件失败：" + path, ex);
        }
    }

    @Override
    public void upload(String path, InputStream content, long sizeBytes) {
        try (OutputStream out = sftp.write(path)) {
            content.transferTo(out);
        } catch (IOException ex) {
            // ⚠️ 错误信息**只给文件名**，不给完整路径 ——
            //    路径可能含内部目录结构（§57 的「不写普通日志」精神）
            throw new NexoraException(
                    ServerErrorCode.SERVER_FILE_PATH_FORBIDDEN,
                    "上传失败：" + Paths.get(path).getFileName(), ex);
        }
    }

    @Override
    public void close() {
        // ⚠️ 先关 SFTP 再关 SSH 会话 —— 反过来会让 SFTP 通道悬空
        try {
            sftp.close();
        } catch (IOException ignored) {
            // 关闭失败无需上报：会话即将整体关闭
        }
        try {
            session.close();
        } catch (IOException ignored) {
            // 同上
        }
    }

    /**
     * 把权限位格式化成 {@code -rwxr-xr-x} 这样的串。
     *
     * <p>⚠️ {@code getPermissions()} 返回的是 {@code int}（含文件类型位），
     * 而**不是**一个对象 —— 因此不能判 {@code null}。
     *
     * @param permissions 权限位
     * @return 形如 {@code -rwxr-xr-x} 的串
     */
    private static String formatPermissions(int permissions) {
        StringBuilder builder = new StringBuilder();
        builder.append((permissions & 0040000) != 0 ? 'd' : '-');
        char[] bits = {'r', 'w', 'x'};
        for (int shift = 6; shift >= 0; shift -= 3) {
            int chunk = (permissions >> shift) & 7;
            for (int bit = 0; bit < 3; bit++) {
                builder.append((chunk & (4 >> bit)) != 0 ? bits[bit] : '-');
            }
        }
        return builder.toString();
    }
}

package com.nexora.server.adapter.output.transport;

import java.io.InputStream;
import java.time.Instant;
import java.util.List;

/**
 * 一个 SFTP 会话（文件管理用）。
 *
 * <h2>⚠️ 只提供「读 + 上传」，<u>不提供</u>删除 / 移动 / 改权限</h2>
 * <p>{@code 00-scope.md} D8：那些操作<strong>绕过命令审计</strong>。
 * <p>要删文件请走<strong>命令执行</strong>（那样有 {@code CommandPolicy} 与审计）。
 *
 * <p>⚠️ <strong>用接口的形状强制这一点</strong>：没有方法就无法调用 ——
 * 比在 Javadoc 里写「请不要删除」可靠（与 M09 的「仓储不提供 delete」同一形态）。
 *
 * <h2>⚠️ 它 <u>extends</u> {@link AutoCloseable}</h2>
 * <p>一个持有 SSH 通道的对象<strong>必须</strong>能在 {@code try-with-resources} 里用。
 * 否则调用方只能写 {@code try/finally} ——
 * 而「漏写 finally」的表现是<strong>通道泄漏</strong>，
 * 只在长时间运行后才表现为「连不上、报 Too many channels」。
 * <p>本接口原先<strong>没有</strong>继承它（只有个 {@code close()} 方法），
 * 编码阶段用 {@code try-with-resources} 时被编译器拦住才发现 ——
 * <strong>让类型来强制释放，而不是让每个调用方记得释放</strong>。
 */
public interface SftpSession extends AutoCloseable {

    /**
     * 列目录。
     *
     * @param path 目录路径
     * @return 条目列表
     */
    List<FileEntry> list(String path);

    /**
     * 读文件（**限文本预览**）。
     *
     * @param path      文件路径
     * @param maxBytes  最多读多少字节（**防止把一个大日志读进内存**）
     * @return 内容
     */
    byte[] read(String path, int maxBytes);

    /**
     * 上传文件。
     *
     * @param path        目标路径（**必须通过白名单校验**，由调用方保证）
     * @param content     内容
     * @param sizeBytes   字节数
     */
    void upload(String path, InputStream content, long sizeBytes);

    /**
     * 关闭会话。
     */
    void close();

    /**
     * 目录条目。
     *
     * @param name        名称
     * @param directory   是否目录
     * @param sizeBytes   字节数（目录为 {@code 0}）
     * @param modifiedAt  修改时间
     * @param permissions 权限串（如 {@code -rw-r--r--}）
     */
    record FileEntry(
            String name,
            boolean directory,
            long sizeBytes,
            Instant modifiedAt,
            String permissions) {
    }
}

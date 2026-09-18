package com.nexora.audit.domain.service;

import com.nexora.audit.domain.AuditErrorCode;
import com.nexora.audit.domain.model.ArchivePartitionName;
import com.nexora.core.common.exception.NexoraException;
import java.net.URI;
import java.nio.file.FileSystemNotFoundException;
import java.nio.file.Path;

/**
 * 归档目标路径策略。
 *
 * <p><strong>本类存在的唯一理由是安全</strong>：{@code targetUri} 由调用方给出
 * （这是有意的决策——归档目标是部署环境相关的，硬编码会让「测试环境归档到生产目录」
 * 变成可能），因此服务端<strong>必须</strong>校验它落在配置的归档根目录之内。
 * 没有这道校验，{@code POST /archive-batches} 就是一个
 * <strong>任意文件写入漏洞</strong>：调用方可以把审计导到任意路径。
 *
 * <p><strong>校验放在领域服务而不是适配器里</strong>：
 * <ul>
 *   <li>「归档目标必须在允许的根目录内」是一条<strong>业务规则</strong>，
 *       不是某个存储实现的细节——将来换成对象存储，「必须在允许的桶前缀内」是同一条规则；</li>
 *   <li>它有两个调用点：应用服务在<strong>建批次之前</strong>先校验（给出 400，
 *       而不是先建一条必然 FAILED 的批次再报错），适配器在<strong>真正写文件之前</strong>
 *       再校验一次（纵深防御）。两处必须用同一套规则，否则会出现
 *       「预检通过、实际写出根目录」的错位。</li>
 * </ul>
 *
 * <p><strong>已知局限：本类不防符号链接</strong>。{@code normalize()} + {@code startsWith()}
 * 是纯字面路径比较，若归档根目录内存在指向外部的符号链接，写文件仍会落到外部。
 * 这依赖运维不在归档目录里放符号链接（该目录应由本模块独占）。
 * 用 {@code toRealPath()} 可以堵住，但那要求路径<strong>已经存在</strong>，
 * 而归档目标目录恰恰是首次归档时才创建的——两者不能同时满足。
 */
public final class ArchiveTargetPolicy {

    /** 归档文件扩展名。 */
    private static final String FILE_SUFFIX = ".csv";

    private final Path archiveRoot;

    /**
     * 构造策略。
     *
     * @param archiveRoot 归档根目录（可为相对路径，按进程工作目录解析）
     * @throws NexoraException 根目录为空
     */
    public ArchiveTargetPolicy(String archiveRoot) {
        if (archiveRoot == null || archiveRoot.isBlank()) {
            throw new NexoraException(
                    AuditErrorCode.AUDIT_ARCHIVE_TARGET_INVALID, "归档根目录未配置");
        }
        this.archiveRoot = Path.of(archiveRoot).toAbsolutePath().normalize();
    }

    /**
     * 解析并校验归档目标目录。
     *
     * <p>接受 {@code file:///abs/path}、{@code file://abs/path} 与裸路径三种写法。
     * 相对路径<strong>按进程工作目录</strong>解析后仍要落在归档根目录内，
     * 因此相对路径基本都会被拒——这是有意的：相对路径的含义随启动目录变化，
     * 而归档目标一旦写错，数据就落到了无人看管的位置。
     *
     * @param targetUri 目标目录
     * @return 规范化后的绝对路径
     * @throws NexoraException 形态非法或落在归档根目录之外
     */
    public Path resolveDirectory(String targetUri) {
        if (targetUri == null || targetUri.isBlank()) {
            throw new NexoraException(
                    AuditErrorCode.AUDIT_ARCHIVE_TARGET_INVALID, "归档目标不能为空");
        }
        Path candidate = toPath(targetUri);
        Path directory = candidate.toAbsolutePath().normalize();
        requireInsideRoot(directory);
        return directory;
    }

    /**
     * 解析并校验归档文件的完整路径。
     *
     * <p>文件名由分区名派生（{@code <目录>/<分区名>.csv}），不接受调用方指定文件名——
     * 「目标目录」是环境信息，「文件名」是数据身份，后者不该由请求方决定。
     * 分区名已由 {@link ArchivePartitionName} 的严格正则卡死，
     * 这里再校验一次包含关系，是为了让「文件路径在根目录内」这个不变式
     * 在本方法内<strong>自证</strong>，而不依赖调用方记得先调 {@link #resolveDirectory}。
     *
     * @param partitionName 分区名
     * @param targetUri     目标目录
     * @return 规范化后的绝对文件路径
     * @throws NexoraException 形态非法或落在归档根目录之外
     */
    public Path resolveFile(ArchivePartitionName partitionName, String targetUri) {
        Path directory = resolveDirectory(targetUri);
        Path file = directory.resolve(partitionName.value() + FILE_SUFFIX).normalize();
        requireInsideRoot(file);
        return file;
    }

    /**
     * 归档根目录（规范化后的绝对路径）。
     *
     * @return 根目录
     */
    public Path archiveRoot() {
        return archiveRoot;
    }

    private void requireInsideRoot(Path path) {
        if (!path.startsWith(archiveRoot)) {
            throw new NexoraException(
                    AuditErrorCode.AUDIT_ARCHIVE_TARGET_INVALID,
                    "归档目标必须落在归档根目录 " + archiveRoot + " 之内，实际：" + path);
        }
    }

    private static Path toPath(String raw) {
        String trimmed = raw.trim();
        if (!trimmed.startsWith("file:")) {
            return Path.of(trimmed);
        }
        try {
            return Path.of(URI.create(trimmed));
        } catch (IllegalArgumentException | FileSystemNotFoundException e) {
            // 刻意只捕获这两个具体类型（Checkstyle 禁 catch Exception/RuntimeException）：
            // 它们覆盖「URI 语法错」「不是 file scheme」「路径不绝对」这几种实际会遇到的输入
            throw new NexoraException(
                    AuditErrorCode.AUDIT_ARCHIVE_TARGET_INVALID,
                    "归档目标 URI 非法：" + raw, e);
        }
    }
}

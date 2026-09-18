package com.nexora.audit.domain.repository;

import com.nexora.audit.domain.model.ArchiveChecksum;
import com.nexora.audit.domain.model.ArchivePartitionName;

/**
 * 归档存储端口（导出文件 + 分区 DDL）。
 *
 * <p>把「写文件」与「改分区结构」这两件 I/O 事挡在领域之外：
 * 领域只关心「哪些分区可归档、状态怎么推进」，不关心文件写在哪、用什么格式。
 *
 * <p><strong>分区名是动态 SQL 标识符</strong>（{@code DETACH PARTITION} 不能参数化），
 * 因此本端口的实现必须只用 {@link ArchivePartitionName} 拼标识符——
 * 那个值对象在构造时已用严格正则卡死形态，这是防注入的唯一有效防线。
 *
 * <p><strong>{@code targetUri} 是目录而不是文件名</strong>：调用方给出的是
 * 「归档到哪个目录」（部署环境相关，不该硬编码在服务端），文件名由分区名派生
 * （{@code <targetUri>/<partitionName>.csv}）。这样同一个目录可以承载多个分区的归档，
 * 也让「目标」与「被归档对象」在 URI 层面天然一一对应。
 */
public interface AuditArchiveStore {

    /**
     * 归档文件信息。
     *
     * @param uri      文件位置（含文件名）
     * @param rowCount 行数
     * @param checksum SHA-256
     */
    record ArchiveFile(String uri, long rowCount, ArchiveChecksum checksum) {
    }

    /**
     * 该分区是否存在于数据库中。
     *
     * <p>归档服务用它区分「分区名格式合法但分区不存在」（404）与其它失败，
     * 而不是靠捕获数据库异常来猜——异常类型与错误码在不同 PostgreSQL 版本上会变。
     *
     * @param partitionName 分区名
     * @return 存在返回 {@code true}
     */
    boolean partitionExists(ArchivePartitionName partitionName);

    /**
     * 把一个分区的数据导出到目标目录下的 {@code <partitionName>.csv}，并返回行数与校验和。
     *
     * <p>导出<strong>不修改</strong>任何数据：它只是把分区内容复制出去。
     * 真正的删除发生在 {@link #detach} 与 {@link #drop}。
     *
     * @param partitionName 分区名（同时决定文件名）
     * @param targetUri     目标目录
     * @return 导出文件信息
     */
    ArchiveFile exportPartition(ArchivePartitionName partitionName, String targetUri);

    /**
     * 重新读取导出文件并重算行数与校验和（用于「先校验再删」的校验步骤）。
     *
     * <p><strong>它不比对</strong>，只报告文件的实际形态；比对由应用层做——
     * 因为「比对」是流程规则（不匹配就不许 detach），而「读文件」是 I/O。
     *
     * @param partitionName 分区名（决定文件名）
     * @param targetUri     目标目录
     * @return 实际的文件信息
     */
    ArchiveFile verifyFile(ArchivePartitionName partitionName, String targetUri);

    /**
     * 把分区从主表分离（数据仍在，可回滚窗口内可 {@code ATTACH} 回来）。
     *
     * @param partitionName 分区名
     */
    void detach(ArchivePartitionName partitionName);

    /**
     * 删除已分离的分区表（<strong>不可逆</strong>）。
     *
     * @param partitionName 分区名
     */
    void drop(ArchivePartitionName partitionName);
}

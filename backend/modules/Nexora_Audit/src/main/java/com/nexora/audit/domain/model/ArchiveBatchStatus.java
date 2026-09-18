package com.nexora.audit.domain.model;

/**
 * 归档批次状态。
 *
 * <pre>
 * PENDING ──► EXPORTED ──► VERIFIED ──► DETACHED ──► PURGED
 *    │            │            │            │
 *    └────────────┴────────────┴────────────┴──► FAILED
 * </pre>
 *
 * <p><strong>「先校验再删」由状态机强制，而不是靠操作顺序的约定</strong>——
 * 校验和比对是发现「导出文件损坏」的唯一手段，跳过它等于把数据删了却不知道备份能不能用。
 */
public enum ArchiveBatchStatus {

    /** 批次已创建，未导出。 */
    PENDING,

    /** 已导出到目标路径（含行数与校验和），<strong>未校验</strong>。 */
    EXPORTED,

    /** 校验和与行数一致，允许 detach。 */
    VERIFIED,

    /** 分区已从主表分离，数据仍在（可回滚窗口）。 */
    DETACHED,

    /** 分区表已 drop，<strong>终态</strong>。 */
    PURGED,

    /** 任一步失败，<strong>终态</strong>，保留失败原因。 */
    FAILED;

    /**
     * 是否为终态（不可再推进）。
     *
     * @return 终态返回 {@code true}
     */
    public boolean terminal() {
        return this == PURGED || this == FAILED;
    }
}

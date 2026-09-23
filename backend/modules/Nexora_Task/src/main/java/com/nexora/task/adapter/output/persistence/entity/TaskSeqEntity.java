package com.nexora.task.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 任务编码序号实体，对应 {@code project.task_seq}（{@code V800__task_core_tables.sql}）。
 *
 * <p><strong>主键是 {@code tenant_id}（业务主键，不是自增 id）</strong>：
 * 每个租户一行计数行。因此本实体<strong>不用</strong> {@code @Id(keyType = KeyType.Auto)}
 * ——{@code tenant_id} 由调用方显式给出，且 {@code ON CONFLICT (tenant_id)} 依赖它。
 * 这也意味着本实体<strong>不通过 {@code BaseMapper.insert} 写入</strong>：
 * 序号分配走 {@code TaskSeqMapper.nextSeq} 上那一条手写 upsert。
 *
 * <p><strong>为什么要这个表而不是 PostgreSQL 的 {@code CREATE SEQUENCE}</strong>
 * （{@code V800} 的注释已详述）：{@code SEQUENCE} 不受事务回滚影响 → 编码跳号，
 * 而编码是给人看的（{@code TASK000042} 之后直接 {@code TASK000044} 会让人问
 * 「43 去哪了」）；且每个租户一个序列需要在「创建租户」时动态执行 DDL。
 */
@Table(value = "task_seq", schema = "project")
public class TaskSeqEntity {

    /** 租户标识（业务主键）。 */
    @Id
    private Long tenantId;

    /** 下一个待分配的序号（从 1 开始）。 */
    private Long nextSeq;

    private Instant updatedAt;

    public Long getTenantId() {
        return tenantId;
    }

    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    public Long getNextSeq() {
        return nextSeq;
    }

    public void setNextSeq(Long nextSeq) {
        this.nextSeq = nextSeq;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}

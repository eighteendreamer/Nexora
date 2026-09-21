package com.nexora.requirement.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 需求编码序号持久化实体，对应 {@code project.requirement_seq}。
 *
 * <p><strong>为什么不用 PostgreSQL 的 {@code CREATE SEQUENCE}</strong>：需要为每个租户
 * 建一个序列，而租户是运行期数据（新租户随时创建）→ 要在「创建租户」时动态执行 DDL，
 * 无法被 Flyway 管理，且失败会留下孤儿序列。
 *
 * <p><strong>为什么不用「查最大值 + 1」</strong>：并发下会重复（两个请求同时读到
 * {@code REQ000042}），第二个请求会撞上 {@code uk_requirement_code}——用户看到的是
 * 「编码冲突」这种与真实原因（编号生成）看不出关系的错误。
 *
 * <p><strong>本实体不承载领域聚合</strong>，它只是计数行。真正的原子自增由
 * {@code RequirementSeqMapper} 上的 {@code INSERT ... ON CONFLICT DO UPDATE ... RETURNING}
 * 完成（决策 D48），实体本身只用于让表结构在代码里可见、并让
 * {@code BaseMapper} 的默认方法有类型可依。
 *
 * <p><strong>{@code tenantId} 是主键但不是自增列</strong>：这里刻意不加
 * {@code keyType = KeyType.Auto}——{@code Auto} 会让 MyBatis-Flex 在 INSERT 时
 * 排除该列并期望数据库生成它，而本列的值由调用方给出。
 */
@Table(value = "requirement_seq", schema = "project")
public class RequirementSeqEntity {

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

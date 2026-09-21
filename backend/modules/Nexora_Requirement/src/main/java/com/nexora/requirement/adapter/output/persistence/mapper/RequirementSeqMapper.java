package com.nexora.requirement.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.requirement.adapter.output.persistence.entity.RequirementSeqEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 需求编码序号 Mapper。
 *
 * <p><strong>为什么需要一条手写 SQL</strong>：{@code BaseMapper} 只能表达
 * 「先查后改」，而序号分配必须在<strong>一条语句</strong>里完成原子自增
 * （决策 D48）。{@code INSERT ... ON CONFLICT DO UPDATE ... RETURNING} 是
 * PostgreSQL 的原子 upsert：行级锁 + 返回更新后的值，并发调用不可能拿到同一个序号。
 *
 * <p><strong>为什么用 {@code @Select} 执行一条 INSERT</strong>：PostgreSQL 的
 * {@code INSERT ... RETURNING} 会返回结果集，MyBatis 的 {@code @Select} 走的正是
 * {@code executeQuery()}——语义与实现一致，且能拿到返回值。用 {@code @Insert}
 * 则拿不到 {@code RETURNING} 的结果。
 *
 * <p><strong>与事务同生共死</strong>：本语句在当前事务内执行，事务回滚时
 * {@code next_seq} 的更新一并回滚，因此编码<strong>不跳号</strong>——
 * 这正是放弃 PostgreSQL {@code SEQUENCE} 的原因（它不受事务回滚影响）。
 *
 * <p>{@code ON CONFLICT (tenant_id)} 的首次调用会走 {@code INSERT} 分支
 * （{@code next_seq = 1}），之后每次都走 {@code DO UPDATE} 分支。
 */
@Mapper
public interface RequirementSeqMapper extends BaseMapper<RequirementSeqEntity> {

    /**
     * 取下一个需求编码序号（租户内原子自增，从 1 开始）。
     *
     * @param tenantId 租户标识
     * @return 序号；首次调用返回 1
     */
    @Select("INSERT INTO project.requirement_seq (tenant_id, next_seq, updated_at)"
            + " VALUES (#{tenantId}, 1, now())"
            + " ON CONFLICT (tenant_id) DO UPDATE"
            + " SET next_seq = project.requirement_seq.next_seq + 1, updated_at = now()"
            + " RETURNING next_seq")
    long nextSeq(@Param("tenantId") long tenantId);
}

package com.nexora.testcase.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.testcase.adapter.output.persistence.entity.TestCaseSeqEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 用例编码序号 Mapper。
 *
 * <p><strong>为什么需要一条手写 SQL</strong>：{@code BaseMapper} 只能表达
 * 「先查后改」，而序号分配必须在<strong>一条语句</strong>里完成原子自增。
 * {@code INSERT ... ON CONFLICT DO UPDATE ... RETURNING} 是 PostgreSQL 的原子
 * upsert：行级锁 + 返回更新后的值，并发调用不可能拿到同一个序号。
 *
 * <p><strong>为什么用 {@code @Select} 执行一条 INSERT</strong>：PostgreSQL 的
 * {@code INSERT ... RETURNING} 会返回结果集，MyBatis 的 {@code @Select} 走的正是
 * {@code executeQuery()}——语义与实现一致，且能拿到返回值。用 {@code @Insert}
 * 则拿不到 {@code RETURNING} 的结果。
 *
 * <p><strong>★ 为什么必须加 {@code flushCache = TRUE}</strong>：{@code @Select}
 * 在 MyBatis 里是<strong>可缓存语句</strong>（默认 {@code localCacheScope = SESSION}），
 * 而 CacheKey 只由「语句 id + SQL + 参数」决定。于是<strong>同一事务内</strong>
 * 用同一个 {@code tenantId} 调用两次，第二次会命中本地缓存、拿到<strong>同一个序号</strong>
 * ——表现为「一次请求里创建两条用例时编码重复」，然后撞上 {@code uk_test_case_code}
 * 报「唯一键冲突」，而错误现场与真正的原因（缓存）相距很远。
 * {@code flushCache = TRUE} 让每次调用先清空本地缓存再执行，因此结果永远来自数据库。
 *
 * <p><strong>与事务同生共死</strong>：本语句在当前事务内执行，事务回滚时
 * {@code next_seq} 的更新一并回滚，因此编码<strong>不跳号</strong>——
 * 这正是放弃 PostgreSQL {@code SEQUENCE} 的原因（它不受事务回滚影响）。
 *
 * <p>{@code ON CONFLICT (tenant_id)} 的首次调用会走 {@code INSERT} 分支
 * （{@code next_seq = 1}），之后每次都走 {@code DO UPDATE} 分支。
 *
 * <p>⚠️ <strong>本表在 {@code V901}（与 {@code test_case} 同脚本）</strong>，
 * 不是单独一个迁移——编码的「唯一性」与「连续性」是同一条规则的两半。
 */
@Mapper
public interface TestCaseSeqMapper extends BaseMapper<TestCaseSeqEntity> {

    /**
     * 取下一个用例编码序号（租户内原子自增，从 1 开始）。
     *
     * @param tenantId 租户标识
     * @return 序号；首次调用返回 1
     */
    @Options(flushCache = Options.FlushCachePolicy.TRUE)
    @Select("INSERT INTO project.testcase_seq (tenant_id, next_seq, updated_at)"
            + " VALUES (#{tenantId}, 1, now())"
            + " ON CONFLICT (tenant_id) DO UPDATE"
            + " SET next_seq = project.testcase_seq.next_seq + 1, updated_at = now()"
            + " RETURNING next_seq")
    long nextSeq(@Param("tenantId") long tenantId);
}

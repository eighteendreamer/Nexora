package com.nexora.testcase.adapter.output.persistence;

import com.nexora.testcase.adapter.output.persistence.mapper.TestCaseSeqMapper;
import com.nexora.testcase.domain.repository.TestCaseSequencePort;
import org.springframework.stereotype.Repository;

/**
 * 用例编码序号端口实现（<strong>租户内原子自增</strong>）。
 *
 * <p>它把 {@link TestCaseSequencePort} 的语义（「给我下一个序号」）
 * 落到 {@link TestCaseSeqMapper#nextSeq} 上那一条 PostgreSQL 原子 upsert：
 * {@code INSERT ... ON CONFLICT (tenant_id) DO UPDATE ... RETURNING next_seq}。
 *
 * <p><strong>为什么不做「查最大值 + 1」</strong>：并发下会产生重复，
 * 而库层 {@code uk_test_case_code} 会拒绝第二条——
 * 用户看到的是「编码冲突」这种莫名其妙的错误（{@code TEST_CASE_CODE_CONFLICT} 是 500）。
 *
 * <p><strong>为什么不用 PostgreSQL 的 {@code CREATE SEQUENCE}</strong>：
 * {@code SEQUENCE} 不受事务回滚影响 → 编码跳号，
 * 而编码是给人看的（{@code TC000042} 之后直接 {@code TC000044} 会让人问「43 去哪了」）；
 * 且每个租户一个序列需要在「创建租户」时动态执行 DDL。
 *
 * <p><strong>★ 本类刻意只有一行</strong>：所有逻辑（原子性、不跳号、首次调用返回 1）
 * 都在那条 SQL 与 {@code flushCache = TRUE} 上。
 * 在这里再加一层「缓存序号」「重试」之类的逻辑会破坏它的两个性质——
 * 而破坏之后，表现是「偶尔编码重复」或「偶尔跳号」，两者都极难复现。
 */
@Repository
public class TestCaseSequencePortImpl implements TestCaseSequencePort {

    private final TestCaseSeqMapper seqMapper;

    /**
     * 构造端口实现。
     *
     * @param seqMapper 序号 Mapper
     */
    public TestCaseSequencePortImpl(TestCaseSeqMapper seqMapper) {
        this.seqMapper = seqMapper;
    }

    @Override
    public long nextTestCaseSeq(long tenantId) {
        return seqMapper.nextSeq(tenantId);
    }
}

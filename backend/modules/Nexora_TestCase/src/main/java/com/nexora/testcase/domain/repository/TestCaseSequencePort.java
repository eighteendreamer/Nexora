package com.nexora.testcase.domain.repository;

/**
 * 用例编码序号的分配端口（<strong>租户内原子自增</strong>）。
 *
 * <p>它是「编码生成」与「数据库实现」之间的唯一边界：领域侧的
 * {@link com.nexora.testcase.domain.service.TestCaseCodePolicy} 只要求
 * 「给我下一个序号」，至于它是用计数表还是序列，领域层不关心
 * （与 M07 的 {@code RequirementSequencePort}、M08 的 {@code TaskCodeGenerator} 同一取舍）。
 *
 * <p><strong>实现必须满足两条性质</strong>：
 *
 * <table border="1">
 *   <caption>实现约束</caption>
 *   <tr><th>性质</th><th>为什么</th></tr>
 *   <tr><td><strong>原子</strong>：并发调用不得返回同一个序号</td>
 *       <td>「查最大值 + 1」在并发下会重复。库层 {@code uk_test_case_code} 会拒绝第二条
 *           （报错而不是静默重复），但用户会看到「编码冲突」这种莫名其妙的错误
 *           （{@code TEST_CASE_CODE_CONFLICT} 是 500，会触发前端重试提示）</td></tr>
 *   <tr><td><strong>与事务同生共死</strong>：事务回滚时序号一并回滚（不跳号）</td>
 *       <td>编码是<strong>给人看的</strong>：若 {@code TC000042} 之后直接是
 *           {@code TC000044}，用户会问「43 去哪了」。
 *           PostgreSQL 的 {@code SEQUENCE} <strong>一定会跳号</strong>
 *           （它不受事务回滚影响），这是本设计放弃它的第二个理由
 *           （第一个是需要为每个租户动态建序列）</td></tr>
 * </table>
 *
 * <p>参考实现（{@code 03-database-design.md} §3.3，已在真实 PG 18 实测）：
 * {@code INSERT INTO project.testcase_seq (tenant_id, next_seq) VALUES (?, 1)
 * ON CONFLICT (tenant_id) DO UPDATE SET next_seq = project.testcase_seq.next_seq + 1
 * RETURNING next_seq}。
 */
public interface TestCaseSequencePort {

    /**
     * 取下一个用例编码序号（从 1 开始）。
     *
     * @param tenantId 租户标识
     * @return 序号，从 1 开始递增
     */
    long nextTestCaseSeq(long tenantId);
}

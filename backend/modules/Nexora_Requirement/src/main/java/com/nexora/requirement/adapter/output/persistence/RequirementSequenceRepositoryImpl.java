package com.nexora.requirement.adapter.output.persistence;

import com.nexora.requirement.adapter.output.persistence.mapper.RequirementSeqMapper;
import com.nexora.requirement.domain.repository.RequirementSequencePort;
import org.springframework.stereotype.Repository;

/**
 * 需求编码序号分配实现（{@code project.requirement_seq}）。
 *
 * <p><strong>本类刻意不含任何逻辑</strong>：原子性完全由
 * {@link RequirementSeqMapper#nextSeq(long)} 上那一条
 * {@code INSERT ... ON CONFLICT DO UPDATE ... RETURNING} 承担。
 * 把「先 SELECT 再 UPDATE」写在 Java 里是<strong>错的</strong>——
 * 两个并发请求会同时读到同一个 {@code next_seq}，各自 +1 后写入，
 * 于是产生重复编码；而失败会以 {@code uk_requirement_code} 的
 * 「唯一键冲突」形式出现在创建需求时，排查时很难联想到是编号生成的问题。
 *
 * <p><strong>不要在本类里加缓存</strong>：进程内缓存会让多实例部署下出现
 * 「每个实例各自发号」的重复编码；Redis 缓存则破坏了「与事务同生共死」
 * （事务回滚时序号必须一并回滚，否则编码跳号）。
 *
 * <p>命名沿用 {@code ModuleConfiguration} 里登记的类名
 * （{@code RequirementSequenceRepositoryImpl}），便于按名检索。
 */
@Repository
public class RequirementSequenceRepositoryImpl implements RequirementSequencePort {

    private final RequirementSeqMapper requirementSeqMapper;

    /**
     * 构造序号分配实现。
     *
     * @param requirementSeqMapper 序号 Mapper
     */
    public RequirementSequenceRepositoryImpl(RequirementSeqMapper requirementSeqMapper) {
        this.requirementSeqMapper = requirementSeqMapper;
    }

    @Override
    public long nextRequirementSeq(long tenantId) {
        return requirementSeqMapper.nextSeq(tenantId);
    }
}

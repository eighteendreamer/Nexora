package com.nexora.cicd.domain.repository;

import com.nexora.cicd.domain.model.PipelineRevision;
import java.time.Instant;
import java.util.Optional;

/**
 * 定义修订仓储（append-only —— {@code 02-domain-model.md} §六）。
 *
 * <p>⚠️ **没有修改路径**（架构断言——照 M17 历史仓储）：只有 insert / 查询 / 保留期删除。
 */
public interface PipelineRevisionRepository {

    /**
     * 追加一条修订。
     *
     * @param revision 修订
     * @return 落库后的修订
     */
    PipelineRevision insert(PipelineRevision revision);

    /**
     * 按「流水线 + 修订号」点查（run 溯源：直取当时 YAML）。
     *
     * @param pipelineId 流水线
     * @param revisionNo 修订号
     * @return 修订
     */
    Optional<PipelineRevision> findByPipelineAndRevision(long pipelineId, int revisionNo);

    /**
     * 保留期清理：删除创建时间早于 cutoff 的修订（**epoch 算术判界**——逐租户）。
     *
     * @param tenantId 租户
     * @param cutoff   截止时间
     * @return 删除条数
     */
    long deleteCreatedBefore(long tenantId, Instant cutoff);
}

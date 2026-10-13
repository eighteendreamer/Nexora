package com.nexora.cicd.domain.model;

import com.nexora.cicd.domain.CiErrorCode;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

/**
 * 定义修订（append-only —— {@code 02-domain-model.md} §六）。
 *
 * <p>每次保存（{@link CiPipeline#update}）追加一版——**运行溯源的锚点**：
 * 按 {@code pipeline_id + revision_no} 直取「这条 run 当时用的 YAML」（D201）。
 *
 * <p>⚠️ **仓储无修改路径**（架构断言——照 M17 历史仓储）；随 pipeline 生命周期
 * （软删后仍可回溯）。库层同源：{@code uk_ci_revision (pipeline_id, revision_no)}。
 *
 * <p>⚠️ **不是 Git 的 commit**（那是用户脚本的事——{@code 02} §一的词辨析）：
 * 它是「平台侧定义的保存次数」。
 *
 * @param id         主键（新建时为 {@code null}）
 * @param tenantId   租户
 * @param pipelineId 流水线
 * @param revisionNo 修订号（≥ 1）
 * @param yamlText   当时的 YAML 原文
 * @param createdBy  操作者
 * @param createdAt  时间
 */
public record PipelineRevision(
        Long id,
        long tenantId,
        long pipelineId,
        int revisionNo,
        String yamlText,
        String createdBy,
        Instant createdAt) {

    /** 与 {@code ci_pipeline.yaml_text} 同尺（64 KB 字节）。 */
    private static final int MAX_YAML_BYTES = 65536;

    public PipelineRevision {
        if (tenantId <= 0) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "租户标识非法");
        }
        if (pipelineId <= 0) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "流水线标识非法");
        }
        if (revisionNo < 1) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "修订号必须从 1 起");
        }
        if (yamlText == null || yamlText.isBlank()) {
            throw new NexoraException(CiErrorCode.CI_YAML_INVALID, "修订的 YAML 不能为空");
        }
        if (yamlText.getBytes(StandardCharsets.UTF_8).length > MAX_YAML_BYTES) {
            throw new NexoraException(CiErrorCode.CI_YAML_INVALID, "修订的 YAML 不能超过 64 KB");
        }
    }

    /**
     * 新建一条修订（追加语义）。
     *
     * @param tenantId   租户
     * @param pipelineId 流水线
     * @param revisionNo 修订号（= 保存后的 {@code CiPipeline.revisionNo()}）
     * @param yamlText   原文
     * @param createdBy  操作者
     * @param now        时间
     * @return 待落库的修订
     */
    public static PipelineRevision create(
            long tenantId, long pipelineId, int revisionNo, String yamlText, String createdBy, Instant now) {
        return new PipelineRevision(null, tenantId, pipelineId, revisionNo, yamlText, createdBy, now);
    }
}

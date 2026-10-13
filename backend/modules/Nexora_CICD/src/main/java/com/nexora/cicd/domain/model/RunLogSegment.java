package com.nexora.cicd.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;

/**
 * 运行日志段（append-only —— {@code 02-domain-model.md} §六）。
 *
 * <p>步骤级分段（不是行级流式——D6）：每步三条（{@code STEP_STARTED} / {@code STEP_OUTPUT} /
 * {@code STEP_FINISHED}）+ 运行级 {@code RUN_META}。
 *
 * <h2>⚠️ 脱敏在写侧（D105）——本类型不负责</h2>
 * <p>{@code payload} 到达这里时**必须已经脱敏**（注入的秘密原值已替换为 {@code ***}）——
 * 仓储也不负责（唯一可查的证据：直查库的集成用例——{@code 09} §4.2 的 1216–1219）。
 *
 * <h2>⚠️ 段上限是**配置**（256 KB 缺省），不是这里的硬约束</h2>
 * <p>{@code nexora.cicd.log.segment-max-kb} 由写侧在切段前夹取（超限切多段 + 末段
 * {@code truncated=true}）；本记录只做形状校验（非空）。
 *
 * @param id        主键（新建时为 {@code null}）
 * @param tenantId  租户
 * @param runId     运行
 * @param seq       序号（run 内 ≥ 1 且唯一——`uk_ci_run_log_seq`）
 * @param kind      种类
 * @param stepName  步骤名（{@code RUN_META} 必须为 {@code null}；其余必填）
 * @param payload   正文（**已脱敏**）
 * @param truncated 是否被截断（状态位不是错误——`04` §四）
 * @param createdAt 时间
 */
public record RunLogSegment(
        Long id,
        long tenantId,
        long runId,
        int seq,
        RunLogKind kind,
        String stepName,
        String payload,
        boolean truncated,
        Instant createdAt) {

    /** 步骤名上限（与库层 varchar(128) 同宽）。 */
    private static final int MAX_STEP_NAME_LENGTH = 128;

    public RunLogSegment {
        if (tenantId <= 0) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "租户标识非法");
        }
        if (runId <= 0) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "运行标识非法");
        }
        if (seq < 1) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "日志段序号必须从 1 起");
        }
        if (kind == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "日志段种类不能为空");
        }
        if (kind.requiresStepName()) {
            if (stepName == null || stepName.isBlank() || stepName.length() > MAX_STEP_NAME_LENGTH) {
                throw new NexoraException(
                        ErrorCode.BAD_REQUEST, kind + " 段必须携带 1–128 字符的步骤名");
            }
        } else if (stepName != null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "RUN_META 段不带步骤名（双向形状）");
        }
        if (payload == null || payload.isBlank()) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "日志段正文不能为空");
        }
    }

    /**
     * 新建一段（追加语义）。
     *
     * @param tenantId  租户
     * @param runId     运行
     * @param seq       序号
     * @param kind      种类
     * @param stepName  步骤名（{@code RUN_META} 传 {@code null}）
     * @param payload   正文（**调用方保证已脱敏**）
     * @param truncated 是否被截断
     * @param now       时间
     * @return 待落库的段
     */
    public static RunLogSegment create(
            long tenantId,
            long runId,
            int seq,
            RunLogKind kind,
            String stepName,
            String payload,
            boolean truncated,
            Instant now) {
        return new RunLogSegment(null, tenantId, runId, seq, kind, stepName, payload, truncated, now);
    }
}

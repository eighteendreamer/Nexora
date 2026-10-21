package com.nexora.ai.domain.model;

import com.nexora.ai.domain.AiErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.List;

/**
 * AI 生成的报表草稿（{@code 02} §4.5 —— <b>唯一没有表的聚合</b>）。
 *
 * <h2>⚠️⚠️ 它不是 M18 的 {@code Dataset}</h2>
 * <p>差别是**缺三样东西**：{@code connectionId}（在请求里，草稿不必回显）、
 * 参数定义、以及**校验过的列快照**。M18 的 Dataset 必须校验过才能被图表渲染
 * （{@code REPORT_DATASET_NOT_VALIDATED}），而 AI 生成的东西必然未校验。
 * → 所以它只回给前端**预填表单**，保存与校验走 M18 自己的端点（`01` D2211）。
 *
 * <h2>⚠️ 为什么维度/度量各限 5</h2>
 * <p>与 M18 的图表能力对齐（超过 5 个维度画出来没人看得懂，而 AI 会乐于给你 20 个）。
 * 这不是「保护后端」，是**保护结果的可用性**。
 *
 * @param datasetName 数据集名
 * @param sql         生成的 SQL
 * @param dimensions  维度列（1–5）
 * @param metrics     度量（1–5）
 * @param chartType   图表类型
 */
public record ReportDraft(
        String datasetName,
        String sql,
        List<String> dimensions,
        List<DraftMetric> metrics,
        DraftChartType chartType) {

    /** 维度/度量数量上限。 */
    public static final int MAX_ITEMS = 5;

    /** 名称长度上限（与 M18 的 dataset 名一致）。 */
    public static final int MAX_NAME_LENGTH = 64;

    /**
     * 构造（校验）。
     *
     * @param datasetName 数据集名
     * @param sql         SQL
     * @param dimensions  维度
     * @param metrics     度量
     * @param chartType   图表类型
     */
    public ReportDraft {
        if (datasetName == null || datasetName.isBlank()) {
            throw new NexoraException(AiErrorCode.AI_OUTPUT_INVALID, "模型没有给出数据集名");
        }
        String name = datasetName.trim();
        if (name.length() > MAX_NAME_LENGTH) {
            throw new NexoraException(
                    AiErrorCode.AI_OUTPUT_INVALID, "数据集名最长 " + MAX_NAME_LENGTH + " 字符");
        }
        if (sql == null || sql.isBlank()) {
            throw new NexoraException(AiErrorCode.AI_OUTPUT_INVALID, "模型没有给出 SQL");
        }
        if (dimensions == null || dimensions.isEmpty() || dimensions.size() > MAX_ITEMS) {
            throw new NexoraException(
                    AiErrorCode.AI_OUTPUT_INVALID, "维度必须是 1–" + MAX_ITEMS + " 个");
        }
        if (metrics == null || metrics.isEmpty() || metrics.size() > MAX_ITEMS) {
            throw new NexoraException(
                    AiErrorCode.AI_OUTPUT_INVALID, "度量必须是 1–" + MAX_ITEMS + " 个");
        }
        if (chartType == null) {
            throw new NexoraException(AiErrorCode.AI_OUTPUT_INVALID, "模型没有给出图表类型");
        }
        dimensions = List.copyOf(dimensions.stream().map(String::trim).toList());
        metrics = List.copyOf(metrics);
        datasetName = name;
        sql = sql.trim();
    }
}

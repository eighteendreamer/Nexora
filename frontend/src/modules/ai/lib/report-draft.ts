/**
 * 报表草稿 → M18 数据集表单值（`07` §五）。
 *
 * ⚠️ 单独一个 `.ts` 而不是放在组件文件里：`.tsx` 同时导出组件与纯函数会让
 * React Fast Refresh 失效（eslint 的 `react-refresh/only-export-components` 会警告）。
 */
import type { ReportDraft } from "../types";

/**
 * 把草稿填进 M18 的表单值。
 *
 * ⚠️ 只填「名称 / SQL / 描述」三样：维度、度量、图表类型是**图表**的属性，
 * 不是数据集表单的字段（M18 的 Dataset 没有它们）—— 硬塞进去会得到一个
 * 「表单里没有这个输入框」的字段。
 *
 * @param draft 草稿
 * @returns 可直接喂给 form.setValue 的三元组
 */
export function toDatasetFormValues(draft: ReportDraft): {
  name: string;
  sqlText: string;
  description: string;
} {
  return {
    name: draft.datasetName,
    sqlText: draft.sql,
    description: `AI 起草：${draft.chartType}（维度 ${draft.dimensions.join("、")}；度量 ${draft.metrics
      .map((metric) => `${metric.label}=${metric.aggregation}(${metric.column})`)
      .join("、")}）`,
  };
}

import { errorCodeOf } from "@/lib/api-client";

/**
 * M18 的展示层错误文案（**只补「然后我该做什么」**）。
 *
 * ⚠️ 没有映射的码回落后端 `message`（设计内行为）。
 */
export const REPORT_ERROR_MESSAGES: Record<string, string> = {
  REPORT_DATASET_NOT_FOUND: "数据集不存在。请刷新列表；它可能已被删除。",
  REPORT_DATASET_NAME_DUPLICATE: "已存在同名数据集。换个名字，或编辑已有的那个。",
  REPORT_DATASET_NOT_VALIDATED: "数据集还没校验。先点「校验」（它会真的连库试跑一次）。",
  REPORT_DATASET_IN_USE: "这个数据集仍被图表引用。先删掉或改指向那些图表，再删数据集。",
  REPORT_CHART_NOT_FOUND: "图表不存在。它可能已被删除。",
  REPORT_CHART_NAME_DUPLICATE: "已存在同名图表。换个名字。",
  REPORT_DASHBOARD_NOT_FOUND: "看板不存在。它可能已被删除。",
  REPORT_DASHBOARD_NAME_DUPLICATE: "已存在同名看板。换个名字。",
  REPORT_DASHBOARD_ITEM_INVALID: "看板里有图表已被删除。把它从布局里去掉再保存。",
  REPORT_VERSION_CONFLICT: "数据已被他人修改。刷新页面拿到最新版本号后重试。",
  REPORT_ALREADY_DELETED: "该对象已被删除。刷新页面查看最新状态。",
  REPORT_NAME_INVALID: "名称不合法（非空、≤64 字符、无控制字符）。",
  REPORT_SQL_INVALID: "SQL 不合法（不能为空、≤20000 字符）。",
  REPORT_PARAMETER_INVALID:
    "参数定义不合法（名字以字母或下划线开头、类型 TEXT/NUMBER、不得重名）。",
  REPORT_PARAMETER_MISSING: "缺少必填参数的取值。填上再运行。",
  REPORT_METRIC_INVALID: "度量配置不合法（1–5 个、聚合限 SUM/AVG/COUNT/MIN/MAX）。",
  REPORT_METRIC_NOT_NUMERIC: "度量字段不是数字列。换一个数字列，或在 SQL 里 CAST。",
  REPORT_CHART_TYPE_INVALID:
    "图表类型与维度 / 度量的数量不搭。按搭配表调整（例如饼图要 1 维度 1 度量）。",
  REPORT_COLUMN_NOT_FOUND:
    "引用的列不在数据集的列快照里。数据集可能改过 SQL —— 重新校验并检查维度 / 度量。",
  REPORT_LAYOUT_INVALID: "布局不合法（12 列网格：x+w ≤ 12、同一图表不得重复）。",
  REPORT_CONNECTION_NOT_FOUND: "数据库连接不存在或不属于本租户。换一个连接。",
  REPORT_DATABASE_UNAVAILABLE: "数据库模块不可用（平台侧问题，不是你填错了）—— 请联系平台管理员。",
};

/** 把任意错误翻成可操作的中文。 */
export function describeReportError(error: unknown): string {
  const code = errorCodeOf(error);
  if (code !== null) {
    const mapped = REPORT_ERROR_MESSAGES[code];
    if (mapped !== undefined) {
      return mapped;
    }
  }
  if (error instanceof Error) {
    return error.message;
  }
  return "请求未能完成，请稍后重试。";
}

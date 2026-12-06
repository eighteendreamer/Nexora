/** Nexora_Report 的类型（与后端 ReportViews 逐字段对应）。 */
export type ChartType = "TABLE" | "LINE" | "BAR" | "AREA" | "PIE" | "FUNNEL" | "KPI" | "RANKING";
export type AggregateType = "SUM" | "AVG" | "COUNT" | "MIN" | "MAX";
export type SortOrder = "NONE" | "ASC" | "DESC";

export interface ColumnMeta {
  name: string;
  typeName: string | null;
  kind: string;
}

export interface DatasetParameter {
  name: string;
  type: "TEXT" | "NUMBER";
  label: string | null;
  required: boolean;
  defaultValue: string | null;
}

export interface Dataset {
  id: number;
  name: string;
  description: string | null;
  connectionId: number;
  projectId?: number | null;
  sqlText: string;
  parameters: DatasetParameter[];
  columns: ColumnMeta[];
  validated: boolean;
  validatedAt: string | null;
  chartCount: number;
  warnings: string[];
  version: number;
  createdAt: string;
  updatedAt: string;
}

export interface MetricSpec {
  field: string;
  aggregate: AggregateType;
  label: string | null;
}

export interface ChartOptions {
  limit: number;
  sortBy: SortOrder;
}

export interface Chart {
  id: number;
  name: string;
  description: string | null;
  datasetId: number;
  datasetName: string | null;
  chartType: ChartType;
  groupBy: string[];
  metrics: MetricSpec[];
  options: ChartOptions;
  version: number;
  createdAt: string;
  updatedAt: string;
}

export interface DashboardItem {
  chartId: number;
  x: number;
  y: number;
  w: number;
  h: number;
}

export interface Dashboard {
  id: number;
  name: string;
  description: string | null;
  items: DashboardItem[];
  version: number;
  createdAt: string;
  updatedAt: string;
}

export interface ChartData {
  chartId: number;
  chartType: ChartType;
  columns: ColumnMeta[];
  rows: string[][];
  totalRows: number;
  sourceRows: number;
  truncated: boolean;
  sourceTruncated: boolean;
  skippedRows: number;
  elapsedMillis: number;
  historyId: number;
}

export interface ChartBlock {
  chartId: number;
  name: string | null;
  ok: boolean;
  data: ChartData | null;
  errorCode: string | null;
  message: string | null;
}

export interface DashboardData {
  dashboardId: number;
  charts: ChartBlock[];
}

export interface DatasetValidation {
  id: number;
  columns: ColumnMeta[];
  validatedAt: string;
  warnings: string[];
}

export interface ReportLimits {
  maxRows: number;
  maxGroups: number;
  pageMaxSize: number;
}

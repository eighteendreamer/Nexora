/**
 * 审计导出 TanStack Query 封装。
 *
 * 导出走**流式 CSV**（不是 JSON 包装），因此 `mutationFn` 直接调
 * {@link exportAuditCsv}：它负责带令牌、解析失败时的 JSON 错误体、
 * 成功后触发浏览器下载。
 *
 * `confirmed: true` 由调用方（导出确认框）在用户看清风险提示后填入——
 * 这个字段不是形式主义：导出内容含操作人与 IP，是一份完整的内部人员行为档案，
 * 且文件可无限复制、可离线分析，导出后如何流转无法追溯。
 */
import { useMutation } from "@tanstack/react-query";

import { exportAuditCsv } from "../api";
import type { ExportAuditPayload } from "../types";

/** 导出审计数据为 CSV（成功即触发下载，不返回数据）。 */
export function useAuditExport() {
  return useMutation({
    mutationFn: (payload: ExportAuditPayload) => exportAuditCsv(payload),
  });
}

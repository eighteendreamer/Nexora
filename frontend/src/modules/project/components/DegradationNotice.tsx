import { Info } from "lucide-react";

import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";

/**
 * 降级提示。
 *
 * 数据来源是契约 §1.6 的 `data.degradations[]`：**只有「读」接口才有降级成功响应**，
 * 写接口在依赖不可用时返回 503（不是降级）。
 *
 * 三条规则（`07-ui-pages.md` §5.4）：
 *
 * 1. **只提示当前页面用到的降级项**（由调用方用 `describeDegradations` 过滤后传入）；
 * 2. 用中性变体，**不用 `destructive`**：降级是「功能部分可用」不是「操作失败」。
 *    这里的 `Alert` 只有 `default` / `destructive` 两个变体，`default` 即中性色
 *    （设计文档说的 `info` 变体在组件库里不存在，不为此新增组件）；
 * 3. 静默降级是不可接受的：它会让「组织模块挂了」表现为「企业名都是数字」，
 *    而没有任何人知道为什么。
 */
export function DegradationNotice({ text }: { text: string | null }) {
  if (text === null) {
    return null;
  }
  return (
    <Alert>
      <Info />
      <AlertTitle>部分信息暂时不可用</AlertTitle>
      <AlertDescription>{text}</AlertDescription>
    </Alert>
  );
}

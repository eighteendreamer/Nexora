/**
 * 上传进度（`07-ui-pages.md` §五 第 1 条）。
 *
 * ## ⚠️⚠️ 必须显示**分片进度**，不是只有一根总进度条
 *
 * 100 MB = 13 个分片。只显示总进度会让「**卡在第 9 片**」看起来像「**卡住了**」——
 * 而两者的处置完全不同（前者等，后者要重试）。
 *
 * ## ⚠️ 不新增 `ui/progress` 组件
 *
 * `components/ui/` 下没有 `Progress`（只有 15 个既有组件）。
 * 为一个进度条引入 shadcn 的新组件会让**本模块**成为
 * 「ui 目录的第二个来源」—— 而进度条用两个 `div` + Tailwind 宽度就够了。
 */
import type { UploadProgress as UploadProgressValue } from "../types";

/**
 * 百分比（0–100）。
 *
 * ⚠️ 总字节为 0 时返回 0，**不返回 NaN** —— 空文件（或还没开始）时
 * `0/0` 会让宽度变成 `NaN%`，而那个 CSS 值是**无效的**（表现为进度条消失）。
 */
function percent(progress: UploadProgressValue): number {
  if (progress.totalBytes <= 0) {
    return 0;
  }
  return Math.min(100, Math.round((progress.uploadedBytes / progress.totalBytes) * 100));
}

/**
 * 上传进度条。
 *
 * @param props.progress 进度值
 * @param props.fileName 文件名（用于文案）
 */
export function UploadProgress({
  progress,
  fileName,
}: {
  progress: UploadProgressValue;
  fileName?: string;
}) {
  const value = percent(progress);
  const multipart = progress.totalParts > 1;

  return (
    <div className="space-y-1">
      <div className="flex items-center justify-between text-sm">
        <span className="truncate">{fileName ? `正在上传 ${fileName}` : "正在上传"}</span>
        <span className="text-muted-foreground tabular-nums">
          {/*
            ⚠️ 分片时同时给「片数」与「百分比」——
            只给百分比看不出「卡在哪一片」，只给片数看不出「还剩多久」。
          */}
          {multipart
            ? `第 ${progress.completedParts}/${progress.totalParts} 片 · ${value}%`
            : `${value}%`}
        </span>
      </div>
      <div
        className="bg-secondary h-2 w-full overflow-hidden rounded-full"
        role="progressbar"
        aria-valuenow={value}
        aria-valuemin={0}
        aria-valuemax={100}
        aria-label="上传进度"
      >
        <div className="bg-primary h-full transition-all" style={{ width: `${value}%` }} />
      </div>
    </div>
  );
}

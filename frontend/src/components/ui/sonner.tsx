import {
  CircleCheckIcon,
  InfoIcon,
  Loader2Icon,
  OctagonXIcon,
  TriangleAlertIcon,
} from "lucide-react";
import type { CSSProperties } from "react";
import { Toaster as Sonner, type ToasterProps } from "sonner";

/**
 * 全局 Toast 容器（shadcn 的 `sonner` 组件）。
 *
 * <p>⚠️ **与 CLI 生成的版本有两处刻意不同**：
 * <ol>
 *   <li>去掉 `next-themes`：本项目是 Vite + 自管主题（`applyThemeVariables` 直接写 CSS
 *       自定义属性），没有 ThemeProvider ⇒ `useTheme()` 恒为空、主题被固定在 light。
 *       改用 Sonner 的 `theme="system"` 跟随系统配色，颜色本身已由 `--normal-*`
 *       映射到项目 token，不需要再引一层主题库。</li>
 *   <li>显式 `import type { CSSProperties }`：生成物直接写 `React.CSSProperties`
 *       却未导入 `React`，在 `isolatedModules` 下不可靠。</li>
 * </ol>
 *
 * <p>为什么是 sonner 而不是 Base UI 的 toast：本项目 `components.json` 的 style 是
 * `radix-nova`，shadcn CLI 明确拒绝为该 style 安装 base toast
 * （`The toast component is only available for Base UI and UI SDK projects`），
 * 官方给出的替代就是 sonner。装 Base UI 版等于为一个提示框再引入第二套原语库。
 */
const Toaster = ({ ...props }: ToasterProps) => (
  <Sonner
    theme="system"
    className="toaster group"
    icons={{
      success: <CircleCheckIcon className="size-4" />,
      info: <InfoIcon className="size-4" />,
      warning: <TriangleAlertIcon className="size-4" />,
      error: <OctagonXIcon className="size-4" />,
      loading: <Loader2Icon className="size-4 animate-spin" />,
    }}
    style={
      {
        "--normal-bg": "var(--popover)",
        "--normal-text": "var(--popover-foreground)",
        "--normal-border": "var(--border)",
        "--border-radius": "var(--radius)",
      } as CSSProperties
    }
    toastOptions={{
      classNames: {
        toast: "cn-toast",
      },
    }}
    {...props}
  />
);

export { Toaster };

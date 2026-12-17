import { useEffect, useRef } from "react";
import { toast, type ExternalToast } from "sonner";

/**
 * 把「失败提示」统一交给 toast，而不是在页面或弹窗里内联一块红字。
 *
 * <p>口径（2026-12-17）：**面向用户的提示一律走消息提示组件**，页面上不再出现
 * 红条 / 红字这类内联错误块；页面只保留「数据本身」（表格、表单、空态、加载态）。
 *
 * <p>⚠️ <strong>依赖 `error` 对象身份，而不是只看文本</strong>：同一条错误连续出现两次
 * （用户改完再提交，又踩同一个规则）时文本没变，只依赖字符串会让第二次**没有任何反馈**
 * —— 用户会以为按钮没生效。
 *
 * <p>错误消失（重试成功、弹窗重置、页面卸载）时会把这条提示一起撤掉：常驻提示的
 * `duration` 是 `Infinity`，不主动撤销的话「加载失败」会一直挂在一个已经正常的页面上。
 */
export interface ErrorToastOptions {
  /** 第二行细节，如错误码与追踪号。 */
  description?: string;
  /** 主操作，如「重试」。 */
  action?: ExternalToast["action"];
  /** 显示时长（毫秒）；`Infinity` 表示常驻到用户关闭或错误消失。 */
  duration?: number;
  /**
   * 稳定标识：同一条消息重复出现时替换而不是叠加。
   *
   * <p>一页上多个查询同时失败时很常见（表格 + 统计卡片），没有它就会叠出一摞一模一样的提示。
   */
  id?: string;
}

/**
 * @param error 原始错误对象（通常是 mutation / query 的 `error`），仅用于触发去重
 * @param text  已格式化好的提示文本；为空表示当前没有错误
 */
export function useErrorToast(
  error: unknown,
  text: string | undefined,
  options: ErrorToastOptions = {},
): void {
  // 选项里有 action（函数）与对象字面量，放进依赖会让每次渲染都重新弹一次；
  // 用 ref 拿最新值，effect 只跟「是不是同一次错误」和「文本变没变」走。
  const optionsRef = useRef(options);
  optionsRef.current = options;

  const shownId = useRef<string | number | undefined>(undefined);

  useEffect(() => {
    if (!text) {
      if (shownId.current !== undefined) {
        toast.dismiss(shownId.current);
        shownId.current = undefined;
      }
      return;
    }
    const { id, action, duration, description } = optionsRef.current;
    shownId.current = toast.error(text, { id, action, duration, description });
  }, [error, text]);
}

/**
 * 查询类失败的包装：错误会在页面存活期间一直成立，因此提示常驻，等错误消失时自动撤销。
 *
 * @param query    TanStack Query 的任意结果对象（只取 `isError` / `error`）
 * @param describe 把错误转成用户能看懂的一句话
 */
export function useQueryErrorToast(
  query: { isError: boolean; error: unknown },
  describe: (error: unknown) => string,
  options: ErrorToastOptions = {},
): void {
  const text = query.isError ? describe(query.error) : undefined;
  useErrorToast(query.isError ? query.error : undefined, text, {
    duration: Infinity,
    id: text === undefined ? undefined : `query-error:${text}`,
    ...options,
  });
}

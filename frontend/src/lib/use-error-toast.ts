import { useEffect } from "react";
import { toast } from "sonner";

/**
 * 把「提交 / 确认失败」的提示统一交给 toast，而不是在弹窗里内联一块红字。
 *
 * <p>⚠️ <strong>依赖 `error` 对象身份，而不是只看文本</strong>：同一条错误连续出现两次
 * （用户改完再提交，又踩同一个规则）时文本没变，只依赖字符串会让第二次**没有任何反馈**
 * —— 用户会以为按钮没生效。
 *
 * @param error 原始错误对象（通常是 mutation 的 `error`），仅用于触发去重
 * @param text  已格式化好的提示文本；为空表示当前没有错误
 */
export function useErrorToast(error: unknown, text: string | undefined): void {
  useEffect(() => {
    if (text) {
      toast.error(text);
    }
  }, [error, text]);
}

import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { z } from "zod";

import { ApiError } from "@/lib/api-client";

import { FormDialog } from "./form-dialog";

/**
 * 表单弹窗的失败提示**只能走 toast**，不得内联渲染。
 *
 * <h2>⚠️ 守的是什么</h2>
 * 提交失败原来是在表单底部塞一块红字（`密码不能为纯数字（IAM_PASSWORD_POLICY_VIOLATION）`）。
 * 它把弹窗撑高、和字段级校验混在一起，而且同一个失败在同一位置反复出现时很难被注意到。
 * 现在统一交给全局 toast。
 *
 * 另一个容易写错的地方：**去重必须依赖 error 对象身份**。只按文本去重的话，
 * 用户改完再提交又踩同一条规则（文本没变）会**完全没有反馈**。
 */
const toastSpies = vi.hoisted(() => ({ error: vi.fn(), success: vi.fn() }));
vi.mock("sonner", () => ({ toast: toastSpies }));

const schema = z.object({ name: z.string() });

function renderDialog(error: unknown) {
  return render(
    <FormDialog
      open
      onOpenChange={() => {}}
      title="测试表单"
      schema={schema}
      defaultValues={{ name: "" }}
      onSubmit={() => {}}
      error={error}
    >
      {() => <div>字段</div>}
    </FormDialog>,
  );
}

beforeEach(() => {
  toastSpies.error.mockReset();
  toastSpies.success.mockReset();
});
afterEach(cleanup);

describe("FormDialog 的失败提示", () => {
  it("有错误时调用 toast.error，且不在表单里内联渲染", () => {
    renderDialog(new ApiError("IAM_PASSWORD_POLICY_VIOLATION", "密码不能为纯数字", "t-1", 400));

    expect(toastSpies.error).toHaveBeenCalledWith(
      "密码不能为纯数字（IAM_PASSWORD_POLICY_VIOLATION）",
      expect.anything(),
    );
    expect(screen.queryByText(/IAM_PASSWORD_POLICY_VIOLATION/)).not.toBeInTheDocument();
  });

  it("没有错误时不弹提示", () => {
    renderDialog(undefined);
    expect(toastSpies.error).not.toHaveBeenCalled();
  });

  it("⚠️ 同一条错误再次发生仍要提示（按对象身份去重，不按文本）", () => {
    const { rerender } = renderDialog(
      new ApiError("IAM_PASSWORD_POLICY_VIOLATION", "密码不能为纯数字", "t-1", 400),
    );
    expect(toastSpies.error).toHaveBeenCalledTimes(1);

    // 用户改完再提交、又踩同一条规则：文本一模一样，但这是**新的一次失败**
    rerender(
      <FormDialog
        open
        onOpenChange={() => {}}
        title="测试表单"
        schema={schema}
        defaultValues={{ name: "" }}
        onSubmit={() => {}}
        error={new ApiError("IAM_PASSWORD_POLICY_VIOLATION", "密码不能为纯数字", "t-2", 400)}
      >
        {() => <div>字段</div>}
      </FormDialog>,
    );
    expect(toastSpies.error).toHaveBeenCalledTimes(2);
  });
});

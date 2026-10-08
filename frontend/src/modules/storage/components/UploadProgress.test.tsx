/**
 * 上传进度组件的测试（`09-test-plan.md` §七 用例 159–164）。
 *
 * ⚠️ 这一组测的是**文案与显示规则**，而不是「能不能渲染出来」——
 * 而它们恰恰是「不报错但会误导用户」的那一类。
 */
import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";

import { UploadProgress } from "./UploadProgress";

describe("UploadProgress", () => {
  it("单次上传：显示百分比，不显示「第 N/M 片」", () => {
    render(
      <UploadProgress
        progress={{ uploadedBytes: 50, totalBytes: 100, completedParts: 0, totalParts: 1 }}
      />,
    );

    expect(screen.getByText("50%")).toBeTruthy();
    expect(screen.queryByText(/片/)).toBeNull();
  });

  it("⚠️ 分片上传：**同时**显示片数与百分比", () => {
    render(
      <UploadProgress
        progress={{
          uploadedBytes: 8388608 * 9,
          totalBytes: 8388608 * 13,
          completedParts: 9,
          totalParts: 13,
        }}
      />,
    );

    // ⚠️ 只给百分比看不出「卡在哪一片」；只给片数看不出「还剩多久」—— 两个都要
    expect(screen.getByText(/第 9\/13 片/)).toBeTruthy();
    expect(screen.getByText(/69%/)).toBeTruthy();
  });

  it("⚠️ totalBytes 为 0 时不产生 NaN%（那会让进度条整个消失）", () => {
    render(
      <UploadProgress
        progress={{ uploadedBytes: 0, totalBytes: 0, completedParts: 0, totalParts: 1 }}
      />,
    );

    expect(screen.getByText("0%")).toBeTruthy();
    const bar = screen.getByRole("progressbar");
    expect(bar.getAttribute("aria-valuenow")).toBe("0");
  });

  it("进度不会超过 100%（防御性上界）", () => {
    render(
      <UploadProgress
        progress={{ uploadedBytes: 200, totalBytes: 100, completedParts: 1, totalParts: 1 }}
      />,
    );

    expect(screen.getByRole("progressbar").getAttribute("aria-valuenow")).toBe("100");
  });

  it("给了文件名时显示它", () => {
    render(
      <UploadProgress
        progress={{ uploadedBytes: 1, totalBytes: 2, completedParts: 0, totalParts: 1 }}
        fileName="设计文档.pdf"
      />,
    );

    expect(screen.getByText(/设计文档\.pdf/)).toBeTruthy();
  });
});

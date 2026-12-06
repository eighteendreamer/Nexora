import { afterEach, describe, expect, it } from "vitest";

import { applyThemeVariables, resetThemeVariables } from "./apply-theme";

describe("applyThemeVariables", () => {
  afterEach(() => {
    resetThemeVariables();
  });

  it("将白名单变量写入根节点 CSS 变量", () => {
    applyThemeVariables({
      primaryColor: "#2563EB",
      textColorBase: "#111827",
      textColor2: "#4B5563",
      borderColor: "#D1D5DB",
      borderRadius: "8px",
    });

    const style = document.documentElement.style;
    expect(style.getPropertyValue("--primary")).toBe("#2563EB");
    expect(style.getPropertyValue("--sidebar-primary")).toBe("#2563EB");
    expect(style.getPropertyValue("--foreground")).toBe("#111827");
    expect(style.getPropertyValue("--muted-foreground")).toBe("#4B5563");
    expect(style.getPropertyValue("--border")).toBe("#D1D5DB");
    expect(style.getPropertyValue("--radius")).toBe("8px");
  });

  it("空对象或 resetThemeVariables 会清理已有覆盖", () => {
    applyThemeVariables({ primaryColor: "#2563EB", borderRadius: "10px" });
    applyThemeVariables({});

    const style = document.documentElement.style;
    expect(style.getPropertyValue("--primary")).toBe("");
    expect(style.getPropertyValue("--radius")).toBe("");
  });
});

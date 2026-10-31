import { describe, expect, it } from "vitest";

import { ApiError, type Degradation } from "@/lib/api-client";

import {
  DEPLOY_BACKUP_REQUIRED,
  DEPLOY_SERVER_NAME_UNAVAILABLE_IMPACT,
  DEPLOY_SERVER_NOT_FOUND,
  describeDeployError,
  describeServerNameDegradation,
} from "./deploy-error-messages";

/**
 * M15 的降级文案与错误文案映射。
 *
 * ## 为什么这个文件此前不存在（而 M13/M14/M12 都有）
 *
 * 2026-10-31 机械核对「impact 常量 → 文案函数 → 页面」这条链时发现：36 条 impact 里
 * 五条「零散常量」形态的（M12/M13/M14 各 1、M14 另一条、M15 1）中，四条有专属文案用例，
 * **只有 `describeServerNameDegradation` 一个测试引用都没有**。
 *
 * 接线本身是对的（`deployApi.targets` 用 `getEnvelope`、页面读 `targets.data?.degradations`、
 * 第 182 行渲染提示条）—— 但**没有任何测试会在那三处被删掉时变红**。
 * 这正是第一百五十三轮的教训：**零调用方/零测试的方法，其实现再正确也不受保护**。
 *
 * ## 这个 impact 说的是什么
 *
 * 后端 `DeployTargetController` 在 M10 不可用时**照常返回 200**，只是每行的
 * `serverName` 变成 `null`。所以：
 * - 这不是「没有部署目标」，列表长度是真实的；
 * - 也不是「服务器不存在」——**恰恰不能这么说**，否则用户会去删目标或重建服务器。
 */
const degradation = (impact: string, hint: string | null = null): Degradation => ({
  dependency: "server",
  impact,
  hint,
});

describe("describeServerNameDegradation", () => {
  it("认得 DEPLOY_SERVER_NAME_UNAVAILABLE，且优先用后端 hint", () => {
    expect(
      describeServerNameDegradation([
        degradation(DEPLOY_SERVER_NAME_UNAVAILABLE_IMPACT, "M10 连接超时"),
      ]),
    ).toBe("M10 连接超时");
  });

  it("hint 为 null 时给本地兜底句，且必须说清「不代表服务器不存在」", () => {
    const text = describeServerNameDegradation([
      degradation(DEPLOY_SERVER_NAME_UNAVAILABLE_IMPACT),
    ]);

    expect(text).not.toBeNull();
    expect(text).toContain("服务器");
    // 这句话是这条提示存在的**全部理由**：名称为空 ≠ 服务器没了。
    // 少了它，用户看到的「—」与「服务器被删了」无法区分。
    expect(text).toContain("不代表服务器不存在");
  });

  it("不认识的 impact 静默跳过（只认本页用到的，不是「有降级就提示」）", () => {
    expect(
      describeServerNameDegradation([degradation("DEPENDENCY_UNAVAILABLE", "企业模块不可用")]),
    ).toBeNull();
  });

  it("空 / 缺省输入返回 null", () => {
    expect(describeServerNameDegradation(undefined)).toBeNull();
    expect(describeServerNameDegradation(null)).toBeNull();
    expect(describeServerNameDegradation([])).toBeNull();
  });

  it("多条降级里只取本页那一条（取错就会把别的页面的原因显示在部署目标页）", () => {
    expect(
      describeServerNameDegradation([
        degradation("DEPENDENCY_UNAVAILABLE", "企业模块不可用"),
        degradation(DEPLOY_SERVER_NAME_UNAVAILABLE_IMPACT, "本页要的这句"),
      ]),
    ).toBe("本页要的这句");
  });
});

describe("describeDeployError", () => {
  it("已知码给出「然后我该做什么」，而不是照抄后端 message", () => {
    const error = new ApiError(DEPLOY_BACKUP_REQUIRED, "受保护环境需要备份命令", "t-1", 400);

    const text = describeDeployError(error);

    expect(text).toContain("备份命令");
    expect(text).not.toBe("受保护环境需要备份命令");
  });

  it("⚠️ 没有映射的码回落后端 message（设计内行为，不是缺口）", () => {
    const error = new ApiError("SOME_UNMAPPED_CODE", "后端原话", "t-2", 400);

    expect(describeDeployError(error)).toBe("后端原话");
  });

  it("服务器不存在的文案要指向「到部署目标页改指向」（这是用户唯一能做的动作）", () => {
    const error = new ApiError(DEPLOY_SERVER_NOT_FOUND, "服务器不存在", "t-3", 404);

    expect(describeDeployError(error)).toContain("部署目标");
  });

  it("取不到码的普通 Error 回落它自己的 message", () => {
    expect(describeDeployError(new Error("网络断了"))).toBe("网络断了");
  });

  it("连 Error 都不是时给兜底句（不能抛、不能显示 undefined）", () => {
    expect(describeDeployError({})).toBe("请求未能完成，请稍后重试。");
  });
});

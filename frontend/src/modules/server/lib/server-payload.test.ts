import { describe, expect, it } from "vitest";

import {
  buildServerCreatePayload,
  buildServerUpdatePayload,
  parsePositiveInt,
} from "./server-payload";
import type { ServerFormValues } from "./server-payload";

/**
 * 请求体构造的单测（**`clearXxx` 规则**）。
 *
 * ## ⚠️⚠️ 这组用例守的是一类「不报错的数据丢失」
 *
 * JSON 里「字段缺失」与「字段为 `null`」在后端反序列化后**无法区分**，
 * 因此后端用显式的 `clearXxx` 标志表达「清空」。写错的后果**都不报错**：
 *
 * | 写错方向 | 用户看到的现象 |
 * |---|---|
 * | 把「没动」当成「清空」 | 只改了名字，**描述被静默删掉** |
 * | 把「清空」当成「没动」 | 删掉描述后保存，**描述又回来了** |
 *
 * 因此这里逐条枚举「用户动作 → 应该发什么」。
 */

/** 一个基准表单值（编辑场景的「初始值」）。 */
const BASE: ServerFormValues = {
  name: "prod-web-01",
  host: "10.0.0.11",
  port: "22",
  sshUser: "deploy",
  credentialId: "7",
  groupId: "3",
  environment: "PROD",
  description: "主站前端集群",
  tagIds: [1, 4],
};

describe("parsePositiveInt", () => {
  it("空串 / 非法 / 非正数 → null", () => {
    expect(parsePositiveInt("")).toBeNull();
    expect(parsePositiveInt("   ")).toBeNull();
    expect(parsePositiveInt("abc")).toBeNull();
    expect(parsePositiveInt("0")).toBeNull();
    expect(parsePositiveInt("-1")).toBeNull();
    expect(parsePositiveInt("1.5")).toBeNull();
  });

  it("正整数 → 数值", () => {
    expect(parsePositiveInt("22")).toBe(22);
    expect(parsePositiveInt(" 8080 ")).toBe(8080);
  });
});

describe("buildServerCreatePayload", () => {
  it("端口留空时**不发** port（用后端默认 22，而不是发 0）", () => {
    const payload = buildServerCreatePayload({ ...BASE, port: "" });
    expect(payload).not.toHaveProperty("port");
  });

  it("端口填了数字就发数字", () => {
    expect(buildServerCreatePayload({ ...BASE, port: "2222" }).port).toBe(2222);
  });

  it("描述为空白时发 null（而不是空串）", () => {
    expect(buildServerCreatePayload({ ...BASE, description: "   " }).description).toBeNull();
  });

  it("未绑定凭据 / 分组时发 null（合法的「不绑定」语义）", () => {
    const payload = buildServerCreatePayload({ ...BASE, credentialId: "", groupId: "" });
    expect(payload.credentialId).toBeNull();
    expect(payload.groupId).toBeNull();
  });
});

describe("buildServerUpdatePayload：只发用户改过的字段", () => {
  it("什么都没改 → 只有 version", () => {
    expect(buildServerUpdatePayload(5, BASE, BASE)).toEqual({ version: 5 });
  });

  it("改了名字 → 只发 name", () => {
    const payload = buildServerUpdatePayload(5, { ...BASE, name: "prod-web-02" }, BASE);
    expect(payload).toEqual({ version: 5, name: "prod-web-02" });
  });

  it("把描述清空 → 发 clearDescription，**不发** description", () => {
    const payload = buildServerUpdatePayload(5, { ...BASE, description: "" }, BASE);
    expect(payload.clearDescription).toBe(true);
    expect(payload).not.toHaveProperty("description");
  });

  it("把描述改成别的文字 → 发 description，**不发** clearDescription", () => {
    const payload = buildServerUpdatePayload(5, { ...BASE, description: "新描述" }, BASE);
    expect(payload.description).toBe("新描述");
    expect(payload).not.toHaveProperty("clearDescription");
  });

  it("解绑凭据 → 发 clearCredential，**不发** credentialId", () => {
    const payload = buildServerUpdatePayload(5, { ...BASE, credentialId: "" }, BASE);
    expect(payload.clearCredential).toBe(true);
    expect(payload).not.toHaveProperty("credentialId");
  });

  it("换一个凭据 → 发 credentialId，**不发** clearCredential", () => {
    const payload = buildServerUpdatePayload(5, { ...BASE, credentialId: "9" }, BASE);
    expect(payload.credentialId).toBe(9);
    expect(payload).not.toHaveProperty("clearCredential");
  });

  it("移出分组 → 发 clearGroup", () => {
    const payload = buildServerUpdatePayload(5, { ...BASE, groupId: "" }, BASE);
    expect(payload.clearGroup).toBe(true);
    expect(payload).not.toHaveProperty("groupId");
  });

  it("改环境 → 发 environment", () => {
    const payload = buildServerUpdatePayload(5, { ...BASE, environment: "DEV" }, BASE);
    expect(payload.environment).toBe("DEV");
  });

  it("⚠️ 「没动描述」与「清空描述」产生**不同**的请求体", () => {
    // 这两者如果产生相同的请求体，那么「只改名字」会静默删掉描述
    const untouched = buildServerUpdatePayload(5, { ...BASE, name: "x" }, BASE);
    const cleared = buildServerUpdatePayload(5, { ...BASE, name: "x", description: "" }, BASE);
    expect(untouched).not.toEqual(cleared);
    expect(cleared.clearDescription).toBe(true);
    expect(untouched).not.toHaveProperty("clearDescription");
  });
});

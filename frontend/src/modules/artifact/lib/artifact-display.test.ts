import { describe, expect, it } from "vitest";

import {
  artifactStatusTone,
  describeExpiry,
  describeRetention,
  expiredCountTone,
  formatArtifactStatus,
  formatKind,
  formatOciCoordinate,
  formatSize,
  shortChecksum,
} from "./artifact-display";
import type { Artifact } from "../types";

/**
 * M16 展示格式化的单测。
 *
 * ⚠️ 重点在**两处容易「看起来对」的取值**：
 * ① `OCI` 且 `sizeBytes = 0` 必须显示 `—`（不是 `0 B`）——
 *    坐标不带大小，`0 B` 会让用户以为镜像是空的；
 * ② 已过期的色调必须是 `warning` 而不是 `danger` —— 过期制品**仍可下载**，
 *    用 danger 会让用户以为它坏了。
 */
describe("artifact-display", () => {
  it("formatSize：B / KiB / MiB / GiB 四档", () => {
    expect(formatSize(512, "FILE")).toBe("512 B");
    expect(formatSize(1024, "FILE")).toBe("1 KiB");
    expect(formatSize(1536, "FILE")).toBe("1.5 KiB");
    expect(formatSize(1024 * 1024, "FILE")).toBe("1 MiB");
    expect(formatSize(3 * 1024 * 1024 + 512 * 1024, "FILE")).toBe("3.5 MiB");
    expect(formatSize(2 * 1024 * 1024 * 1024, "FILE")).toBe("2 GiB");
  });

  it("⚠️ OCI 且大小为 0 → —（不是 0 B）", () => {
    expect(formatSize(0, "OCI")).toBe("—");
    // 文件类 0 字节是合法的（空文件），照常显示
    expect(formatSize(0, "FILE")).toBe("0 B");
  });

  it("formatKind：FILE 显示具体格式，OCI 显示 OCI", () => {
    expect(formatKind("FILE", "JAR")).toBe("JAR");
    expect(formatKind("FILE", null)).toBe("—");
    expect(formatKind("OCI", null)).toBe("OCI");
  });

  it("formatArtifactStatus：两态 + 过期叠加", () => {
    expect(formatArtifactStatus("AVAILABLE", false)).toBe("正常");
    expect(formatArtifactStatus("AVAILABLE", true)).toBe("已过期");
    expect(formatArtifactStatus("DELETED", false)).toBe("已删除");
    // 已删除优先（即使 expired 位为真，也不该说「已过期」）
    expect(formatArtifactStatus("DELETED", true)).toBe("已删除");
  });

  it("⚠️ 已过期用 warning，不用 danger（过期仍可下载）", () => {
    expect(artifactStatusTone("AVAILABLE", true)).toBe("warning");
    expect(artifactStatusTone("AVAILABLE", false)).toBe("success");
    expect(artifactStatusTone("DELETED", true)).toBe("muted");
  });

  it("describeRetention：0 = 永久", () => {
    expect(describeRetention(0)).toBe("永久");
    expect(describeRetention(30)).toBe("30 天");
  });

  it("describeExpiry：只有过期时给提示，且说明「仍可下载」", () => {
    const artifact = { expired: false } as Artifact;
    expect(describeExpiry(artifact)).toBeNull();
    const expired = { expired: true } as Artifact;
    expect(describeExpiry(expired)).toContain("仍可下载");
  });

  it("shortChecksum：短形态且保留首尾", () => {
    const sha = "9f2c4d1e8b7a6350f1e2d3c4b5a69788796a5b4c3d2e1f001122334455667788";
    expect(shortChecksum(sha)).toBe("9f2c…7788");
    expect(shortChecksum("abc")).toBe("abc");
  });

  it("formatOciCoordinate：FILE 为 —，OCI 拼成单行", () => {
    const file = { kind: "FILE", ociRegistry: null } as unknown as Artifact;
    expect(formatOciCoordinate(file)).toBe("—");
    const oci = {
      kind: "OCI",
      ociRegistry: "harbor.example.com",
      ociProject: "app",
      ociRepository: "web",
      ociTag: "1.2.3",
    } as unknown as Artifact;
    expect(formatOciCoordinate(oci)).toBe("harbor.example.com/app/web:1.2.3");
  });

  it("expiredCountTone：>0 醒目", () => {
    expect(expiredCountTone(0)).toBe("muted");
    expect(expiredCountTone(3)).toBe("warning");
  });
});

/**
 * Nexora_TestCase 贡献给 M06 项目详情页的 Tab。
 *
 * ## `order: 80` 的取值理由（**注意与 `module.ts` 的 `order: 100` 不同**）
 *
 * 两个 `order` 是**不同的域**：
 *
 * | 位置 | 域 | 取值 |
 * |---|---|---|
 * | `module.ts` 的 `order` | **侧栏**顺序（必须与后端 `application.yml` 同值） | `100` |
 * | 本文件的 `order` | **项目详情页的 Tab** 顺序（只在 M06 容器内比较） | `80` |
 *
 * ## ⚠️ 2026-10-03 更正：本值曾是 `90`，与 M06 的「设置」**撞号**
 *
 * **实测**（逐个读 `frontend/src/modules/<模块>/` 下的 tab 定义文件）当前占用的 Tab `order`：
 *
 * | 模块 | Tab | order |
 * |---|---|---|
 * | M08 | 看板 | 5 |
 * | M06 | 概览 | 10 |
 * | M07 | 需求 | 20 |
 * | M08 | 缺陷 | 25 |
 * | M06 | 迭代 | 30 |
 * | M06 | 里程碑 | 40 |
 * | M06 | 成员 | 60 |
 * | M06 | 视图 | 70 |
 * | **M06** | **设置** | **90** |
 * | M09 | 测试用例 | ~~90~~ → **80** |
 *
 * **撞号的后果**：`resolveProjectTabs` 用的是 `sort((a, b) => a.order - b.order)`，
 * 而 JS 的 `sort` **是稳定的** → 同号时按 `REGISTERED_MODULES` 的声明顺序排。
 * 而 M06 排在 M09 **之前** → 实际顺序是「**设置 → 测试用例**」，
 * 即 **「设置」出现在中间**，而本文件的注释原写「`90` 排在最后」——
 * **那个意图没有实现**，且**不报错**。
 *
 * ⚠️ 本文件原先的注释还写着「M06 的既有 Tab 取值是 `5/10/20/25/30`」——
 * **那是过时的**（M06 现有 6 个 Tab，取值 `10/30/40/60/70/90`）。
 * 按过时的印象取值，就会撞上后加的那个。
 *
 * **采用 `80`**：它是空闲值，且仍排在「设置（90）」**之前** ——
 * 「设置」是项目详情页的**最后一个** Tab，这符合直觉。
 *
 * > **判据：跨模块的 `order` 必须「实测现有取值后再取」，不能按印象推。**
 * > 这与 M09 的 `module.ts` 曾把 `order` 推错（90 vs 实际 100）是**同一形态**，
 * > 只是这次错在「Tab 的 order」上。
 *
 * ## `requiresModule` 必须与后端模块名一致
 *
 * 后端 `application.yml` 里 M09 的模块名是 `testcase`。
 * 不一致的后果是：后端**禁用**了测试用例模块，而这个 Tab **仍然显示**，
 * 点进去一片空白——且**不报错**。
 */
import type { ProjectTab } from "@/app/module-registry";

import { TESTCASE_PERMISSIONS } from "./permissions";

/** 贡献给 M06 项目详情页的 Tab。 */
export const TESTCASE_TABS: ProjectTab[] = [
  {
    path: "testcases",
    label: "测试用例",
    permission: TESTCASE_PERMISSIONS.VIEW,
    requiresModule: "testcase",
    order: 80,
  },
];

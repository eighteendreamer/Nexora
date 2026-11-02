import { existsSync, readFileSync } from "node:fs";
import path from "node:path";

import { describe, expect, it } from "vitest";

/**
 * 文档一致性守卫：**「待办清单」不得把 `OPEN-DECISIONS.md` 已标完成的条目再列为待办**。
 *
 * ## ⚠️⚠️ 为什么需要它（2026-10-24 实测）
 *
 * 核对 `docs/` 时发现**两份「待拍板清单」全部过期**：
 *
 * | 文档 | 最后更新 | 实际状态 |
 * |---|---|---|
 * | `DECISIONS-NEEDED.md` | 2026-09-23 | 列的 **5 项（O-21/O-14/O-16/O-19/M13）全部已解决** |
 * | `CHECKLIST.md` | 2026-09-27 | 「需要你拍板 **11 条**」→ **11 条全部已完成**，其中 **4 处勾选状态过期** |
 *
 * 具体错法（逐条对照权威表 + 实测）：
 * - `O-21` 标 `[ ]`，实为**已实现并端到端验证**；
 * - `O-22` 标「**【未修】**」，**实测已修**（`ProjectAccessGuard.java` 动态拼「员工当前状态为 X」）；
 * - `O-25 遗留` / `O-32`（标题自带「【已修】」）**却没勾选**。
 *
 * ⇒ **照着这两份清单决策，会去拍已经解决的事。**
 *
 * ## 为什么这条规则值得写成守卫
 *
 * ⚠️ **「待办清单」是最高危的过期文档** —— 它不像设计文档那样读到时会被对照代码，
 * 而是**直接被当指令执行**。而「下游清单没跟着回写」是**系统性**的：
 * 权威表（`OPEN-DECISIONS.md` 首表）当时是**准确**的，问题只在下游没同步。
 *
 * ## 判据（两条，都可机械判定）
 *
 * 1. **清单里勾选状态不得自相矛盾**：`### [ ]` 的标题里**不许**出现「已修/已完成/已实现/已解决」
 *    （那说明它做完了却没勾）。
 * 2. **不得与权威表冲突**：`OPEN-DECISIONS.md` 首表标了 ✅/已实现/已完成/已解决的编号，
 *    在 `CHECKLIST.md` 的待拍板章节里**必须是 `[x]`**。
 *
 * ⚠️ 判据只覆盖**可机械判定**的部分。像「某条其实实现了但文档没写」这种需要读代码才能判的，
 * 本守卫管不了 —— 那要靠人定期复核（已写进两份文档的头部提示）。
 */

function findRepoRoot(): string {
  let dir = process.cwd();
  for (;;) {
    if (
      existsSync(path.join(dir, "backend")) &&
      existsSync(path.join(dir, "frontend")) &&
      existsSync(path.join(dir, "docs"))
    ) {
      return dir;
    }
    const parent = path.dirname(dir);
    if (parent === dir) {
      throw new Error(
        `未找到仓库根目录（从 ${process.cwd()} 向上未发现同时含 backend/ frontend/ docs/ 的目录）`,
      );
    }
    dir = parent;
  }
}

const ROOT = findRepoRoot();
const CHECKLIST = path.join(ROOT, "docs", "CHECKLIST.md");
const DECISIONS_NEEDED = path.join(ROOT, "docs", "DECISIONS-NEEDED.md");
const OPEN_DECISIONS = path.join(ROOT, "docs", "OPEN-DECISIONS.md");
const PENDING_COST = path.join(ROOT, "docs", "PENDING-DECISIONS-COST.md");
const HANDOFF = path.join(ROOT, "docs", "HANDOFF.md");

/**
 * 读文档，并**统一换行符为 LF**。
 *
 * ## ⚠️⚠️ 为什么必须归一化（2026-11-02 实测，代价是「守卫恒绿」）
 *
 * 仓库里这两份文档是 **CRLF**、其余是 LF：
 *
 * | 文档 | 换行符 |
 * |---|---|
 * | `HANDOFF.md` / `OPEN-DECISIONS.md` | **CRLF** |
 * | `CHECKLIST.md` / `PENDING-DECISIONS-COST.md` / `DECISIONS-NEEDED.md` | LF |
 *
 * 而 JS 正则里 **`.` 不匹配 `\r`**（也不匹配 `\n` / `\u2028` / `\u2029`）。
 * 于是 `^#{2,4}\s+(.+)$` 在 CRLF 的行上**一行都匹配不到** —— `(.+)` 跨不过行尾那个 `\r`。
 *
 * 后果不是报错，而是**守卫静默恒绿**：
 * `stalePendingSections` 在 `HANDOFF.md` 上永远返回 `[]`，
 * 而自检用例喂的是 LF 合成样本 ⇒ **自检也通过**。
 * 直到做变异（撤掉「已全部结案」标记）时它仍然绿，才暴露出来。
 *
 * ⇒ **「解析器出错时，症状长得像被测对象没问题」。**
 * 归一化放在**唯一的读入口**，比逐个正则加 `\r?` 可靠（漏一个就再静默一次）。
 */
function read(file: string): string {
  return readFileSync(file, "utf8").replace(/\r\n?/g, "\n");
}

/** `OPEN-DECISIONS.md` 首表里**已标完成**的编号集合。 */
function completedInHeaderTable(): Set<string> {
  const text = read(OPEN_DECISIONS);
  // ⚠️ 权威表在「## 零、已拍板」章节内 —— 用章节边界取，
  //    不能「取第一个二级标题之前」（那是文档标题区，一条数据都没有）。
  //    实测第一版就是这么错的，被自己的「解析到 >5 条」断言拦住。
  const start = text.indexOf("## 零、");
  const nextSection = text.indexOf("\n## ", start + 4);
  const header = start < 0 ? "" : text.slice(start, nextSection < 0 ? undefined : nextSection);
  const done = new Set<string>();
  for (const line of header.split("\n")) {
    if (!line.trimStart().startsWith("|")) {
      continue;
    }
    // 形如：`| **O-21** | ... | 已实现并端到端验证 |`
    const codeMatch = line.match(/\b(O-\d+)(?:\s*遗留)?\b/);
    if (!codeMatch) {
      continue;
    }
    if (/✅|已实现|已完成|已解决/.test(line)) {
      done.add(codeMatch[1]);
    }
  }
  return done;
}

/**
 * 主表里**处置列写了结案记录**的编号 —— 形如 `✅ **2026-10-31 已结案（采纳②）**`。
 *
 * ## ⚠️⚠️ 为什么必须补这一半（2026-11-01）
 *
 * O-58 ~ O-62 那批（以及 O-47/O-49/O-50/O-59/O-66/O-67）的结案记录**只写在主表**，
 * 首表（「## 零、已拍板」）里没有它们 —— 那是 2026-09-25 那一批的历史快照。
 * 于是本守卫此前**完全看不见**这批的结案状态，`PENDING-DECISIONS-COST.md`
 * 就一路把 O-58/O-59/O-60/O-61/O-62 报成「仍待拍板」，直到 2026-11-01 才被发现。
 *
 * ## ⚠️ 判据刻意收紧到「带日期的结案记录」
 *
 * 只认 `✅ **YYYY-MM-DD 已结案`，不认裸的「已结案」二字 —— 否则某条**仍未结案**的行
 * 只要提一句「（与 O-58 已结案同一手法）」，就会被判成自己也结案了，
 * 进而逼着下游清单写一句**假的**结案。**判据写宽会把守卫变成造假的推手。**
 */
function closedInDecisionTable(): Set<string> {
  const text = read(OPEN_DECISIONS);
  const done = new Set<string>();
  for (const line of text.split("\n")) {
    const trimmed = line.trimStart();
    if (!trimmed.startsWith("|")) {
      continue;
    }
    // 只认「第一格是 O 编号」的行 —— 这样拿到的就是**这一行自己的**编号
    const codeMatch = (trimmed.split("|")[1] ?? "").match(/O-\d+/);
    if (!codeMatch) {
      continue;
    }
    // ⚠️ 两个条件同时成立才算结案：出现「已结案」**且**出现日期。
    //    只认「已结案」二字的话，某条**仍未结案**的行只要提一句
    //    「（与 O-58 已结案同一手法）」，就会被判成自己也结案了，
    //    进而逼着下游清单写一句**假的**结案。**判据写宽会把守卫变成造假的推手。**
    //    ⚠️ 两种书写形态都存在于本仓库，都要认：
    //      `✅ **2026-10-31 已结案（采纳①）**` / `✅ **已结案（2026-11-01）**`
    if (trimmed.includes("已结案") && /\d{4}-\d{2}-\d{2}/.test(trimmed)) {
      done.add(codeMatch[0]);
    }
  }
  return done;
}

/** 全部「已完成」编号 —— 首表 + 主表两处来源的并集。 */
function completedCodes(): Set<string> {
  return new Set([...completedInHeaderTable(), ...closedInDecisionTable()]);
}

/** 主表（`| 编号 | 事项 | 现状 | 建议 |`）的一行。 */
interface DecisionRow {
  /** 文件内行号（1 起），报错时能直接跳过去。 */
  line: number;
  code: string;
  text: string;
}

/**
 * `OPEN-DECISIONS.md` 的**主表**（`## 二、功能性缺口` 下那张
 * `| 编号 | 事项 | 现状 | 建议 |`）的全部行。
 *
 * ⚠️ 必须**按表头定位**，不能「扫所有含 O 编号的表格行」：本文件里有 5 张不同的表
 * （首表 `| 编号 | 决定 | 备注 |`、索引表 `| 编号 | 两份来源 |`、
 * `| 编号 | 事项 | 已实现的选择 |`、`| 编号 | 事项 | 决策 | 日期 |`），
 * 它们的语义各不相同，混在一起判会把索引行误判成「状态不明」。
 */
function decisionTableRows(): DecisionRow[] {
  const lines = read(OPEN_DECISIONS).split("\n");
  const rows: DecisionRow[] = [];
  let inTable = false;
  lines.forEach((line, index) => {
    const trimmed = line.trimStart();
    if (!inTable) {
      if (/^\|\s*编号\s*\|\s*事项\s*\|\s*现状\s*\|/.test(trimmed)) {
        inTable = true;
      }
      return;
    }
    if (!trimmed.startsWith("|")) {
      inTable = false;
      return;
    }
    // 跳过分隔行 `|---|---|---|`
    if (/^\|[\s:|-]+\|$/.test(trimmed)) {
      return;
    }
    const codeMatch = (trimmed.split("|")[1] ?? "").match(/O-\d+/);
    if (codeMatch) {
      rows.push({ line: index + 1, code: codeMatch[0], text: trimmed });
    }
  });
  return rows;
}

/** 一行主表的收尾状态：已收尾 / 仍待定 / **判不出来**。 */
type RowState = "done" | "open" | "unknown" | "contradictory";

/**
 * 判定主表某一行的收尾状态。
 *
 * ## ⚠️⚠️ 为什么需要它（2026-11-01）
 *
 * 主表里有 **17 行同时**写着 `✅ 已结案` 和「**需要你定**」—— 因为结案记录是**追加在
 * 原描述后面**的，而原描述里的「需要你定」没人删。后果是：用 `grep "需要你定"` 找待办
 * （这是最自然的做法）会把**已经结案**的 12 条全部捞出来，本轮就是这么误判的。
 *
 * ⇒ 判据是「**两种状态不许同时成立**」：结案了就把「需要你定」改成「原待定（已结案）」。
 *
 * ## 判据刻意保守
 *
 * `done` 只认**行内出现 ✅** 或**第一格被划掉**（`~~`）；`open` 只认三个固定短语。
 * 都不认 ⇒ `unknown`（**这才是要报红的**：一条待决项既没说结了、也没说要你定，
 * 下一个人只能靠读整段代码去猜）。
 */
function rowState(row: DecisionRow): RowState {
  const firstCell = row.text.split("|")[1] ?? "";
  const done = row.text.includes("✅") || firstCell.includes("~~");
  const open = /需要你定|需要你选|需要你回/.test(row.text);
  if (done && open) {
    return "contradictory";
  }
  if (done) {
    return "done";
  }
  return open ? "open" : "unknown";
}

/** 从一段文本里抓出提到的 O 编号（去重，保持出现顺序）。 */
function codesIn(text: string): string[] {
  return [...new Set([...text.matchAll(/\bO-\d+\b/g)].map((m) => m[0]))];
}

/**
 * 找出「声称还有待拍板、但点名的编号**全部**已结案」的行。
 *
 * ⚠️ 抽成纯函数是为了**成对验证它自己**：真实文档修好之后这类行会变成 0 条，
 * 「0 条坏行」对空输入**恒真** —— 必须另有用例喂一段合成的坏样本，证明它真能报红。
 *
 * ## ⚠️ 代码块内的行**不参与**判定
 *
 * 文档里「引用旧原文」是正当行为（例如「本文件此前就停在这句话上：」后面贴旧文），
 * 而引用里**必然**含「仍待拍板」四个字。若不排除，写历史说明就会被判红 ——
 * 那会逼着人**删掉历史**（最坏的结果：下一个人又踩同一个坑）。
 *
 * 机械边界是「**引用原文一律放 fenced code block**」：块内是引文，块外是陈述。
 * 这不是启发式（不猜「此前 / 原文」这类词），而是**可判定的语法边界** ——
 * 第一版没做这件事，实测被自己写的引用行判红。
 */
function stalePendingLines(text: string, done: Set<string>): string[] {
  const bad: string[] = [];
  let inFence = false;
  // ⚠️ 纯函数也要自己归一化 —— 自检样本可能是 CRLF（见 `read()` 的注释）
  for (const line of text.replace(/\r\n?/g, "\n").split("\n")) {
    // ⚠️ 先剥掉引用前缀（`>`）再判 —— 引用块里的代码块是 `> ```text`，
    //    第一版没剥，于是「blockquote 里的 fence」完全没被识别，
    //    引文照样被判红（症状：报的就是那句引文，且看起来像没修）。
    const bare = line.replace(/^\s*(?:>\s*)+/, "");
    if (bare.startsWith("```")) {
      inFence = !inFence;
      continue;
    }
    if (inFence) {
      continue;
    }
    if (!/仍待拍板|等待拍板|仍待决/.test(bare)) {
      continue;
    }
    const codes = codesIn(bare);
    if (codes.length > 0 && codes.every((code) => done.has(code))) {
      bad.push(bare.trim().slice(0, 120));
    }
  }
  return bad;
}

/** `PENDING-DECISIONS-COST.md` 的「一句话总览」表格行（`| 编号 | 推荐方案 | 代价 | 风险 |`）。 */
function pendingCostOverviewRows(): { code: string; line: string }[] {
  const text = read(PENDING_COST);
  const start = text.indexOf("## 一句话总览");
  const rows: { code: string; line: string }[] = [];
  if (start < 0) {
    return rows;
  }
  for (const line of text.slice(start).split("\n")) {
    const trimmed = line.trimStart();
    if (!trimmed.startsWith("|")) {
      continue;
    }
    // 只认「第一格是 O 编号」的行 —— 表头 `| 编号 |` 与分隔行自然被排除
    const cell = trimmed.split("|")[1] ?? "";
    const codeMatch = cell.match(/O-\d+/);
    if (codeMatch) {
      rows.push({ code: codeMatch[0], line: trimmed });
    }
  }
  return rows;
}

/**
 * 找出「**章节标题声称还有待办**、但节内点名的编号**全部**已结案」的章节。
 *
 * ## ⚠️⚠️ 为什么需要这一条（2026-11-02）
 *
 * `HANDOFF.md` §五「遗留清单」写于 **2026-10-10**，至今仍挂着两个小标题：
 *
 * ```text
 * ### 待你拍板（14 项）        → 节内点名 O-49 / O-50 / O-56 / O-57 / O-14，全部已结案
 * ### 已发现但未修             → 节内点名 O-33 / O-28 / O-25 / O-19 / O-1 / O-2，全部已结案
 * ```
 *
 * 也就是说**整节 20 条没有一条还卡事**，但它读起来像一份待办。
 * 而上一轮已经给 `PENDING-DECISIONS-COST.md` 加过同类守卫 —— **`HANDOFF.md` 不在范围内**，
 * 所以没被拦住。**「加了一条守卫」不等于「这一类都守住了」。**
 *
 * ## 为什么判据落在「标题」而不是「行」
 *
 * `PENDING-DECISIONS-COST.md` 那边坏在**行**（表格里逐条写着「仍待拍板」）；
 * 这份坏在**章节标题**（`### 待你拍板（14 项）`），而表格行本身只有「事项 / 为什么需要你定」，
 * 不含任何待办措辞 —— 按行判会一条都抓不到。**同一个毛病，两份文档的形态不同。**
 *
 * ## 解除条件（成对，缺一不可）
 *
 * 标题里只要出现 `已结案 / 已全部结案 / 历史存档 / 过期 / 勿当待办` 之一，就**不再判红**。
 * 这是有意的：判据的目的不是「让标题里不能出现待办词」，而是「**别让读者以为还有活没干**」。
 * 标了「已全部结案（历史存档）」的章节保留原文是有价值的（下一个人能看到当时怎么想的）。
 *
 * ⚠️ 但**不许**只写「历史」二字就豁免 —— 那太容易顺手加上去。
 */
function stalePendingSections(text: string, done: Set<string>): string[] {
  // ⚠️ 纯函数也要自己归一化 —— 否则自检（LF 样本）通过、真实文档（CRLF）恒绿
  const lines = text.replace(/\r\n?/g, "\n").split("\n");
  const bad: string[] = [];
  const PENDING_TITLE = /待你拍板|待拍板|已发现但未修|需要你定/;
  const RELEASED = /已结案|已全部结案|历史存档|过期|勿当待办/;
  let inFence = false;

  for (let i = 0; i < lines.length; i += 1) {
    // ⚠️ 外层也必须跟踪代码块 —— 引文里写的 `### 待你拍板` 不是「现在的章节标题」。
    //    第一版漏了这个状态，自检用例当场报红（「把代码块里的引文当成现在的章节标题」）。
    const bareLine = lines[i].replace(/^\s*(?:>\s*)+/, "");
    if (bareLine.startsWith("```")) {
      inFence = !inFence;
      continue;
    }
    if (inFence) {
      continue;
    }
    const heading = bareLine.match(/^(#{2,4})\s+(.+)$/);
    if (!heading) {
      continue;
    }
    const [, hashes, title] = heading;
    if (!PENDING_TITLE.test(title) || RELEASED.test(title)) {
      continue;
    }
    // 节范围：到下一个**同级或更高级**标题为止（子标题仍在节内）
    const level = hashes.length;
    const body: string[] = [];
    let fence = false;
    for (let j = i + 1; j < lines.length; j += 1) {
      const bare = lines[j].replace(/^\s*(?:>\s*)+/, "");
      if (bare.startsWith("```")) {
        fence = !fence;
        continue;
      }
      if (fence) {
        continue;
      }
      const next = bare.match(/^(#{1,6})\s+/);
      if (next && next[1].length <= level) {
        break;
      }
      body.push(bare);
    }
    const codes = codesIn(body.join("\n"));
    if (codes.length > 0 && codes.every((code) => done.has(code))) {
      bad.push(
        `第 ${i + 1} 行「${title.trim().slice(0, 60)}」→ 节内 ${codes.join("、")} 全部已结案`,
      );
    }
  }
  return bad;
}

describe("文档一致性守卫（待办清单不得过期）", () => {
  it("防假绿：能解析到权威表的已完成条目", () => {
    const done = completedCodes();
    // ⚠️ 先断言「真的解析到了」—— 正则写错时 0 条，而「没有冲突」对空集合恒真
    expect(done.size, "权威表解析到 0 条已完成 —— 解析写错了？这道守卫会静默变绿").toBeGreaterThan(
      5,
    );
    expect(done.has("O-21"), "O-21 应被解析为已完成").toBe(true);
  });

  it("防假绿：主表里的「✅ **日期 已结案」也能解析到（O-58~O-62 只在这里）", () => {
    const closed = closedInDecisionTable();
    expect(
      closed.size,
      "主表解析到 0 条已结案 —— O-58~O-62 的结案记录只在主表，漏了它们下游清单就永远拦不住",
    ).toBeGreaterThan(5);
    // 成对锚点 ①：首表**没有** O-58（它是 2026-10-31 才结案的）—— 这正是补这一半的理由
    expect(completedInHeaderTable().has("O-58"), "首表不该有 O-58（那是 9-25 的历史快照）").toBe(
      false,
    );
    expect(closed.has("O-58"), "O-58 应被主表解析为已结案").toBe(true);
    // 成对锚点 ②：另一条同批结案的，防止只匹配到某一个
    expect(closed.has("O-62"), "O-62 应被主表解析为已结案").toBe(true);
  });

  it("⚠️ 判据自检：stalePendingLines 真的会报红（不是恒返回空数组）", () => {
    const done = new Set(["O-58", "O-59"]);
    // 正向：点名的**全部**已结案 ⇒ 这条「仍待拍板」是过期陈述
    expect(
      stalePendingLines("> 剩余 **O-58 / O-59** 仍待拍板。", done),
      "把已结案的编号说成「仍待拍板」却判成没问题 —— 判据失效",
    ).toHaveLength(1);
    // 反向 ①：只要有一条**真的**还没结案，这行就没错
    expect(
      stalePendingLines("> 剩余 O-58 / O-70 仍待拍板。", done),
      "还有 O-70 待决时把这行判成过期 —— 会逼人删掉一条真实待办",
    ).toEqual([]);
    // 反向 ②：没提任何编号的行不该被这条规则误伤
    expect(stalePendingLines("> 仍待拍板的事项见下表。", done)).toEqual([]);
    // 反向 ③：**代码块里**的引文不算「现在的陈述」—— 否则写历史说明就会被判红，
    //          而正确反应会是删掉历史（下一个人又踩同一个坑）
    expect(
      stalePendingLines(
        "此前就停在这句话上：\n\n```text\n剩余 O-58 / O-59 仍待拍板。\n```\n",
        done,
      ),
      "把代码块里的**引文**当成现在的陈述 —— 会逼人删掉历史说明",
    ).toEqual([]);
  });

  it("⚠️ PENDING-DECISIONS-COST：总览表里已结案的编号必须划掉或标 ✅", () => {
    const rows = pendingCostOverviewRows();
    // ⚠️ 防假绿锚点：解析到 0 行时下面「没有坏行」恒真
    expect(rows.length, "总览表一行都没解析到 —— 章节标题或表格形态变了？").toBeGreaterThan(8);

    const done = completedCodes();
    const stale = rows
      .filter(({ code, line }) => done.has(code) && !/~~|✅|已结案|已完成/.test(line))
      .map(({ code }) => code);
    expect(
      stale,
      `⚠️ 这些编号在 OPEN-DECISIONS.md 里已结案，但总览表仍当待拍板列着：${stale.join("、")}` +
        "\n⇒ 照着这张表决策会去拍**已经解决**的事（这正是 2026-11-01 发现的问题）。",
    ).toEqual([]);
  });

  it("⚠️ PENDING-DECISIONS-COST：头部不得把已结案的编号说成「仍待拍板」", () => {
    const stale = stalePendingLines(read(PENDING_COST), completedCodes());
    expect(
      stale,
      `⚠️ 这些行声称还有待拍板项，但点名的编号全部已结案：\n${stale.join("\n")}`,
    ).toEqual([]);
  });

  it("⚠️ HANDOFF：遗留清单章节不得把已结案的编号当待办", () => {
    const stale = stalePendingSections(read(HANDOFF), completedCodes());
    expect(
      stale,
      "⚠️ 这些章节标题声称还有待办，但节内点名的编号**全部已结案**：\n" +
        `${stale.join("\n")}\n` +
        "⇒ 照着它排期会去干**已经干完**的事。修法二选一：\n" +
        "  ① 把标题改成「~~待你拍板~~ 已全部结案（历史存档）」（保留原文，标清状态）；\n" +
        "  ② 若节内还有真待办，就把没结案的那条也列进去（判据是「**全部**已结案」才红）。",
    ).toEqual([]);
  });

  it("⚠️ 判据自检：stalePendingSections 四个方向都要判对", () => {
    const done = new Set(["O-58", "O-59"]);
    // 正向：标题说待办 + 节内编号全部已结案 ⇒ 红
    expect(
      stalePendingSections("### 待你拍板（2 项）\n\n| O-58 | 甲 |\n| O-59 | 乙 |\n", done),
      "整节都已结案却判成没问题 —— 这条守卫是恒绿的",
    ).toHaveLength(1);
    // 反向 ①：节内还有一条**真的**没结案 ⇒ 不红（否则会逼人删掉一条真实待办）
    expect(
      stalePendingSections("### 待你拍板\n\n| O-58 | 甲 |\n| O-70 | 乙 |\n", done),
      "还有 O-70 真待决时判红 —— 会逼人删掉真实待办",
    ).toEqual([]);
    // 反向 ②：标题已标解除 ⇒ 不红（保留历史原文是正当的）
    expect(
      stalePendingSections("### ~~待你拍板~~ 已全部结案（历史存档）\n\n| O-58 | 甲 |\n", done),
      "标了「已全部结案」还判红 —— 会逼人删掉历史",
    ).toEqual([]);
    // 反向 ③：代码块里的引用不算现在的陈述
    expect(
      stalePendingSections("```text\n### 待你拍板\n| O-58 | 甲 |\n```\n", done),
      "把代码块里的引文当成现在的章节标题",
    ).toEqual([]);
    // 反向 ④：子标题不得截断父章节 —— `### 待你拍板` 下面的 `#### 子项` 仍在节内
    expect(
      stalePendingSections("### 待你拍板\n\n#### 细项\n\n| O-58 | 甲 |\n", done),
      "子标题把父章节截断了 —— 节内的编号会被漏掉，判据静默变绿",
    ).toHaveLength(1);
    // 反向 ⑤（⚠️ 2026-11-02 实测踩到）：**CRLF 与 LF 必须判得一样**。
    //    `.` 不匹配 `\r`，`(.+)$` 在 CRLF 上一条都匹配不到 ⇒ 整个判据恒绿。
    //    而 `HANDOFF.md` 正是 CRLF —— 第一版就是在这里静默失效的。
    const lf = "### 待你拍板（2 项）\n\n| O-58 | 甲 |\n| O-59 | 乙 |\n";
    const crlf = lf.replace(/\n/g, "\r\n");
    expect(
      stalePendingSections(crlf, done),
      "CRLF 文档判成 0 条 —— 换行符把判据废掉了（`HANDOFF.md` 就是 CRLF，这条不守就是恒绿）",
    ).toHaveLength(stalePendingSections(lf, done).length);
    expect(stalePendingSections(crlf, done)).toHaveLength(1);
  });

  it("⚠️ 主表每行必须能判定「已收尾 / 仍待定」，不许两种状态同时成立", () => {
    const rows = decisionTableRows();
    // ⚠️ 防假绿：按表头定位失败时 rows 为空，「没有坏行」恒真
    expect(rows.length, "主表一行都没解析到 —— 表头形态变了？这条守卫会静默变绿").toBeGreaterThan(
      25,
    );

    const contradictory = rows
      .filter((row) => rowState(row) === "contradictory")
      .map((row) => `第 ${row.line} 行 ${row.code}`);
    expect(
      contradictory,
      "⚠️ 这些行**同时**写着「✅ 已结案」和「需要你定」 —— 结案记录是追加在原描述后面的，" +
        "而原描述里的「需要你定」没人删。\n" +
        "⇒ 用 `grep 需要你定` 找待办会把**已经结案**的条目全部捞出来（本轮就是这么误判的）。\n" +
        "修法：把「需要你定」改成「原待定（已结案）」，保留历史但不误导：\n" +
        contradictory.join("\n"),
    ).toEqual([]);

    const unknown = rows
      .filter((row) => rowState(row) === "unknown")
      .map((row) => `第 ${row.line} 行 ${row.code}`);
    expect(
      unknown,
      "⚠️ 这些行既没说结案、也没说要你定 —— 下一个人只能读整段代码去猜它到底还卡不卡事：\n" +
        unknown.join("\n"),
    ).toEqual([]);
  });

  it("⚠️ 判据自检：rowState 三个方向都要判对（不是恒返回 done）", () => {
    const mk = (text: string): DecisionRow => ({ line: 1, code: "O-99", text });
    // 已收尾：✅ 或第一格划掉
    expect(rowState(mk("| **O-99** | 事 | ✅ 已修（2026-10-01） | 说明 |"))).toBe("done");
    expect(rowState(mk("| ~~**O-99**~~ | 事 | 已修 | 说明 |"))).toBe("done");
    // 仍待定
    expect(rowState(mk("| **O-99** | 事 | 现状 | 需要你定：① / ② |"))).toBe("open");
    // ⚠️ 两种同时出现 —— 这才是最危险的形态（看着结案了，grep 却是待办）
    expect(
      rowState(mk("| **O-99** | 事 | 现状 | ✅ 已结案（2026-10-01）。需要你定：① / ② |")),
      "同时有结案与待定时判成了 done —— 正是本轮误判的形态，判据必须抓住它",
    ).toBe("contradictory");
    // 都没有 ⇒ 状态不明
    expect(rowState(mk("| **O-99** | 事 | 现状 | 建议做点什么 |"))).toBe("unknown");
  });

  it("⚠️ CHECKLIST：未勾选的条目不许自称「已修/已完成/已实现/已解决」", () => {
    const lines = read(CHECKLIST).split("\n");
    const bad: string[] = [];
    for (const line of lines) {
      const match = line.match(/^###\s+\[( |x)\]\s+(\d+)\..*$/);
      if (!match || match[1] === "x") {
        continue;
      }
      if (/已修|已完成|已实现|已解决|✅/.test(line)) {
        bad.push(`第 ${match[2]} 项：${line.trim().slice(0, 90)}`);
      }
    }
    expect(
      bad,
      `⚠️ 这些条目**做完了却没勾选** —— 会让下一个人重复确认：\n${bad.join("\n")}`,
    ).toEqual([]);
  });

  it("⚠️ CHECKLIST：权威表已完成的编号，这里必须是 [x]", () => {
    const done = completedCodes();
    const text = read(CHECKLIST);
    // 只扫「需要你拍板」章节
    const start = text.indexOf("## 一、");
    const end = text.indexOf("\n## ", start + 4);
    const section = text.slice(start, end < 0 ? undefined : end);

    const notTicked: string[] = [];
    for (const match of section.matchAll(/^###\s+\[( |x)\]\s+(\d+)\.\s*(O-\d+)/gm)) {
      const [, tick, index, code] = match;
      if (tick !== "x" && done.has(code)) {
        notTicked.push(`第 ${index} 项 ${code}`);
      }
    }
    expect(
      notTicked,
      `⚠️ 权威表已标完成，但这份清单仍列为待拍板：${notTicked.join("、")}` +
        "\n⇒ 照着它决策会去拍**已经解决**的事。",
    ).toEqual([]);
  });

  it("⚠️ DECISIONS-NEEDED：整份文档若已全部完成，必须带头部警示", () => {
    const text = read(DECISIONS_NEEDED);
    const done = completedCodes();
    // 抓出该文档提到的 O 编号
    const mentioned = new Set([...text.matchAll(/\bO-\d+\b/g)].map((m) => m[0]));
    const allDone = mentioned.size > 0 && [...mentioned].every((code) => done.has(code));
    if (allDone) {
      expect(
        /已过期|历史存档|勿当待办/.test(text.slice(0, 1200)),
        "⚠️ 这份「待拍板清单」提到的编号**全部已完成**，但头部没有过期警示 —— " +
          "照着它决策会去拍已经解决的事",
      ).toBe(true);
    }
  });
});

package com.nexora.ai.domain.model;

/**
 * 分析结论的种类（§32 的「输出 5 项」—— 逐条对应）。
 *
 * <p>⚠️ 这 5 个值是**给模型看的目标枚举**，也是**前端分色的依据**：
 * 前端的 `describeFindingKind` 必须覆盖全部 5 个（漏一个 = 页面上一个空白标签，`09` 2242）。
 *
 * <p>⚠️ 库层**管不了**它（`findings` 是 jsonb 数组，数组内元素的值域无法用 CHECK 表达）→
 * 靠领域层 `AnalysisFinding` 的构造器 + `JsonContract` 的枚举校验（`02` §六）。
 */
public enum FindingKind {

    /** 异常：发生了什么不寻常的事。 */
    ANOMALY,

    /** 根因：为什么。 */
    ROOT_CAUSE,

    /** 建议：可以怎么改（**建议**，不是动作）。 */
    RECOMMENDATION,

    /** 风险：如果不处理会怎样。 */
    RISK,

    /** 建议动作：具体做什么（⚠️ **平台不会自动执行** —— `01` D2203）。 */
    SUGGESTED_ACTION
}

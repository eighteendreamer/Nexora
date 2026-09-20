package com.nexora.project.domain.model;

/**
 * 项目视图的布局形态。
 *
 * <p>取值与库层 {@code ck_project_view_layout} 一致。
 *
 * <p><strong>为什么把 {@code layout} 提为独立枚举列，而不是塞进筛选条件 JSON</strong>：
 * 参考实现 Plane 把 {@code layout} 放在 {@code display_filters} JSON 里（没有独立列），
 * 本模块选择独立列，因为它能被库层 CHECK 约束、也能被查询——「布局」是视图的
 * 一等属性而不是筛选条件的一部分。这是对参考实现的<strong>有意改进</strong>，
 * 不是照搬（见 {@code 08-reference-projects.md} P2）。
 *
 * <p><strong>筛选条件本身（{@link ViewFilter}）刻意不解析</strong>：
 * 它的字段来自 M08 的任务 / 缺陷模型，M06 解析它就等于依赖 M08。
 */
public enum ViewLayout {

    /** 列表。 */
    LIST,

    /** 看板。 */
    BOARD,

    /** 日历。 */
    CALENDAR,

    /** 时间线。 */
    TIMELINE,

    /** 表格。 */
    TABLE
}

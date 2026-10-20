package com.nexora.report.domain;

import com.nexora.core.common.exception.NexoraError;
import org.springframework.http.HttpStatus;

/**
 * Nexora_Report 的错误码（{@code 04-api-contract.md} §四 的落点，**恰好 22 个**）。
 *
 * <h2>HTTP 状态的选取原则</h2>
 * <ul>
 *   <li>{@code 400} —— <strong>请求写错了</strong>（形状 / 配置不搭 / 缺参数 / 未校验）；</li>
 *   <li>{@code 404} —— 不存在<strong>或不属于本租户</strong>（⚠️ <strong>刻意不区分</strong>）；</li>
 *   <li>{@code 409} —— 状态冲突（重名 / 被引用 / 乐观锁 / 已删除）；</li>
 *   <li>{@code 502} —— <strong>平台缺模块</strong>（M17 未启用）—— 用户改不了。</li>
 * </ul>
 *
 * <h2>⚠️ 不做成错误码的三件事</h2>
 * <ol>
 *   <li><strong>聚合被截断</strong> → {@code truncated} 标志（正常）；</li>
 *   <li><strong>有非数字被跳过</strong> → {@code skippedRows} 计数（正常但要说）；</li>
 *   <li><strong>数据集没有参数</strong> → 正常。</li>
 * </ol>
 */
public enum ReportErrorCode implements NexoraError {

    // ── 数据集（4 码）──────────────────────────────────────────
    /** 数据集不存在（或不属于本租户 —— **刻意不区分**）。 */
    REPORT_DATASET_NOT_FOUND("REPORT_DATASET_NOT_FOUND", "数据集不存在", HttpStatus.NOT_FOUND),
    /** 租户内数据集重名。 */
    REPORT_DATASET_NAME_DUPLICATE(
            "REPORT_DATASET_NAME_DUPLICATE", "已存在同名数据集", HttpStatus.CONFLICT),
    /** 未校验就渲染（列快照缺失，无法判断列是否存在）。 */
    REPORT_DATASET_NOT_VALIDATED(
            "REPORT_DATASET_NOT_VALIDATED", "数据集尚未校验 —— 请先点「校验」再渲染",
            HttpStatus.BAD_REQUEST),
    /** 删还有图表引用的数据集。 */
    REPORT_DATASET_IN_USE(
            "REPORT_DATASET_IN_USE", "该数据集仍被图表引用（请先删除或改指向那些图表）",
            HttpStatus.CONFLICT),

    // ── 图表 / 看板（4 码）────────────────────────────────────
    /** 图表不存在。 */
    REPORT_CHART_NOT_FOUND("REPORT_CHART_NOT_FOUND", "图表不存在", HttpStatus.NOT_FOUND),
    /** 图表重名。 */
    REPORT_CHART_NAME_DUPLICATE("REPORT_CHART_NAME_DUPLICATE", "已存在同名图表", HttpStatus.CONFLICT),
    /** 看板不存在。 */
    REPORT_DASHBOARD_NOT_FOUND("REPORT_DASHBOARD_NOT_FOUND", "看板不存在", HttpStatus.NOT_FOUND),
    /** 看板重名。 */
    REPORT_DASHBOARD_NAME_DUPLICATE(
            "REPORT_DASHBOARD_NAME_DUPLICATE", "已存在同名看板", HttpStatus.CONFLICT),

    // ── 状态（3 码）────────────────────────────────────────────
    /** 看板引用了不存在 / 已删的图表。 */
    REPORT_DASHBOARD_ITEM_INVALID(
            "REPORT_DASHBOARD_ITEM_INVALID", "看板里引用了不存在或已删除的图表",
            HttpStatus.BAD_REQUEST),
    /** 乐观锁冲突。 */
    REPORT_VERSION_CONFLICT(
            "REPORT_VERSION_CONFLICT", "数据已被他人修改（刷新后重试）", HttpStatus.CONFLICT),
    /** 对已删除对象再删。 */
    REPORT_ALREADY_DELETED("REPORT_ALREADY_DELETED", "该对象已被删除", HttpStatus.CONFLICT),

    // ── 形状（8 码）────────────────────────────────────────────
    /** 名字形状非法。 */
    REPORT_NAME_INVALID(
            "REPORT_NAME_INVALID", "名称不合法（非空、≤64 字符、无控制字符）", HttpStatus.BAD_REQUEST),
    /** SQL 形状非法（空 / 超 20000 / 含 NUL）。 */
    REPORT_SQL_INVALID(
            "REPORT_SQL_INVALID", "SQL 不合法（非空、≤20000 字符、不得含 NUL）", HttpStatus.BAD_REQUEST),
    /** 参数定义非法。 */
    REPORT_PARAMETER_INVALID(
            "REPORT_PARAMETER_INVALID",
            "参数定义不合法（名字须匹配 [A-Za-z_][A-Za-z0-9_]*、类型 TEXT/NUMBER、不得重名、最多 20 个）",
            HttpStatus.BAD_REQUEST),
    /** 运行时缺参数值。 */
    REPORT_PARAMETER_MISSING(
            "REPORT_PARAMETER_MISSING", "缺少必填参数的取值", HttpStatus.BAD_REQUEST),
    /** 度量 / 图表选项非法。 */
    REPORT_METRIC_INVALID(
            "REPORT_METRIC_INVALID", "度量配置不合法（1–5 个、聚合限 SUM/AVG/COUNT/MIN/MAX）",
            HttpStatus.BAD_REQUEST),
    /** 度量列不是数字列。 */
    REPORT_METRIC_NOT_NUMERIC(
            "REPORT_METRIC_NOT_NUMERIC", "度量字段必须是数字列（目标库给的类型不是 NUMBER）",
            HttpStatus.BAD_REQUEST),
    /** 图表类型不在 8 种 / 类型与配置不搭。 */
    // ⚠️ message **必须是单个字面量**：O-33 文案守卫用正则解析枚举
    //    （`("CODE", "message", HttpStatus.`），字符串拼接会让它**静默漏掉**这个码 ——
    //    表现为「前端映射里的码在后端不存在」这种假报（2026-10-20 实测踩到）。
    REPORT_CHART_TYPE_INVALID(
            "REPORT_CHART_TYPE_INVALID",
            "图表类型不合法，或与维度 / 度量的数量不搭（搭配表见接口文档）",
            HttpStatus.BAD_REQUEST),
    /** 维度 / 度量引用的列不在列快照里。 */
    REPORT_COLUMN_NOT_FOUND(
            "REPORT_COLUMN_NOT_FOUND", "引用的列不在数据集的列快照里（数据集可能改过 SQL）",
            HttpStatus.BAD_REQUEST),

    // ── 布局与依赖（3 码）──────────────────────────────────────
    /** 网格布局越界 / 图表重复。 */
    REPORT_LAYOUT_INVALID(
            "REPORT_LAYOUT_INVALID",
            "布局不合法（12 列网格：x∈[0,11]、w∈[1,12]、x+w≤12、同一图表不得重复）",
            HttpStatus.BAD_REQUEST),
    /** connectionId 在 M17 不存在（门面返回空）。 */
    REPORT_CONNECTION_NOT_FOUND(
            "REPORT_CONNECTION_NOT_FOUND", "数据库连接不存在或不属于本租户", HttpStatus.NOT_FOUND),
    /** M17 模块缺失（平台侧问题）。 */
    REPORT_DATABASE_UNAVAILABLE(
            "REPORT_DATABASE_UNAVAILABLE", "数据库模块当前不可用（平台侧问题，请联系管理员）",
            HttpStatus.BAD_GATEWAY);

    private final String code;

    private final String defaultMessage;

    private final HttpStatus httpStatus;

    ReportErrorCode(String code, String defaultMessage, HttpStatus httpStatus) {
        this.code = code;
        this.defaultMessage = defaultMessage;
        this.httpStatus = httpStatus;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return defaultMessage;
    }

    @Override
    public HttpStatus httpStatus() {
        return httpStatus;
    }
}

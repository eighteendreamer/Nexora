package com.nexora.audit.domain;

import com.nexora.core.common.exception.NexoraError;
import org.springframework.http.HttpStatus;

/**
 * Nexora_Audit 模块错误码。
 *
 * <p>对应 {@code 04-api-contract.md} §1.4。定义在本模块而非堆进
 * {@code Nexora_Core.ErrorCode}，避免平台通用错误码枚举被各业务模块持续污染
 * （AGENTS.md：不把 Common 变成业务垃圾桶）。
 *
 * <p><strong>{@code AUDIT_QUERY_TIME_RANGE_REQUIRED} 是本模块最重要的错误码</strong>：
 * 它把「分区表必须带分区键查询」这条性能纪律变成了<strong>契约</strong>
 * （{@code 01-module-design.md} §6.2）。没有它，第一个不带时间范围的查询
 * 就会变成「偶尔很慢」的谜题，而随着分区数增长会变成必然打满 IO。
 *
 * <p>其余几个（{@code AUDIT_ACTION_INVALID} / {@code AUDIT_RECORD_INVALID} /
 * {@code AUDIT_ARCHIVE_EXPORT_FAILED} 等）是**领域不变式与归档流程**用的内部错误码：
 * 它们正常不该出现在 API 响应里（写入路径按契约不抛异常，失败会降级为日志 + 指标），
 * 但必须存在——否则领域层就只能靠 {@code IllegalStateException} 表达，
 * 而那种异常在统一响应里会退化成 500 且没有业务码。
 */
public enum AuditErrorCode implements NexoraError {

    /** 查询未带时间范围（分区表纪律）。 */
    AUDIT_QUERY_TIME_RANGE_REQUIRED(
            "AUDIT_QUERY_TIME_RANGE_REQUIRED", "查询必须带时间范围", HttpStatus.BAD_REQUEST),

    /** 起始时间晚于结束时间。 */
    AUDIT_QUERY_TIME_RANGE_INVALID(
            "AUDIT_QUERY_TIME_RANGE_INVALID", "起始时间不能晚于结束时间", HttpStatus.BAD_REQUEST),

    /** 时间窗口超过上限。 */
    AUDIT_QUERY_TIME_RANGE_TOO_WIDE(
            "AUDIT_QUERY_TIME_RANGE_TOO_WIDE", "时间窗口超过上限，请缩小范围", HttpStatus.BAD_REQUEST),

    /** 分页参数非法。 */
    AUDIT_QUERY_PAGE_INVALID("AUDIT_QUERY_PAGE_INVALID", "分页参数非法", HttpStatus.BAD_REQUEST),

    /** 审计记录不存在（或不属于当前租户）。 */
    AUDIT_RECORD_NOT_FOUND("AUDIT_RECORD_NOT_FOUND", "审计记录不存在", HttpStatus.NOT_FOUND),

    /** 动作标识格式非法。 */
    AUDIT_ACTION_INVALID("AUDIT_ACTION_INVALID", "动作标识格式非法", HttpStatus.BAD_REQUEST),

    /** 审计记录不满足领域不变式。 */
    AUDIT_RECORD_INVALID("AUDIT_RECORD_INVALID", "审计记录不满足不变式", HttpStatus.BAD_REQUEST),

    /** 审计说明超长（归一应已截断，走到这里说明归一有漏）。 */
    AUDIT_DETAIL_TOO_LONG("AUDIT_DETAIL_TOO_LONG", "审计说明超过长度上限", HttpStatus.BAD_REQUEST),

    /** 租户标识非法（防御性，正常不可达）。 */
    AUDIT_TENANT_INVALID("AUDIT_TENANT_INVALID", "租户标识非法", HttpStatus.BAD_REQUEST),

    /** 需要平台级作用域才能查询平台级 / 跨租户审计。 */
    AUDIT_PLATFORM_SCOPE_REQUIRED(
            "AUDIT_PLATFORM_SCOPE_REQUIRED", "需要平台级权限才能查询跨租户审计", HttpStatus.FORBIDDEN),

    /** 导出结果超过单次行数上限。 */
    AUDIT_EXPORT_ROW_LIMIT_EXCEEDED(
            "AUDIT_EXPORT_ROW_LIMIT_EXCEEDED", "导出结果超过单次上限，请缩小时间范围",
            HttpStatus.BAD_REQUEST),

    /** 导出结果超过单次字节上限。 */
    AUDIT_EXPORT_SIZE_LIMIT_EXCEEDED(
            "AUDIT_EXPORT_SIZE_LIMIT_EXCEEDED", "导出结果超过单次字节上限，请缩小时间范围",
            HttpStatus.BAD_REQUEST),

    /** 导出需二次确认（数据外带）。 */
    AUDIT_EXPORT_NOT_CONFIRMED(
            "AUDIT_EXPORT_NOT_CONFIRMED", "导出审计数据需二次确认", HttpStatus.PRECONDITION_REQUIRED),

    /** 归档分区名格式非法。 */
    AUDIT_ARCHIVE_PARTITION_INVALID(
            "AUDIT_ARCHIVE_PARTITION_INVALID", "归档分区名格式非法", HttpStatus.BAD_REQUEST),

    /** 归档分区不存在。 */
    AUDIT_ARCHIVE_PARTITION_MISSING(
            "AUDIT_ARCHIVE_PARTITION_MISSING", "归档分区不存在", HttpStatus.NOT_FOUND),

    /** 该分区已有进行中的归档批次。 */
    AUDIT_ARCHIVE_IN_PROGRESS(
            "AUDIT_ARCHIVE_IN_PROGRESS", "该分区已有进行中的归档批次", HttpStatus.CONFLICT),

    /** 归档批次状态不允许该操作（如跳步）。 */
    AUDIT_ARCHIVE_STATE_INVALID(
            "AUDIT_ARCHIVE_STATE_INVALID", "归档批次状态不允许该操作", HttpStatus.CONFLICT),

    /** 归档批次不存在。 */
    AUDIT_ARCHIVE_NOT_FOUND("AUDIT_ARCHIVE_NOT_FOUND", "归档批次不存在", HttpStatus.NOT_FOUND),

    /** 该分区尚未超出在线保留期，不可归档。 */
    AUDIT_ARCHIVE_NOT_ELIGIBLE(
            "AUDIT_ARCHIVE_NOT_ELIGIBLE", "该分区尚未超出在线保留期，不可归档", HttpStatus.CONFLICT),

    /** 归档目标路径非法或超出允许的归档根目录。 */
    AUDIT_ARCHIVE_TARGET_INVALID(
            "AUDIT_ARCHIVE_TARGET_INVALID", "归档目标路径非法或超出允许范围", HttpStatus.BAD_REQUEST),

    /** 归档导出或校验失败。 */
    AUDIT_ARCHIVE_EXPORT_FAILED(
            "AUDIT_ARCHIVE_EXPORT_FAILED", "归档导出或校验失败", HttpStatus.INTERNAL_SERVER_ERROR);

    private final String code;
    private final String message;
    private final HttpStatus httpStatus;

    AuditErrorCode(String code, String message, HttpStatus httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }

    @Override
    public HttpStatus httpStatus() {
        return httpStatus;
    }
}

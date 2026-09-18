package com.nexora.audit.application;

import com.nexora.audit.domain.AuditErrorCode;
import com.nexora.audit.domain.AuditSettings;
import com.nexora.audit.domain.model.AuditDetail;
import com.nexora.audit.domain.model.AuditLog;
import com.nexora.audit.domain.model.AuditLogQuery;
import com.nexora.audit.domain.model.ClientIp;
import com.nexora.audit.domain.repository.AuditLogRepository;
import com.nexora.audit.domain.service.AuditQueryWindowPolicy;
import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * 审计导出。
 *
 * <p><strong>为什么流式直出 CSV 而不是返回下载链接</strong>
 * （{@code 04-api-contract.md} §7）：下载链接本身就是一条数据外带通道——
 * 链接一旦泄露，任何人可下载，且下载动作不再经过权限校验。
 * 流式直出的代价是长时间占用连接，由行数上限约束。
 *
 * <p><strong>为什么导出要二次确认</strong>：导出内容含操作人、IP、User-Agent，
 * 是一份完整的内部人员行为档案，可以离线分析。它比「看列表」风险高一个量级——
 * 看列表受在线权限约束，导出文件可以无限复制。
 *
 * <p><strong>导出内容已是脱敏后的值</strong>：脱敏在落库时就完成了，
 * 这里不做二次处理。若将来改为「落库存原文、导出时脱敏」，就会有两处脱敏逻辑
 * ——那正是 AGENTS.md 禁止的「同一规则两套实现」。
 *
 * <p><strong>每次导出自身产生一条审计</strong>：含过滤条件与行数。
 * 没有这条，「谁把数据导走了」就无从追查。
 */
@Service
public class AuditExportService {

    /** 导出相关审计的资源类型。 */
    private static final String RESOURCE_TYPE = "audit";

    /** 流式分页的批大小：太小会放大查询次数，太大占内存。 */
    private static final int STREAM_BATCH_SIZE = 1000;

    /** CSV 列顺序，与归档文件保持一致，便于两处比对。 */
    private static final String[] COLUMNS = {
        "id", "occurred_at", "tenant_id", "actor_type", "operator_id", "action",
        "resource_type", "resource_id", "result", "high_risk", "detail",
        "detail_truncated", "detail_redacted", "client_ip", "user_agent", "trace_id"
    };

    private final AuditLogRepository auditLogRepository;
    private final AuditSettings settings;
    private final AuditEventPublisher auditPublisher;

    public AuditExportService(
            AuditLogRepository auditLogRepository,
            AuditSettings settings,
            AuditEventPublisher auditPublisher) {
        this.auditLogRepository = auditLogRepository;
        this.settings = settings;
        this.auditPublisher = auditPublisher;
    }

    /**
     * 流式导出为 CSV。
     *
     * <p>调用方负责 HTTP 响应头；本方法只写正文。
     *
     * @param tenantId  租户标识
     * @param from      起始时间
     * @param to        结束时间
     * @param filter    过滤条件，可为 {@code null}
     * @param confirmed 是否已二次确认
     * @param out       输出流
     * @return 实际导出的行数
     * @throws NexoraException 未确认、窗口非法或超出上限时
     */
    public long export(
            long tenantId,
            Instant from,
            Instant to,
            AuditLogQuery.Filter filter,
            boolean confirmed,
            OutputStream out) {
        // 用本模块的错误码而不是 CommandSupport 的通用 CONFIRMATION_REQUIRED：
        // 契约（04-api-contract.md §7）对导出未确认规定了 AUDIT_EXPORT_NOT_CONFIRMED，
        // 而调用方需要据此区分「高危操作未确认」与「导出未确认」两类拒绝
        if (!confirmed) {
            throw new NexoraException(
                    AuditErrorCode.AUDIT_EXPORT_NOT_CONFIRMED, "导出审计数据属数据外带操作，需二次确认");
        }
        AuditQueryWindowPolicy.validateWindow(tenantId, from, to, settings.queryMaxDays());

        long written = 0L;
        long bytes = 0L;
        try (BufferedWriter writer =
                new BufferedWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8))) {
            writer.write(String.join(",", COLUMNS));
            writer.write("\r\n");
            int page = 1;
            while (true) {
                PageSlice<AuditLog> slice =
                        auditLogRepository.query(
                                AuditLogQuery.tenantScoped(
                                        tenantId, from, to, filter, page, STREAM_BATCH_SIZE));
                List<AuditLog> items = slice.items();
                if (items.isEmpty()) {
                    break;
                }
                for (AuditLog log : items) {
                    if (written >= settings.exportRowLimit()) {
                        throw new NexoraException(
                                AuditErrorCode.AUDIT_EXPORT_ROW_LIMIT_EXCEEDED,
                                "导出超过行数上限 "
                                        + settings.exportRowLimit()
                                        + "，请缩小时间范围或增加过滤条件");
                    }
                    String line = toCsvLine(log);
                    bytes += line.getBytes(StandardCharsets.UTF_8).length;
                    if (bytes > settings.exportMaxBytes()) {
                        throw new NexoraException(
                                AuditErrorCode.AUDIT_EXPORT_SIZE_LIMIT_EXCEEDED,
                                "导出超过字节上限 "
                                        + settings.exportMaxBytes()
                                        + "，请缩小时间范围或增加过滤条件");
                    }
                    writer.write(line);
                    writer.write("\r\n");
                    written++;
                }
                writer.flush();
                if (items.size() < STREAM_BATCH_SIZE) {
                    break;
                }
                page++;
            }
        } catch (IOException ex) {
            throw new UncheckedIOException("写导出流失败", ex);
        }

        // 导出自身留痕：没有这条，「谁把数据导走了」就无从追查
        CommandSupport.audit(
                auditPublisher,
                RESOURCE_TYPE,
                "audit.log.export",
                "tenant:" + tenantId,
                true,
                "导出审计数据，范围 "
                        + from
                        + " ~ "
                        + to
                        + "，过滤 "
                        + filter
                        + "，行数 "
                        + written);
        return written;
    }

    /**
     * 把一条审计记录转成 CSV 行。
     *
     * <p>转义用 RFC4180 规则：含逗号、引号、换行的值加引号包裹，内部引号翻倍。
     * 不这么做的话，一个含逗号的 UA 就会让整份 CSV 的列错位——
     * 而错位的 CSV 用 Excel 打开时**看起来是正常的**，只是数据串列了。
     *
     * @param log 审计记录
     * @return CSV 行（不含换行）
     */
    private static String toCsvLine(AuditLog log) {
        AuditDetail detail = log.detail();
        ClientIp ip = log.clientIp();
        return String.join(
                ",",
                List.of(
                        escape(log.id()),
                        escape(log.occurredAt()),
                        escape(log.tenantId()),
                        escape(log.actorType().name()),
                        escape(log.operatorId()),
                        escape(log.action().value()),
                        escape(log.resourceType()),
                        escape(log.resourceId()),
                        escape(log.result().name()),
                        escape(log.highRisk()),
                        escape(detail == null ? "" : detail.text()),
                        escape(detail != null && detail.truncated()),
                        escape(detail != null && detail.redacted()),
                        escape(ip == null ? "" : ip.value()),
                        escape(log.userAgent()),
                        escape(log.traceId())));
    }

    /**
     * RFC4180 转义。
     *
     * @param value 原始值
     * @return 转义后的值
     */
    private static String escape(Object value) {
        if (value == null) {
            return "";
        }
        String text = String.valueOf(value);
        if (text.indexOf(',') < 0 && text.indexOf('"') < 0 && text.indexOf('\n') < 0
                && text.indexOf('\r') < 0) {
            return text;
        }
        return '"' + text.replace("\"", "\"\"") + '"';
    }
}

package com.nexora.storage.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.storage.domain.StorageErrorCode;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * 写操作的共享支持（审计 / 事件 / 乐观锁）（{@code 01-module-design.md} §一）。
 *
 * <p>与 M08/M09/M10/M11 的 {@code *WriteSupport} 同形。
 *
 * <h2>⚠️ 乐观锁冲突的<u>唯一定义处</u></h2>
 * <p>M11 踩过这条：它的 {@code requireVersion} 曾经是**死代码**，
 * 而调用方自己又写了一份（不带 {@code data}），于是契约承诺的
 * 「409 的 {@code data} 带 version」**实际不成立**，而**编译通过、测试全绿**。
 * <p><strong>判据：同一规则只能有一处实现</strong>（AGENTS.md 硬约束 ②）。
 */
@Component
public class StorageWriteSupport {

    /** 审计资源类型。 */
    public static final String RESOURCE_TYPE = "storage";

    /** 审计动作：预分配（签发上传地址）。 */
    public static final String ACTION_PRESIGN = "storage.upload.presign";

    /**
     * 完成分片上传（合并分片）。
     *
     * <p>⚠️ 与 {@link #ACTION_PRESIGN} 分开：前者是「签发地址」（高频、无副作用），
     * 后者是「让对象存储真的合并出一个对象」—— 后者**改变了存储里的东西**。
     * 合并成一个动作会让审计里看不出「到底合过几次」。
     */
    public static final String ACTION_COMPLETE = "storage.upload.complete";

    /** 审计动作：核实。 */
    public static final String ACTION_VERIFY = "storage.object.verify";

    /** 审计动作：删除（**高危**）。 */
    public static final String ACTION_DELETE = "storage.object.delete";

    /** 审计动作：签发下载地址。 */
    public static final String ACTION_DOWNLOAD = "storage.download.presign";

    private final AuditEventPublisher auditPublisher;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 构造。
     *
     * @param auditPublisher 审计发布端口（Core）
     * @param eventPublisher Spring 事件发布器
     */
    public StorageWriteSupport(
            AuditEventPublisher auditPublisher, ApplicationEventPublisher eventPublisher) {
        this.auditPublisher = auditPublisher;
        this.eventPublisher = eventPublisher;
    }

    /**
     * 发布领域事件。
     *
     * <p>⚠️ <strong>调用点必须在持久化之后</strong> ——
     * 订阅方默认 {@code AFTER_COMMIT}，因此事件到达时数据已落库。
     *
     * @param events 事件（**空列表合法** —— 表示「这次操作不发事件」）
     */
    public void publish(List<Object> events) {
        if (events == null || events.isEmpty()) {
            return;
        }
        events.forEach(eventPublisher::publishEvent);
    }

    /**
     * 写审计。
     *
     * <p>⚠️ {@code detail} <strong>禁止写预签名 URL</strong>（{@code 01-module-design} D8）——
     * URL 本身就是凭据，而审计表的保留期通常比对象更长。
     *
     * @param objectId 对象标识
     * @param action   动作名（**用本类的常量**）
     * @param highRisk 是否高危
     * @param detail   详情（已脱敏）
     */
    public void audit(long objectId, String action, boolean highRisk, String detail) {
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, action, String.valueOf(objectId), highRisk, detail);
    }

    /**
     * 乐观锁版本校验（**冲突异常的唯一定义处**）。
     *
     * <p>⚠️ 冲突异常的 {@code data} 必须带当前版本，前端才能就地重试而不是整页重载。
     *
     * @param expected 客户端持有的版本；{@code null} 表示未提供 → 400（**不是 409**）
     * @param current  库里的当前版本
     * @throws NexoraException 未提供版本（400）或版本不匹配（409）
     */
    public void requireVersion(Long expected, long current) {
        if (expected == null) {
            // ⚠️ 缺 version 是**请求不合法**（400），不是并发冲突（409）——
            //    平台对「必填参数缺失」的统一规则（MEMORY.md 2.19 / TD-9）
            throw new NexoraException(
                    StorageErrorCode.STORAGE_SIZE_OUT_OF_RANGE, "缺少 version 参数，无法安全地更新");
        }
        if (expected != current) {
            throw concurrent(current);
        }
    }

    /**
     * 构造并发冲突异常。
     *
     * @param currentVersion 库里的当前版本
     * @return 异常
     */
    public NexoraException concurrent(long currentVersion) {
        return new NexoraException(
                StorageErrorCode.STORAGE_VERSION_CONFLICT,
                "对象已被他人修改，请刷新后重试",
                new ConflictSnapshot(currentVersion));
    }

    /**
     * 冲突快照（放进 409 的 {@code data}）。
     *
     * @param version 库里的当前版本
     */
    public record ConflictSnapshot(long version) {
    }
}

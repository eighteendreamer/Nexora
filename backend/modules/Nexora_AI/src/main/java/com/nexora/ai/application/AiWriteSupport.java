package com.nexora.ai.application;

import com.nexora.ai.domain.AiErrorCode;
import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import org.springframework.stereotype.Component;

/**
 * M22 写操作的公共动作载体（照 M14–M21 同款）。
 *
 * <h2>⚠️ 审计动作<b>恰好 6 个</b>（{@code 06} §三）</h2>
 * <p>架构守卫数这里的常量（单一来源，`MEMORY.md` 1.6）。
 *
 * <h2>⚠️⚠️ 明细<b>绝不写密钥</b></h2>
 * <p>审计明细会被**导出**（{@code audit:log:export}）—— 把密钥（哪怕掩码）写进去
 * 等于给它开了一条外带通道。换密钥时只写 {@code keyRotated=true}。
 */
@Component("aiWriteSupport")
public class AiWriteSupport {

    /** 审计资源类型。 */
    public static final String RESOURCE_TYPE = "ai";

    /** 建 / 改 provider（⚠️ 含换 baseUrl —— 数据发给谁）。 */
    public static final String ACTION_PROVIDER_SAVE = "ai.provider.save";

    /** 运维分析（数据外发 + 花钱）。 */
    public static final String ACTION_INVOKE_OPS = "ai.invoke.ops";

    /** 生成 SQL 提案（数据外发）。 */
    public static final String ACTION_INVOKE_SQL = "ai.invoke.sql";

    /** 生成报表草稿（数据外发）。 */
    public static final String ACTION_INVOKE_REPORT = "ai.invoke.report";

    /** 执行 AI 生成的 SQL（真的读库）。 */
    public static final String ACTION_SQL_EXECUTE = "ai.sql.execute";

    /** 拒绝提案。 */
    public static final String ACTION_SQL_REJECT = "ai.sql.reject";

    private final AuditEventPublisher auditPublisher;

    /**
     * 构造。
     *
     * @param auditPublisher 审计发布器（Core 端口）
     */
    public AiWriteSupport(AuditEventPublisher auditPublisher) {
        this.auditPublisher = auditPublisher;
    }

    /**
     * 写一条审计。
     *
     * @param resourceId 资源标识
     * @param action     动作名（本类常量）
     * @param highRisk   是否高危（本模块**全部**高危）
     * @param detail     明细（⚠️ 不含密钥、不含 prompt 原文）
     */
    public void audit(long resourceId, String action, boolean highRisk, String detail) {
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, action, String.valueOf(resourceId), highRisk, detail);
    }

    /**
     * 乐观锁冲突（409）。
     *
     * @return 异常
     */
    public static NexoraException concurrent() {
        return new NexoraException(
                AiErrorCode.AI_VERSION_CONFLICT, "数据已被他人修改（刷新后重试）");
    }

    /**
     * 校验期望版本与当前版本一致。
     *
     * @param clientVersion  请求里的版本（可空）
     * @param currentVersion 当前版本
     */
    public static void requireVersionMatches(Long clientVersion, long currentVersion) {
        if (clientVersion == null || clientVersion != currentVersion) {
            throw concurrent();
        }
    }
}

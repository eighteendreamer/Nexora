package com.nexora.deployment.domain.model;

/**
 * 环境的保护级别（{@code 02-domain-model.md} §2.1）。
 *
 * <h2>⚠️ 它是<strong>审批策略</strong>，不是「重要性标签」</h2>
 * <p>{@code PROTECTED} 的含义只有一条：<strong>这个环境上的发布必须由他人审批</strong>
 * （发起 → `PENDING_APPROVAL`；自批 → 409）。把它理解成「环境更重要」会引出
 * 一堆并不存在的语义（比如「受保护环境不能删除」——环境本来就不可删）。
 *
 * <h2>⚠️ `PROTECTED → NORMAL` 允许，但必须留审计</h2>
 * <p>降级等于<strong>关掉审批</strong>。它不被禁止（临时放行是真实需求），
 * 但服务层必须写 {@code deployment.environment.save} 审计 ——
 * 这个旋钮必须可查（{@code 02} §2.2 不变式 3）。
 */
public enum ProtectionLevel {

    /** 常规环境：发起即 `APPROVED`（`approvedBy == requestedBy`，如实记录「免审批」）。 */
    NORMAL,

    /** 受保护环境：发起落 `PENDING_APPROVAL`，必须由**他人**审批。 */
    PROTECTED;

    /**
     * 是否需要审批。
     *
     * @return {@code true} 表示本级别要求审批
     */
    public boolean requiresApproval() {
        return this == PROTECTED;
    }

    /**
     * 解析（`null` / 空白 → {@code null}；非法值 → 400）。
     *
     * <p>⚠️ 不用 {@code valueOf} 直接解析：它的 {@code IllegalArgumentException}
     * 会被全局异常处理器兜成 <strong>500</strong>，而真正的原因是「请求里的值写错了」
     * （{@code MEMORY.md} 4.6 的同族）。
     *
     * @param raw 原始值
     * @return 枚举或 {@code null}
     */
    public static ProtectionLevel parseOrNull(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return valueOf(raw.trim());
        } catch (IllegalArgumentException error) {
            throw new com.nexora.core.common.exception.NexoraException(
                    com.nexora.core.common.exception.ErrorCode.BAD_REQUEST,
                    "保护级别只能是 NORMAL 或 PROTECTED，实际：" + raw);
        }
    }
}

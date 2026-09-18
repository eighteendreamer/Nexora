package com.nexora.audit.domain.model;

/**
 * 租户标识的归一结果。
 *
 * <p>{@code AuditEvent.tenantId} 是 {@code String} 且<strong>确实可能为 null</strong>
 * （登录失败、权限拒绝发生在租户解析之前），而库中 {@code tenant_id} 是
 * {@code bigint NOT NULL}。本值对象承载「归一后的 id」与「是否解析成功」两件事。
 *
 * <p><strong>为什么归并为 {@code 0}（平台级）而不是拒绝写入</strong>：
 * <ul>
 *   <li>拒绝写入 = 丢记录，而「无法识别租户的访问」恰恰是最需要留痕的安全信号（扫描、爆破）；</li>
 *   <li>归并到平台级后它的<strong>可见范围更严</strong>（只有平台方能看到），不会泄露给任何租户。</li>
 * </ul>
 *
 * <p><strong>不新建「未识别」第 4 类归属</strong>：三值比四值更容易在查询条件与权限矩阵里写对。
 * 多一类就要在每一处 {@code WHERE} 与每个权限判断里多一个分支，而分支越多越容易漏——
 * 漏掉的那个分支会让记录对<strong>不该看到它的人</strong>可见。
 *
 * @param id       归一后的租户主键，{@code 0} 表示平台级
 * @param resolved 是否由可解析的上下文得到（{@code false} 表示发生了归一）
 */
public record AuditTenant(long id, boolean resolved) {

    /** 平台级归属。 */
    public static final long PLATFORM = 0L;

    /** 平台级（显式）。 */
    public static final AuditTenant PLATFORM_TENANT = new AuditTenant(PLATFORM, true);

    /**
     * 归一租户标识。
     *
     * <p>规则（{@code 02-domain-model.md} §5.2）：
     * <table border="1">
     *   <caption>归一规则</caption>
     *   <tr><th>输入</th><th>id</th><th>resolved</th></tr>
     *   <tr><td>{@code "7"}</td><td>7</td><td>true</td></tr>
     *   <tr><td>{@code null} / {@code ""} / {@code "  "}</td><td>0</td><td>false</td></tr>
     *   <tr><td>{@code "abc"}</td><td>0</td><td>false</td></tr>
     *   <tr><td>{@code "0"}</td><td>0</td><td>true</td></tr>
     *   <tr><td>{@code "-1"}</td><td>0</td><td>false</td></tr>
     * </table>
     *
     * @param raw 原始租户标识，可空
     * @return 归一结果
     */
    public static AuditTenant normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            return new AuditTenant(PLATFORM, false);
        }
        try {
            long parsed = Long.parseLong(raw.trim());
            return parsed < 0 ? new AuditTenant(PLATFORM, false) : new AuditTenant(parsed, true);
        } catch (NumberFormatException notANumber) {
            // 非数字租户标识当前不可能出现（库中主键是 bigint），为将来预留
            return new AuditTenant(PLATFORM, false);
        }
    }

    /**
     * 是否为平台级归属。
     *
     * @return 平台级返回 {@code true}
     */
    public boolean platform() {
        return id == PLATFORM;
    }
}

package com.nexora.artifact.application.command;

/**
 * 修改仓库命令（{@code 04} §2.1 端点 3 / §3.3）。
 *
 * <h2>⚠️ {@code null} = 「不改」，不是「清空」</h2>
 * <p>{@code MEMORY.md} 2.14：只改描述的请求不该顺手把保留期改回 0（永久）。
 * 因此每个字段都可空，且服务层逐字段判 {@code != null}。
 *
 * <h2>⚠️ 没有 {@code kind}</h2>
 * <p>类型建时定死（{@code 01} D207）。请求体里带了也会被 Jackson 忽略
 * （平台默认 {@code FAIL_ON_UNKNOWN_PROPERTIES=false}）—— <b>不会</b>改到它。
 *
 * @param name          新名称（可空 = 不改）
 * @param retentionDays 新保留天数（可空 = 不改；⚠️ 缩短会让一批制品立刻过期）
 * @param description   新描述（可空 = 不改；空串 = 清空）
 * @param enabled       启用态（可空 = 不改）
 * @param version       期望版本（⚠️ 必填 —— 乐观锁）
 * @param confirmed     二次确认（缺 → 428）
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record UpdateRepositoryCommand(
        String name,
        Integer retentionDays,
        String description,
        Boolean enabled,
        Long version,
        Boolean confirmed,
        Long projectId,
        Boolean clearProject) {

    public UpdateRepositoryCommand(
            String name,
            Integer retentionDays,
            String description,
            Boolean enabled,
            Long version,
            Boolean confirmed) {
        this(name, retentionDays, description, enabled, version, confirmed, null, null);
    }
}

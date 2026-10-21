package com.nexora.iam.adapter.input.web.dto;

import java.util.List;

/**
 * 合并内置角色副本的请求。
 *
 * @param roleCodes 只处理这些内置角色编码（空 = 全部）
 * @param dryRun    ⚠️ **不传 = 只算不写**（缺省值选安全的一侧）
 * @param confirmed 执行时必须显式 {@code true}（{@code dryRun=false} 时）
 */
public record ConsolidateRoleCopiesRequest(
        List<String> roleCodes, Boolean dryRun, Boolean confirmed) {

    /**
     * 是否只算不写。
     *
     * <p>⚠️ 缺省是 {@code true}：这个动作会改用户的角色分配，不能靠「没传参数」就执行。
     *
     * @return 未显式传 {@code false} 时为 {@code true}
     */
    public boolean isDryRun() {
        return dryRun == null || dryRun;
    }
}

package com.nexora.iam.adapter.input.web.dto;

import java.util.List;

/**
 * 同步内置角色权限的请求（{@code O-55} 方案 ②）。
 *
 * <h2>⚠️⚠️ {@code dryRun} 缺省 = {@code true}</h2>
 * <p>缺省值必须选<b>安全的一侧</b>（{@code MEMORY.md} 4.16）：
 * 这个动作会<b>加回租户刻意删掉的权限点</b>（库里无法区分「没给过」与「被删了」，见 O-55）。
 * → 调用方不传 {@code dryRun} 时**只算不写**，要写必须显式 {@code dryRun: false}。
 *
 * @param roleCodes 只处理这些内置角色（空 = 全部）
 * @param dryRun    {@code true} = 只算差异；{@code null} 也按 {@code true} 处理
 * @param confirmed 二次确认（仅真正执行时要求）
 */
public record SyncBuiltInRolesRequest(
        List<String> roleCodes, Boolean dryRun, Boolean confirmed) {

    /**
     * 是否按 dry-run 处理（{@code null} → {@code true}）。
     *
     * @return {@code true} 表示只算不写
     */
    public boolean isDryRun() {
        return dryRun == null || dryRun;
    }
}

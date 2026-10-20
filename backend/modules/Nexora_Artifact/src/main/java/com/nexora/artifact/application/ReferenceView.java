package com.nexora.artifact.application;

/**
 * 引用视图（{@code 04} §3.5）。
 *
 * <p>⚠️ 它是<b>只读的拼装</b>，不是跨模块契约：M15 的 {@code artifactRef}
 * 是自由字符串（{@code 01} D208 / D212 —— 本模块没有 {@code api} 包）。
 *
 * @param artifactId  制品标识
 * @param artifactRef 规范引用（`file:<id>` / `oci:<registry>/<project>/<repo>:<tag>`）
 * @param hint        用法提示
 */
public record ReferenceView(long artifactId, String artifactRef, String hint) {

    /**
     * 装配。
     *
     * @param artifactId  制品标识
     * @param artifactRef 规范引用
     * @return 视图
     */
    public static ReferenceView of(long artifactId, String artifactRef) {
        return new ReferenceView(
                artifactId,
                artifactRef,
                "M15 发起发布时可把它填进 artifactRef（本平台不解析该字段，只当溯源信息存）");
    }
}

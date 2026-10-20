package com.nexora.artifact.application;

import java.time.Instant;

/**
 * 「字节还在吗」的核对结果（{@code 04} §3.6）。
 *
 * <h2>⚠️ {@code ready} 是 {@link Boolean} 而不是 {@code boolean}</h2>
 * <p>{@code null} 表示<b>核不了</b>（OCI 制品 —— 平台没有 Harbor 凭据，{@code 01} D203），
 * 这与「核过了、结果是 false」是<b>两件事</b>：
 * 前者是「我不知道」，后者是「字节没了」。
 * 用原始类型会让两者都变成 {@code false}（{@code MEMORY.md} 2.14：
 * 缺失与合法值无法区分的类型必须装箱）。
 *
 * @param id           制品标识
 * @param storageKey   存储键（`OCI` 为 {@code null}）
 * @param objectStatus M19 的对象状态（`PENDING` / `READY` / `FAILED` / `DELETED`）；
 *                     核不了时为 {@code null}
 * @param ready        字节是否在；{@code null} = 核不了
 * @param checkedAt    核对时刻
 * @param hint         说明（核不了 / 不在时给下一步）
 */
public record VerifyView(
        long id,
        String storageKey,
        String objectStatus,
        Boolean ready,
        Instant checkedAt,
        String hint) {

    /**
     * 文件类制品的核对结果。
     *
     * @param id           制品标识
     * @param storageKey   存储键
     * @param objectStatus 对象状态（快照缺失时为 {@code null}）
     * @param ready        是否就绪
     * @param checkedAt    核对时刻
     * @return 视图
     */
    public static VerifyView file(
            long id, String storageKey, String objectStatus, boolean ready, Instant checkedAt) {
        String hint = ready
                ? "字节在位"
                : "存储里找不到就绪的字节 —— 可能已被别处清理（本模块的记录不会自动知道）";
        return new VerifyView(id, storageKey, objectStatus, ready, checkedAt, hint);
    }

    /**
     * OCI 制品：核不了。
     *
     * @param id        制品标识
     * @param checkedAt 核对时刻
     * @return 视图
     */
    public static VerifyView ociUncheckable(long id, Instant checkedAt) {
        return new VerifyView(
                id,
                null,
                null,
                null,
                checkedAt,
                "OCI 制品的字节在 Harbor 里，平台没有 Harbor 凭据，无法核对 digest（只登记了坐标）");
    }
}

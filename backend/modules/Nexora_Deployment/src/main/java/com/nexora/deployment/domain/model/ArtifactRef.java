package com.nexora.deployment.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.deployment.domain.DeployErrorCode;

/**
 * 制品引用（值对象，可空 —— {@code 02-domain-model.md} §六）。
 *
 * <h2>⚠️⚠️ 刻意<strong>不校验形态</strong></h2>
 * <p>不校验 `docker://` / URL / 路径 / `name:tag` 任何一种写法。
 * 理由：M16（Artifact）<strong>尚未交付</strong> → 制品的合法形态<strong>未定</strong>。
 * 现在校验等于<strong>猜一个将来会被推翻的契约</strong>，而猜错的代价是
 * 「用户拿到一个合法引用却被平台拒绝」，且拒绝理由指向一个还没实现的模块
 * （{@code MEMORY.md} 1.11：结论对但理由错比不确定更麻烦）。
 *
 * <p>只校验「<strong>能安全传给脚本</strong>」的形状：非空、≤ 512、无空白字符
 * （它会以 `NX_RELEASE_ARTIFACT` 注入，含空格会被 shell 拆成两个参数）。
 *
 * @param value 引用（可为 {@code null} —— 表示「不指定制品」）
 */
public record ArtifactRef(String value) {

    /**
     * 构造（校验形状）。
     *
     * <p>⚠️ 不用提前 {@code return}（紧凑构造器里「提前返回」不合法 ——
     * javac 报「记录 &lt;init&gt; 中的赋值不是有效的」），因此包一层 {@code if}。
     *
     * @param value 原始值（可空）
     */
    public ArtifactRef {
        if (value != null) {
            if (value.isBlank()) {
                throw new NexoraException(DeployErrorCode.DEPLOY_ARTIFACT_REF_INVALID, "制品引用不能为空白");
            }
            if (value.length() > DeployShapes.MAX_ARTIFACT_LENGTH) {
                throw new NexoraException(
                        DeployErrorCode.DEPLOY_ARTIFACT_REF_INVALID,
                        "制品引用不能超过 " + DeployShapes.MAX_ARTIFACT_LENGTH + " 个字符");
            }
            for (int index = 0; index < value.length(); index++) {
                if (Character.isWhitespace(value.charAt(index))) {
                    throw new NexoraException(
                            DeployErrorCode.DEPLOY_ARTIFACT_REF_INVALID, "制品引用不能包含空白字符");
                }
            }
        }
    }

    /**
     * 从原始值构造（空串归一为 {@code null}）。
     *
     * <p>⚠️ 空串归一为 {@code null} 是**刻意的**：库层 CHECK 把
     * 「`artifact_ref IS NULL`」当作「不指定」，而 `''` 会走到
     * 「非空则非空白」的分支被拒 —— 归一在这里，而不是让用户面对
     * 一个「我明明没填啊」的 400。
     *
     * @param value 原始值
     * @return 值对象
     */
    public static ArtifactRef of(String value) {
        return new ArtifactRef(value == null || value.isEmpty() ? null : value);
    }

    /**
     * 是否指定了制品。
     *
     * @return {@code true} 表示非空
     */
    public boolean present() {
        return value != null;
    }

    /**
     * 注入脚本时的值（未指定 → 空串 —— {@code 04} §3.5）。
     *
     * @return 值或空串
     */
    public String orEmpty() {
        return value == null ? "" : value;
    }
}

package com.nexora.cicd.application;

import com.nexora.cicd.domain.model.CiSecret;
import java.time.Instant;

/**
 * 秘密读模型（{@code 04} §2.5 端点 21 的行形状 —— **write-only**）。
 *
 * <p>⚠️⚠️ **没有任何值字段**（明文 / 密文 / 指纹都没有）——不是「不回显」的纪律，
 * 而是**形状即防线**（DTO 里不存在那些字段，{@code 01} D113）。
 *
 * @param id         标识
 * @param key        键名
 * @param pipelineId 作用域（{@code null} = 租户级）
 * @param rotationNo 轮换号（写入新值 +1）
 * @param updatedAt  更新时间
 */
public record SecretView(long id, String key, Long pipelineId, int rotationNo, Instant updatedAt) {

    /**
     * 由聚合转换。
     *
     * @param secret 秘密
     * @return 视图
     */
    public static SecretView from(CiSecret secret) {
        return new SecretView(
                secret.id(),
                secret.key().value(),
                secret.pipelineId(),
                secret.rotationNo(),
                secret.updatedAt());
    }
}

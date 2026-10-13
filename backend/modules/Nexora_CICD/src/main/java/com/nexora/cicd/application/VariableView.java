package com.nexora.cicd.application;

import com.nexora.cicd.domain.model.CiVariable;
import java.time.Instant;

/**
 * 变量读模型（{@code 04} §2.5 端点 18 的行形状）。
 *
 * <p>⚠️ 变量是**明文**——视图**含值**（「变量本就非秘密，页面要显示」逐字）。
 * 秘密的对应物（{@code SecretView}）**没有任何值字段**。
 *
 * @param id         标识
 * @param key        键名
 * @param pipelineId 作用域（{@code null} = 租户级）
 * @param value      值（明文）
 * @param updatedAt  更新时间
 */
public record VariableView(long id, String key, Long pipelineId, String value, Instant updatedAt) {

    /**
     * 由聚合转换。
     *
     * @param variable 变量
     * @return 视图
     */
    public static VariableView from(CiVariable variable) {
        return new VariableView(
                variable.id(),
                variable.key().value(),
                variable.pipelineId(),
                variable.value().value(),
                variable.updatedAt());
    }
}

package com.nexora.cicd.domain.model;

/**
 * 流水线名称（{@code 02-domain-model.md} §3.1）。
 *
 * <p>库层同源：{@code uk_ci_pipeline_name}（**仓库内**唯一、软删后释放）；
 * 形状与库层 {@code ck_ci_pipeline_name_not_blank} 同宽（≤ 64）。
 *
 * @param value 名称（trim 后）
 */
public record PipelineName(String value) {

    /** 最长 64 字符（与库层 varchar(64) 同宽）。 */
    private static final int MAX_LENGTH = 64;

    public PipelineName {
        value = CiShapes.requireDisplayName(value, "流水线名称", MAX_LENGTH);
    }

    @Override
    public String toString() {
        return value;
    }
}

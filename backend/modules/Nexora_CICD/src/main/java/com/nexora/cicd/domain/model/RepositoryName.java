package com.nexora.cicd.domain.model;

/**
 * 仓库名称（{@code 02-domain-model.md} §2.1）。
 *
 * <p>库层同源：{@code uk_ci_repository_name}（租户内唯一、**软删后释放**——部分索引）；
 * 形状与库层 {@code ck_ci_repository_name_not_blank / _length} 同宽（≤ 64）。
 * ⚠️ 「租户内唯一」是**库层责任**——值对象只管形状（照 M17 的 ConnectionName 口径）。
 *
 * @param value 名称（trim 后）
 */
public record RepositoryName(String value) {

    /** 最长 64 字符（与库层 varchar(64) 同宽）。 */
    private static final int MAX_LENGTH = 64;

    public RepositoryName {
        value = CiShapes.requireDisplayName(value, "仓库名称", MAX_LENGTH);
    }

    @Override
    public String toString() {
        return value;
    }
}

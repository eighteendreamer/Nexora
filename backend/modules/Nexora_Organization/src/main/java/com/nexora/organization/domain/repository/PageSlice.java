package com.nexora.organization.domain.repository;

import java.util.List;

/**
 * 领域层分页结果。
 *
 * <p>刻意不复用 {@code Nexora_Core} 的 {@code PageResult}：后者是面向 API 的
 * 响应体结构（含 records/page/pageSize/total 的对外契约）。领域层不应依赖
 * 对外传输结构，否则 API 契约一变就要动领域模型。
 *
 * @param items      当前页数据
 * @param total      总条数
 * @param pageNumber 页码，从 1 开始
 * @param pageSize   每页条数
 * @param <T>        元素类型
 */
public record PageSlice<T>(List<T> items, long total, int pageNumber, int pageSize) {

    public PageSlice {
        items = items == null ? List.of() : List.copyOf(items);
    }

    /**
     * 构造空分页结果。
     *
     * @param pageNumber 页码
     * @param pageSize   每页条数
     * @param <T>        元素类型
     * @return 空分页结果
     */
    public static <T> PageSlice<T> empty(int pageNumber, int pageSize) {
        return new PageSlice<>(List.of(), 0L, pageNumber, pageSize);
    }
}

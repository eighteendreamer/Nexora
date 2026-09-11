package com.nexora.core.common.response;

import java.util.List;

/**
 * 统一分页响应体，对应实施文档 §45。
 *
 * <pre>
 * {
 *   "records": [],
 *   "page": 1,
 *   "pageSize": 20,
 *   "total": 100
 * }
 * </pre>
 *
 * @param <T> 记录类型
 * @param records  当前页数据
 * @param page     页码，从 1 开始
 * @param pageSize 每页条数
 * @param total    总条数
 */
public record PageResult<T>(List<T> records, long page, long pageSize, long total) {

    /**
     * 构造分页响应。
     *
     * @param records  当前页数据，为 {@code null} 时归一化为空列表
     * @param page     页码
     * @param pageSize 每页条数
     * @param total    总条数
     * @param <T>      记录类型
     * @return 分页响应
     */
    public static <T> PageResult<T> of(List<T> records, long page, long pageSize, long total) {
        return new PageResult<>(records == null ? List.of() : records, page, pageSize, total);
    }

    /**
     * 构造空分页响应。
     *
     * @param page     页码
     * @param pageSize 每页条数
     * @param <T>      记录类型
     * @return 总数为 0 的分页响应
     */
    public static <T> PageResult<T> empty(long page, long pageSize) {
        return new PageResult<>(List.of(), page, pageSize, 0L);
    }

    /** @return 总页数，{@code pageSize} 非法时返回 0。 */
    public long totalPages() {
        if (pageSize <= 0) {
            return 0L;
        }
        return (total + pageSize - 1) / pageSize;
    }
}

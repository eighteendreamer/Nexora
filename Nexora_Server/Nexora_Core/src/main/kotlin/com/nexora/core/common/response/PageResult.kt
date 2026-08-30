package com.nexora.core.common.response

/**
 * 分页响应结果
 * 
 * @param T 数据类型
 * @property records 数据列表
 * @property page 当前页码
 * @property pageSize 每页大小
 * @property total 总记录数
 */
data class PageResult<T>(
    val records: List<T>,
    val page: Int,
    val pageSize: Int,
    val total: Long
) {
    /**
     * 总页数
     */
    val totalPages: Int
        get() = if (pageSize == 0) 0 else ((total + pageSize - 1) / pageSize).toInt()
    
    /**
     * 是否有下一页
     */
    val hasNext: Boolean
        get() = page < totalPages
    
    /**
     * 是否有上一页
     */
    val hasPrevious: Boolean
        get() = page > 1
    
    companion object {
        /**
         * 创建空分页结果
         */
        fun <T> empty(page: Int = 1, pageSize: Int = 20): PageResult<T> {
            return PageResult(
                records = emptyList(),
                page = page,
                pageSize = pageSize,
                total = 0
            )
        }
        
        /**
         * 创建分页结果
         */
        fun <T> of(records: List<T>, page: Int, pageSize: Int, total: Long): PageResult<T> {
            return PageResult(
                records = records,
                page = page,
                pageSize = pageSize,
                total = total
            )
        }
    }
}

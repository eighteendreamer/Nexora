package com.nexora.project.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;

/**
 * 项目列表查询条件（不含租户与可见性）。
 *
 * <p><strong>租户与可见性刻意不在这里</strong>：它们是仓储方法的独立参数
 * （{@code query(long tenantId, ProjectQuery query, ProjectVisibility visibility)}），
 * 而不是「可选条件」。做成参数可以让「忘了带租户 / 忘了带可见性」在<strong>编译期</strong>
 * 就失败，而不是在运行时静默读到别人的数据。
 *
 * <p>分页放在本对象里，因为仓储的 {@code query} 与 {@code count} 必须用同一组条件
 * ——两个方法各接一次分页参数，迟早会出现「列表用了第 2 页、计数用了第 1 页」的错配。
 *
 * @param keyword        关键字（匹配编码或名称），可为 {@code null} 表示不过滤
 * @param organizationId 归属企业筛选，可为 {@code null} 表示不过滤
 * @param status         生命周期状态筛选，可为 {@code null} 表示不过滤
 * @param pageNumber     页码，从 1 开始
 * @param pageSize       每页条数，1–{@value #MAX_PAGE_SIZE}
 */
public record ProjectQuery(
        String keyword,
        Long organizationId,
        ProjectStatus status,
        int pageNumber,
        int pageSize) {

    /** 默认分页大小（{@code 03-database-design.md} §9 的 {@code project.list.page-size.default}）。 */
    public static final int DEFAULT_PAGE_SIZE = 20;

    /** 分页大小上限（{@code project.list.page-size.max}）。 */
    public static final int MAX_PAGE_SIZE = 100;

    /**
     * 构造查询条件并校验分页参数。
     *
     * <p>分页上限是硬编码的常量而不是读配置：领域层不读配置（配置属于应用层）。
     * 若租户需要不同的上限，应由应用层在构造本对象之前用配置值收窄，
     * 而不是让领域对象持有配置依赖。
     *
     * @throws NexoraException 页码小于 1 或分页大小超出 1–100
     */
    public ProjectQuery {
        if (pageNumber < 1) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "页码必须从 1 开始，实际：" + pageNumber);
        }
        if (pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "每页条数必须在 1–" + MAX_PAGE_SIZE + " 之间，实际：" + pageSize);
        }
        keyword = keyword == null || keyword.isBlank() ? null : keyword.trim();
        if (organizationId != null && organizationId <= 0) {
            // 0 不是「不过滤」而是「平台级项目」，而本模块不支持平台级项目
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "企业筛选值必须为正数，实际：" + organizationId);
        }
    }

    /**
     * 默认查询：不过滤、第 1 页、默认分页大小。
     *
     * @return 查询条件
     */
    public static ProjectQuery defaults() {
        return new ProjectQuery(null, null, null, 1, DEFAULT_PAGE_SIZE);
    }

    /**
     * 构造带关键字的默认查询。
     *
     * @param keyword 关键字
     * @return 查询条件
     */
    public static ProjectQuery byKeyword(String keyword) {
        return new ProjectQuery(keyword, null, null, 1, DEFAULT_PAGE_SIZE);
    }

    /**
     * SQL 偏移量。
     *
     * <p>集中在这里算，避免每个仓储实现各写一次 {@code (pageNumber - 1) * pageSize}
     * ——那是最容易出现「有一处忘了减 1」的地方。
     *
     * @return 偏移量（从 0 开始）
     */
    public int offset() {
        return (pageNumber - 1) * pageSize;
    }
}

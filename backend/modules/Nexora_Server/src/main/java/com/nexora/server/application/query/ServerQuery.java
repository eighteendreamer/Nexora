package com.nexora.server.application.query;

import com.nexora.server.domain.model.ServerEnvironment;
import java.util.Collection;

/**
 * 服务器列表查询条件。
 *
 * <h2>⚠️⚠️ {@code tenantId} 是<u>第一个分量</u>，不是实例字段</h2>
 * <p>这不是风格问题，而是<strong>一条踩过的坑</strong>（MEMORY §2.8）：
 * 若把租户做成仓储实现的<strong>实例字段 + setter</strong>，
 * Spring 的 {@code @Repository} 是<strong>单例</strong> ——
 * 两个并发请求会互相覆盖它，
 * 表现为<strong>跨租户读到别人的数据，且不报错、不复现</strong>。
 *
 * <p><strong>判据</strong>：问一句「<em>这个值会不会因为调用方不同而不同</em>」——
 * 会，就不能做成实例字段（应当进方法参数或值对象）。
 *
 * <p>本对象由<strong>查询服务在服务端构造</strong>（租户来自 {@code TenantContext}，
 * 不经客户端），因此安全。
 *
 * <h2>⚠️ {@code environment} / {@code onlineStatus} 是<u>单值</u></h2>
 * <p>与 M09 的 {@code status} 同一处理：后端按单值解析，
 * <strong>多值会被判非法并返回 400</strong>。
 * 前端不得发逗号分隔的多值（{@code 04-api-contract.md} §2.1）。
 *
 * @param tenantId     租户标识（**第一个分量**）
 * @param pageNumber   页码，从 1 开始
 * @param pageSize     每页条数
 * @param keyword      按名称模糊，可为 {@code null}
 * @param groupId      按分组筛，可为 {@code null}
 * @param environment  按环境筛（单值），可为 {@code null}
 * @param onlineStatus 按在线状态筛（单值），可为 {@code null}
 * @param tagIds       按标签筛（**多值**，取「任一命中」），可为 {@code null} 或空
 */
public record ServerQuery(
        long tenantId,
        int pageNumber,
        int pageSize,
        String keyword,
        Long groupId,
        ServerEnvironment environment,
        String onlineStatus,
        Collection<Long> tagIds) {

    /** 每页条数的上限。 */
    public static final int MAX_PAGE_SIZE = 100;

    /**
     * 紧凑构造器：只做范围归一。
     *
     * <p>⚠️ <strong>不在这里补 {@code tenantId}</strong> —— 它的来源
     * （{@code TenantContext}）由调用方负责，而值对象<strong>不碰线程上下文</strong>
     * （与「值对象不做 IO」同一判据）。
     *
     * @param tenantId     租户标识
     * @param pageNumber   页码
     * @param pageSize     每页条数
     * @param keyword      关键词
     * @param groupId      分组
     * @param environment  环境
     * @param onlineStatus 在线状态
     * @param tagIds       标签
     */
    public ServerQuery {
        if (pageNumber < 1) {
            pageNumber = 1;
        }
        if (pageSize < 1) {
            pageSize = 20;
        }
        if (pageSize > MAX_PAGE_SIZE) {
            pageSize = MAX_PAGE_SIZE;
        }
        keyword = (keyword == null || keyword.isBlank()) ? null : keyword.trim();
    }

    /**
     * 是否有标签筛选。
     *
     * @return {@code true} 表示要按标签筛
     */
    public boolean hasTagFilter() {
        return tagIds != null && !tagIds.isEmpty();
    }

    /**
     * 计算偏移量。
     *
     * @return 偏移量
     */
    public int offset() {
        return (pageNumber - 1) * pageSize;
    }
}

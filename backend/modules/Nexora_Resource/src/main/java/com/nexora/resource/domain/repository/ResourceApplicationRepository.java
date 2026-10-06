package com.nexora.resource.domain.repository;

import com.nexora.resource.domain.model.ApplicationKey;
import com.nexora.resource.domain.model.ResourceApplication;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 应用仓储（{@code 01-module-design} §1.3 的 3 个仓储之一）。
 *
 * <h2>⚠️ 所有方法显式带 {@code tenantId}</h2>
 * <p>与 M09/M10 同源：<strong>不提供「不带租户」的重载</strong> ——
 * 跨租户读<strong>不会报错</strong>，只会静默读到别人的数据。
 *
 * <h2>⚠️ {@code insert} 必须返回<u>带数据库生成标识</u>的对象</h2>
 * <p>M09 踩过：三个仓储的 {@code insert} 直接 {@code return 传入的对象;} ——
 * 于是 {@code saved.id()} 是 {@code null}，接口返回 {@code null}，
 * 而<strong>编译 / 启动 / 代码审查都发现不了</strong>。
 * <p>判据：写完 {@code insert} 问一句「<strong>调用方拿这个返回值能干什么？</strong>」
 * —— 答案若是「什么也干不了」，多半少了一次回填。
 */
public interface ResourceApplicationRepository {

    /**
     * 按标识查。
     *
     * @param tenantId 租户标识
     * @param id       应用标识
     * @return 应用，不存在时为空
     */
    Optional<ResourceApplication> findById(long tenantId, long id);

    /**
     * 按「服务器 + 身份」查（**发现的去重依据**）。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @param key      应用身份
     * @return 应用，不存在时为空
     */
    Optional<ResourceApplication> findByKey(long tenantId, long serverId, ApplicationKey key);

    /**
     * 列出一台服务器上的全部应用。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @return 应用列表
     */
    List<ResourceApplication> listByServer(long tenantId, long serverId);

    /**
     * 列出多台服务器上的全部应用（**避免 N+1**）。
     *
     * @param tenantId  租户标识
     * @param serverIds 服务器标识集合
     * @return 应用列表
     */
    List<ResourceApplication> listByServers(long tenantId, Collection<Long> serverIds);

    /**
     * 列出关联到某个项目的应用（M15 部署页用）。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @return 应用列表
     */
    List<ResourceApplication> listByProject(long tenantId, long projectId);

    /**
     * 跨服务器分页列应用（**「应用」页用**）。
     *
     * <h2>⚠️⚠️ 为什么必须有它（而不是逐台服务器查）</h2>
     * <p>{@code 07-ui-pages} §2.5 的「应用」页有一列<strong>「来源（所属服务器）」</strong>
     * —— 这说明它<strong>是跨服务器的</strong>。
     * <p>⚠️ 逐台服务器查（{@link #listByServer}）在服务器多时是 <strong>N 次查询</strong>，
     * 且<strong>分页会错</strong>（每台各取 20 条 = 实际 20×N 条）。
     *
     * @param tenantId   租户标识
     * @param serverId   服务器标识（**可为 {@code null}** —— 不限服务器）
     * @param projectId  项目标识（**可为 {@code null}** —— 不限项目；非空时是「某项目下的应用」）
     * @param keyword    应用名 / 身份关键字（可为 {@code null}）
     * @param pageNumber 页码（从 1 开始）
     * @param pageSize   每页条数
     * @return 应用列表（**按服务器、再按 id 排序**，保证分页稳定）
     */
    List<ResourceApplication> listByTenant(
            long tenantId, Long serverId, Long projectId, String keyword,
            int pageNumber, int pageSize);

    /**
     * 统计跨服务器的应用数（与 {@link #listByTenant} **同条件**）。
     *
     * <p>⚠️ 与 {@code ResourceInventoryRepository} 的
     * {@code listContainers} / {@code countContainers} 同源：
     * <strong>列表与总数必须共用同一个筛选条件</strong> ——
     * 各写一遍会让「翻页翻到空页但总数还有」。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识（可为 {@code null}）
     * @param projectId 项目标识（可为 {@code null}）
     * @param keyword  关键字（可为 {@code null}）
     * @return 总数
     */
    long countByTenant(long tenantId, Long serverId, Long projectId, String keyword);

    /**
     * 插入并**回填标识**。
     *
     * @param application 应用
     * @return 带标识的应用
     */
    ResourceApplication insert(ResourceApplication application);

    /**
     * 乐观锁更新（版本不匹配时返回空）。
     *
     * @param application 应用（携带期望版本）
     * @return 更新后的应用；版本冲突时为空
     */
    Optional<ResourceApplication> updateWithVersion(ResourceApplication application);

    /**
     * 删除一台服务器上的全部应用（**发现时整体替换用**）。
     *
     * <p>⚠️ 它<strong>不会</strong>删掉「用户确认过的关联」——
     * 调用方必须先按 {@code app_key} 匹配出仍然存在的应用，
     * 只删真正消失的那些（见 {@code DiscoveryService}）。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @return 删除的行数
     */
    int deleteByServer(long tenantId, long serverId);
}

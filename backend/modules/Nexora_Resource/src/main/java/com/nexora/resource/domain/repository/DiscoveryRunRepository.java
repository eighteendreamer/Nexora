package com.nexora.resource.domain.repository;

import com.nexora.resource.domain.model.DiscoveryRun;
import com.nexora.resource.domain.service.DiscoveryDiffPolicy.Change;
import com.nexora.resource.domain.model.RunCommandOutcome;
import java.util.List;
import java.util.Optional;

/**
 * 发现轮次仓储（{@code 01-module-design} §1.3 的 3 个仓储之一）。
 *
 * <h2>⚠️ 它覆盖 3 张表，因为三者是<u>一个概念单元</u></h2>
 * <p>「一轮发现的完整记录」= 轮次本身 + 每条命令的结果 + 差异。
 * <p>分开会让「读一轮的完整结果」变成 3 次查询 + 3 次失败处理，
 * 而调用方<strong>永远需要三者一起</strong>（轮次详情接口一次返回全部）。
 *
 * <h2>⚠️ {@code findRunning} 是并发发现的应用层防线</h2>
 * <p>与数据库层的部分唯一索引
 * （{@code uk_discovery_run_running}）<strong>两层都要</strong>：
 * <ul>
 *   <li><strong>只有应用层</strong> = 两个并发请求都能通过检查 → 偶发重复发现；</li>
 *   <li><strong>只有数据库层</strong> = 用户看到 500 而不是 409。</li>
 * </ul>
 */
public interface DiscoveryRunRepository {

    /**
     * 插入轮次并**回填标识**。
     *
     * @param run 轮次
     * @return 带标识的轮次
     */
    DiscoveryRun insert(DiscoveryRun run);

    /**
     * 更新轮次（**结束一轮**）。
     *
     * <p>⚠️ 只更新状态、结束时间与计数 —— 不改开始时间与触发来源。
     *
     * @param run 轮次
     * @return 更新的行数（**必须是 1**，否则调用方要当异常处理）
     */
    int update(DiscoveryRun run);

    /**
     * 按标识查轮次。
     *
     * @param tenantId 租户标识
     * @param runId    轮次标识
     * @return 轮次，不存在时为空
     */
    Optional<DiscoveryRun> findById(long tenantId, long runId);

    /**
     * 查这台服务器上<strong>正在进行</strong>的轮次。
     *
     * <p>⚠️ 它是「并发发现」的<strong>应用层防线</strong>（见类注释）。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @return 进行中的轮次，没有时为空
     */
    Optional<DiscoveryRun> findRunning(long tenantId, long serverId);

    /**
     * 列出一台服务器的历史轮次（**按开始时间倒序**）。
     *
     * @param tenantId   租户标识
     * @param serverId   服务器标识
     * @param pageNumber 页码（从 1 开始）
     * @param pageSize   每页条数
     * @return 轮次列表
     */
    List<DiscoveryRun> listByServer(long tenantId, long serverId, int pageNumber, int pageSize);

    /**
     * 统计一台服务器的历史轮次数。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @return 总数
     */
    long countByServer(long tenantId, long serverId);

    /**
     * 整体替换一轮的命令结果。
     *
     * @param tenantId 租户标识
     * @param runId    轮次标识
     * @param outcomes 逐条命令的结果
     */
    void replaceCommandOutcomes(long tenantId, long runId, List<RunCommandOutcome> outcomes);

    /**
     * 读一轮的命令结果（**按 {@link com.nexora.resource.domain.model.DiscoveryCommandKey} 的声明顺序**）。
     *
     * @param tenantId 租户标识
     * @param runId    轮次标识
     * @return 命令结果列表
     */
    List<RunCommandOutcome> listCommandOutcomes(long tenantId, long runId);

    /**
     * 写入一轮的差异。
     *
     * @param tenantId 租户标识
     * @param runId    轮次标识
     * @param serverId 服务器标识
     * @param changes  差异列表
     */
    void insertChanges(long tenantId, long runId, long serverId, List<Change> changes);

    /**
     * 读一轮的差异。
     *
     * @param tenantId 租户标识
     * @param runId    轮次标识
     * @return 差异列表
     */
    List<Change> listChanges(long tenantId, long runId);
}

package com.nexora.tenant.api;

import java.util.List;
import java.util.Optional;

/**
 * 租户查询门面，供其它模块依赖。
 *
 * <p>这是 Nexora_Tenant 对外暴露的查询能力边界。其它模块<strong>只能</strong>
 * 依赖本包（{@code com.nexora.tenant.api}），不得引用 domain / application /
 * adapter 下的任何类型——该约束由架构测试强制。
 *
 * <p>本门面只提供读取能力。租户的写操作不对外开放，必须经 HTTP 接口并受权限管控。
 */
public interface TenantQueryFacade {

    /**
     * 按标识查询租户快照。
     *
     * @param tenantId 租户标识
     * @return 租户快照，不存在时为空
     */
    Optional<TenantSnapshot> findById(long tenantId);

    /**
     * 判断租户当前是否可访问（状态为 ACTIVE 且未过期）。
     *
     * <p>供其它模块在放行请求前做快速校验。
     *
     * @param tenantId 租户标识
     * @return 可访问返回 true
     */
    boolean isAccessible(long tenantId);

    /**
     * 解析租户配置的生效值，含来源。
     *
     * @param tenantId 租户标识
     * @param key      配置键
     * @return 生效值，租户与默认值中均不存在时为空
     */
    Optional<String> findSetting(long tenantId, String key);

    /**
     * 解析功能开关的生效状态。
     *
     * @param tenantId   租户标识
     * @param featureKey 开关标识
     * @return 生效状态，未配置时回退到代码默认值
     */
    boolean isFeatureEnabled(long tenantId, String featureKey);

    /**
     * ⚠️ <strong>平台级</strong>：分页列出「启用中」的租户标识。
     *
     * <h2>⚠️ 为什么必须提供它（2026-10-12 新增，M12 Nexora_Monitor 的需求）</h2>
     * <p>平台级的<strong>后台任务</strong>没有请求上下文 —— 它<strong>没有 tenantId 可用</strong>，
     * 因此无法调用本门面任何<strong>其它</strong>方法（它们全都要 {@code tenantId}）。
     * M12 的聚合任务就是这一类：它要遍历所有租户、再对每个租户调
     * M10 的 {@code serverIdsWithSamples(tenantId, …)}。
     *
     * <p>⚠️ 若不给它，调用方只有两条路，而<strong>两条都更糟</strong>：
     * <ul>
     *   <li>自己查租户表 —— <strong>违反模块边界</strong>（{@code AGENTS.md}：禁止跨模块的
     *       Mapper / Entity 访问）；</li>
     *   <li>从别处「猜」出租户清单 —— 那会漏租户，而<strong>漏掉的表现是「某个租户的曲线永远不动」</strong>
     *       （不报错、无测试红）。</li>
     * </ul>
     *
     * <h2>⚠️ 它<u>只</u>返回标识，不返回任何租户数据</h2>
     * <p>这是刻意的：调用方拿到 id 之后，<strong>仍然只能走各模块<u>带 tenantId</u> 的 api</strong>
     * 去取数据 —— 因此本方法<strong>不构成一条绕过租户隔离的读路径</strong>。
     * ⚠️ <strong>判据：平台级方法只交「钥匙的名字」，不交「钥匙能开的东西」。</strong>
     *
     * <p>⚠️ 分页而不是「一次全返回」：租户数会增长，而一个后台任务<strong>不该把
     * 整张租户表读进内存</strong>。调用方按 {@code pageNumber} 递增直到返回空列表。
     *
     * @param pageNumber 页码（<strong>从 1 开始</strong>）
     * @param pageSize   每页条数（&gt; 0）
     * @return 租户标识（<strong>按标识升序</strong>，便于调用方做稳定分页）
     */
    List<Long> listActiveTenantIds(int pageNumber, int pageSize);
}

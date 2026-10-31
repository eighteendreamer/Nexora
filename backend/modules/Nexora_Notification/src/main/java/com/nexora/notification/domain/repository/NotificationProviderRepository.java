package com.nexora.notification.domain.repository;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.notification.domain.model.NotificationChannel;
import com.nexora.notification.domain.model.NotificationProvider;
import com.nexora.notification.domain.model.ProviderSecret;
import java.util.Optional;

/**
 * Provider 仓储（{@code 03-database-design.md}）。
 *
 * <h2>⚠️ 不提供物理 {@code delete}</h2>
 * <p>历史投递行的 {@code provider_code} 指向本表 —— 删掉会让引用<strong>悬空</strong>，
 * 而「当时是通过谁发的」正是投递日志要回答的问题（{@code 04} §六）。
 */
public interface NotificationProviderRepository {

    /**
     * 按标识查（带租户过滤）。
     *
     * @param tenantId 租户标识
     * @param id       Provider 标识
     * @return Provider，不存在时为空
     */
    Optional<NotificationProvider> findById(long tenantId, long id);

    /**
     * 找出某个渠道上<strong>可直接使用</strong>的 Provider。
     *
     * <p>⚠️ 「可用」= {@code enabled} <strong>且</strong> {@code credential_ref IS NOT NULL}
     * —— 否则会选出一个<strong>注定失败</strong>的 Provider，
     * 而失败要到投递时才暴露。
     *
     * <p>⚠️⚠️ <strong>这条规则在本模块<u>只有这一份实现</u></strong>（就写在本方法的 SQL 条件里）——
     * 因此它的<strong>两条反例</strong>（停用 / 无凭据引用）必须由集成测试覆盖
     * （{@code NotificationPersistenceIntegrationTest.不可用的两条分支}），
     * 否则「有人删掉其中任一条件」不会有任何测试变红。
     *
     * <p>⚠️ 返回 {@code Optional} 而不是列表：投递时<strong>只用一个</strong> Provider
     * （多 Provider 的负载均衡不在本模块范围内，{@code 00-scope}）。
     *
     * @param tenantId 租户标识
     * @param channel  渠道（<strong>不得为 {@code IN_APP}</strong>）
     * @return 可用 Provider，没有时为空
     */
    Optional<NotificationProvider> findUsableByChannel(long tenantId, NotificationChannel channel);

    /**
     * 列表查询（<strong>不含凭据</strong> —— 见 {@code 04} §2.5）。
     *
     * @param tenantId 租户标识
     * @param channel  渠道过滤，{@code null} 表示全部
     * @param page     页码（从 1 开始）
     * @param pageSize 每页条数
     * @return 分页结果
     */
    /**
     * 按<strong>编码</strong>查（租户 + 渠道内唯一，{@code uk_notification_provider_code}）。
     *
     * <h2>⚠️⚠️ 为什么必须有这个方法</h2>
     * <p>{@code notification_delivery.provider_code} 存的是<strong>投递那一刻选中的 Provider 编码</strong>
     * （{@code 02} §2.2：投递行是快照）—— 定时任务要按它取回<strong>当时那份配置</strong>。
     *
     * <p>⚠️ 用 {@link #findUsableByChannel} 代替是<strong>错的</strong>：它会返回「当前可用的那一条」，
     * 而那可能与投递行里记的<strong>不是同一个</strong> ——
     * 症状是「换了 Provider 之后，历史待重试的投递发到了新的目标上」，而**不报错**。
     *
     * @param tenantId 租户标识
     * @param channel  渠道
     * @param code     Provider 编码
     * @return Provider（⚠️ 不过滤 {@code enabled} —— 投递行是历史快照，见上）
     */
    Optional<NotificationProvider> findByCode(
            long tenantId, NotificationChannel channel, String code);

    PageSlice<NotificationProvider> list(long tenantId, NotificationChannel channel, int page, int pageSize);

    /**
     * 插入并回填主键（{@code MEMORY.md} 2.11）。
     *
     * @param provider 新 Provider（{@code id} 为 {@code null}）
     * @return 带主键的 Provider
     */
    NotificationProvider insert(NotificationProvider provider);

    /**
     * 乐观锁更新。
     *
     * <p>⚠️⚠️ <strong>本方法不得改动凭据列</strong>：凭据不在聚合里，若映射时把它写成
     * {@code null}，则「改个端口」就会<b>静默清空凭据</b>（{@code updateByQuery(..., false, …)}
     * 的 {@code false} 表示<strong>不忽略 null</b>）。实现里显式保留库中现值。
     *
     * @param provider 带当前 {@code version} 的 Provider
     * @return 更新后的 Provider；版本不匹配时为空
     */
    Optional<NotificationProvider> updateWithVersion(NotificationProvider provider);

    /**
     * 读取 Provider 的凭据密文（投递路径用）。
     *
     * <p>⚠️ 按 {@code (tenantId, id)} 取而不是按编码：投递行里记的是
     * <strong>当时选中的那条</strong>，编码在租户内虽然唯一，但换过 Provider 之后
     * 同名编码可能指向另一行（{@code 02} §2.2 的快照语义）。
     *
     * @param tenantId 租户
     * @param providerId Provider 标识
     * @return 凭据（未配置时为空 {@code ProviderSecret}，不是 {@code Optional.empty()}）
     */
    ProviderSecret findSecret(long tenantId, long providerId);

    /**
     * 写入 / 清空凭据密文。
     *
     * <p>⚠️ 单独一个方法，<strong>不</strong>走 {@link #updateWithVersion}：
     * 换凭据不该推进配置的乐观锁版本（那会让「两个人同时改配置」变成互相 409），
     * 也不该因为「凭据没变」而让一次配置更新失败。
     *
     * @param tenantId 租户
     * @param providerId Provider 标识
     * @param ciphertext 密文；{@code null} 表示清空
     * @return 写入的行数（0 = Provider 不存在）
     */
    int updateSecret(long tenantId, long providerId, String ciphertext);
}

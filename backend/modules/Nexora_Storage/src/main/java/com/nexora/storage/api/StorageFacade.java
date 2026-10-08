package com.nexora.storage.api;

import java.util.Optional;

/**
 * 对象存储门面（<strong>M19 对外唯一的模块间契约</strong>）。
 *
 * <p>消费方：<strong>M07 Requirement / M08 Task / M09 TestCase</strong> ——
 * 它们的「登记附件元数据」要调 {@link #requireIssued}。
 *
 * <h2>⚠️⚠️ 本门面存在的理由是「把认可权也收回来」</h2>
 * <p>{@code 01-module-design} D2 把 <strong>key 的生成权</strong>收到了服务端
 * （客户端不再自选 key）。<strong>但那只做了一半</strong>：
 * 若登记时不校验「这个 key 是不是我们签发的」，攻击面只是从
 * 「自选任意 key」变成「<strong>自选别人签发的 key</strong>」。
 *
 * <p>{@link #requireIssued} 就是那另一半：
 * <ul>
 *   <li>键<strong>根本不存在</strong> → {@code 400 STORAGE_KEY_NOT_ISSUED}；</li>
 *   <li>键存在但属于<strong>别的租户</strong> → {@code 404}（
 *       <strong>不</strong>用 403 —— 403 会外泄「这个键存在」，{@code MEMORY.md} 4.10）；</li>
 *   <li>键已删除 → {@code 409 STORAGE_OBJECT_DELETED}。</li>
 * </ul>
 *
 * <h2>⚠️ 所有方法显式带 {@code tenantId}</h2>
 * <p>与仓储同源：不提供「不带租户」的重载 ——
 * 跨租户读<strong>不会报错</strong>，只会静默读到别人的数据。
 *
 * <h2>⚠️ 本门面<u>不</u>提供「预分配键」</h2>
 * <p>预分配由<strong>前端直接调 HTTP 端点</strong>（{@code 04-api-contract} 端点 1）。
 * 把它做成 Facade 方法会让<strong>两个入口并存</strong>，
 * 而它们迟早会在某一处漏掉权限检查。
 */
public interface StorageFacade {

    /**
     * 要求这个键是<strong>本平台签发过的</strong>且属于该租户。
     *
     * <p>⚠️ 消费方<strong>必须</strong>在「登记元数据」时调它 ——
     * 不调的话，「往别人的前缀里登记附件」是一件<strong>不报错</strong>的事
     * （{@code MEMORY.md} 4.10）。
     *
     * @param key      对象键（客户端回传的那个）
     * @param tenantId 当前租户
     * @throws com.nexora.core.common.exception.NexoraException 键非法 / 未签发 / 属于别的租户 / 已删除
     */
    void requireIssued(String key, long tenantId);

    /**
     * 读一个对象的快照。
     *
     * <p>⚠️ 消费方用它判断「字节到了没有」（{@code snapshot.isReady()}），
     * <strong>而不是</strong>自己去读库或听客户端说。
     *
     * @param tenantId 租户标识
     * @param key      对象键
     * @return 快照；不存在或不属于该租户时为空
     */
    Optional<StorageObjectSnapshot> findSnapshot(long tenantId, String key);
}

package com.nexora.storage.domain.repository;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.storage.domain.model.ObjectKey;
import com.nexora.storage.domain.model.StorageObject;
import com.nexora.storage.domain.model.StorageStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * 对象仓储（{@code 03-database-design.md}）。
 *
 * <p><strong>不提供物理 {@code delete}</strong> —— 本模块只有软删除
 * （{@code markDeleted} 置状态与 {@code deleted_at}）。用接口的形状<strong>强制</strong>这一点。
 *
 * <p><strong>所有「按业务查」的方法都显式带 {@code tenantId}</strong>：不提供
 * 「不带租户查全部」的重载 —— 否则调用方很容易写出跨租户查询，而这类越权
 * <strong>不会报错</strong>，只会静默读到别人的数据（{@code MEMORY.md} 2.8 的形态）。
 *
 * <p>⚠️ <strong>唯一的例外是 {@link #existsByKey}</strong> —— 它刻意跨租户，
 * 用途见该方法的说明。
 */
public interface StorageObjectRepository {

    /**
     * 按标识查（带租户过滤）。
     *
     * @param tenantId 租户标识
     * @param id       对象标识
     * @return 对象，不存在时为空
     */
    Optional<StorageObject> findById(long tenantId, long id);

    /**
     * 按键查（带租户过滤）。
     *
     * @param tenantId 租户标识
     * @param key      对象键
     * @return 对象，不存在时为空
     */
    Optional<StorageObject> findByKey(long tenantId, ObjectKey key);

    /**
     * 键是否已被签发过（<strong>⚠️ 刻意不带租户</strong>）。
     *
     * <h2>⚠️ 为什么允许这一处跨租户查询</h2>
     * <p>它<strong>只</strong>用于区分两种失败：
     * <ul>
     *   <li>键<strong>根本不存在</strong> → {@code 400 STORAGE_KEY_NOT_ISSUED}（客户端自选了键）；</li>
     *   <li>键存在但属于<strong>别的租户</strong> → {@code 404}（
     *       <strong>不</strong>用 403 —— 403 会外泄「这个键存在」，{@code MEMORY.md} 4.10）。</li>
     * </ul>
     * <p>⚠️ 它<strong>只返回布尔</strong>，不返回任何对象内容 ——
     * 因此「跨租户读到别人的数据」这件事在接口形状上就不可能。
     *
     * @param key 对象键
     * @return 是否存在（任意租户）
     */
    boolean existsByKey(ObjectKey key);

    /**
     * 列表查询。
     *
     * <p>⚠️ <strong>计数与列表必须用同一组条件</strong> ——
     * 否则会出现「列表有 3 条、总数说 10 条」（M09 踩过）。
     *
     * @param tenantId 租户标识
     * @param status   状态过滤，{@code null} 表示全部
     * @param page     页码（从 1 开始）
     * @param pageSize 每页条数
     * @return 分页结果
     */
    PageSlice<StorageObject> list(long tenantId, StorageStatus status, int page, int pageSize);

    /**
     * 插入并<strong>回填数据库生成的主键</strong>。
     *
     * <p>⚠️ <strong>必须返回带主键的对象</strong>（{@code MEMORY.md} 2.11）：
     * 判据是「调用方拿这个返回值能干什么」—— 答案若是「什么也干不了」，
     * 多半少了一次回填，而调用方接着就会自己去查一次。
     *
     * @param object 新对象（{@code id} 为 {@code null}）
     * @return 带主键的对象
     */
    StorageObject insert(StorageObject object);

    /**
     * 乐观锁更新。
     *
     * <p>⚠️ <strong>返回 {@code Optional.empty()} 而不是抛异常</strong> ——
     * 版本冲突是<strong>业务上的正常结果</strong>（有人先改了），
     * 用 {@code Optional} 强制调用方处理它。
     *
     * @param object 带当前 {@code version} 的对象
     * @return 更新后的对象；版本不匹配时为空
     */
    Optional<StorageObject> updateWithVersion(StorageObject object);

    /**
     * 扫描已到期的对象（{@code 03-database-design.md} §7.2 的清理任务用）。
     *
     * <p>⚠️ <strong>它刻意<u>不</u>带 {@code tenantId}</strong> ——
     * 清理是<strong>平台维护</strong>，要跨全部租户扫（{@code 06-event-contract} §4.1
     * 已论证「清理不代表租户对外产生副作用」）。
     * <p>⚠️ 因此本方法<strong>只返回候选</strong>，<strong>调用方必须逐个按租户再校验一次</strong>
     * 才能真正标记删除。
     *
     * @param before 截止时刻（{@code expires_at <= before}）
     * @param limit  单批上限
     * @return 候选对象
     */
    List<StorageObject> findExpired(Instant before, int limit);

    /**
     * 扫描「签发后长期未核实」的孤儿（同一清理任务用）。
     *
     * <p>⚠️ 同样<strong>不带 {@code tenantId}</strong>，同样<strong>只返回候选</strong>。
     *
     * @param before 截止时刻（{@code created_at < before}）
     * @param limit  单批上限
     * @return 候选对象
     */
    List<StorageObject> findOrphans(Instant before, int limit);
}

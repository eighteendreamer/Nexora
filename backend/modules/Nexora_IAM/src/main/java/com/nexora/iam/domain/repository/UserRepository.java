package com.nexora.iam.domain.repository;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.iam.domain.model.User;
import com.nexora.iam.domain.model.UserStatus;
import com.nexora.iam.domain.model.Username;
import java.util.Optional;

/**
 * 用户账号仓储。
 *
 * <p>接口定义在领域层、实现放在 {@code adapter/output/persistence}——依赖倒置，
 * 保证领域层不依赖 MyBatis-Flex。
 *
 * <p><strong>所有方法都带 {@code tenantId}</strong>：账号是租户级的，
 * 只按主键查询会绕过租户隔离，一旦调用方传入外部租户的标识就会静默串数据。
 *
 * <p>保存操作需保证乐观锁语义：并发修改同一账号时，后者应失败而不是覆盖。
 */
public interface UserRepository {

    /**
     * 保存账号（新增或更新）。
     *
     * @param user 账号聚合
     * @return 保存后的账号，已回填主键
     */
    User save(User user);

    /**
     * 按租户与主键查询。
     *
     * @param tenantId 租户标识
     * @param userId   用户标识
     * @return 账号，不存在或不属于该租户时为空
     */
    Optional<User> findById(long tenantId, long userId);

    /**
     * 按租户与登录名查询。
     *
     * @param tenantId 租户标识
     * @param username 登录名
     * @return 账号，不存在时为空
     */
    Optional<User> findByUsername(long tenantId, Username username);

    /**
     * 判断登录名在租户内是否已被占用。
     *
     * @param tenantId 租户标识
     * @param username 登录名
     * @return 已存在返回 {@code true}
     */
    boolean existsByUsername(long tenantId, Username username);

    /**
     * 统计<strong>全部租户</strong>的账号总数。
     *
     * <p>刻意不带 {@code tenantId}：这是本仓储<strong>唯一</strong>跨租户的读方法，
     * 服务于「全新部署」这一平台级判断——{@code PlatformAdminBootstrapInitializer}
     * 用它决定是否建立首个平台管理员。平台管理员不属于任何租户，
     * 「系统里有没有用户」自然也不能按租户提问，否则永远查不到自己刚建出来的账号。
     *
     * <p>除引导外不得使用：业务查询一律走 {@link #page} 等带租户的方法。
     *
     * @return 账号总数
     */
    long countAll();

    /**
     * 分页查询租户下的账号。
     *
     * @param tenantId   租户标识
     * @param status     状态筛选，为 {@code null} 表示不筛选
     * @param keyword    关键字，匹配登录名或显示名，为 {@code null} 表示不筛选
     * @param pageNumber 页码，从 1 开始
     * @param pageSize   每页条数
     * @return 分页结果
     */
    PageSlice<User> page(
            long tenantId, UserStatus status, String keyword, int pageNumber, int pageSize);
}

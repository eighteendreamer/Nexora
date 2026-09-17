package com.nexora.iam.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.iam.domain.IamErrorCode;
import com.nexora.iam.domain.model.User;
import com.nexora.iam.domain.model.UserStatus;
import com.nexora.iam.domain.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用户账号读用例。
 */
@Service
@Transactional(readOnly = true)
public class UserQueryService {

    private final UserRepository userRepository;

    public UserQueryService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    /**
     * 分页查询租户下的账号。
     *
     * @param tenantId   租户标识
     * @param status     状态筛选，为 {@code null} 表示不筛选
     * @param keyword    关键字，匹配登录名或显示名
     * @param pageNumber 页码，从 1 开始
     * @param pageSize   每页条数
     * @return 分页结果
     */
    public PageSlice<User> pageUsers(
            long tenantId, UserStatus status, String keyword, int pageNumber, int pageSize) {
        return userRepository.page(tenantId, status, keyword, pageNumber, pageSize);
    }

    /**
     * 查询账号详情。
     *
     * @param tenantId 租户标识
     * @param userId   用户标识
     * @return 账号聚合
     * @throws NexoraException 账号不存在
     */
    public User getUser(long tenantId, long userId) {
        return userRepository
                .findById(tenantId, userId)
                .orElseThrow(() -> new NexoraException(
                        IamErrorCode.IAM_USER_NOT_FOUND, "用户不存在，id=" + userId));
    }
}

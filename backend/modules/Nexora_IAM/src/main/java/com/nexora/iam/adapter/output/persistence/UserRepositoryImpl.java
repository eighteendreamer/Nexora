package com.nexora.iam.adapter.output.persistence;

import static com.nexora.iam.adapter.output.persistence.entity.table.UserEntityTableDef.USER_ENTITY;

import com.mybatisflex.core.paginate.Page;
import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.iam.adapter.output.persistence.entity.UserEntity;
import com.nexora.iam.adapter.output.persistence.mapper.UserMapper;
import com.nexora.iam.domain.model.DisplayName;
import com.nexora.iam.domain.model.Email;
import com.nexora.iam.domain.model.PasswordHash;
import com.nexora.iam.domain.model.Phone;
import com.nexora.iam.domain.model.User;
import com.nexora.iam.domain.model.UserStatus;
import com.nexora.iam.domain.model.Username;
import com.nexora.iam.domain.repository.UserRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 用户账号仓储实现（MyBatis-Flex）。
 *
 * <p>领域模型与持久化实体在此相互转换，保证领域层不出现任何框架类型。
 * 所有查询强制携带 {@code tenantId}：账号是租户级的，只按主键查询会绕过租户隔离。
 */
@Repository
public class UserRepositoryImpl implements UserRepository {

    private final UserMapper userMapper;

    public UserRepositoryImpl(UserMapper userMapper) {
        this.userMapper = userMapper;
    }

    @Override
    public User save(User user) {
        UserEntity entity = toEntity(user);
        if (entity.getId() == null) {
            userMapper.insert(entity);
            user.assignId(entity.getId());
        } else {
            // version 列由 @Column(version = true) 声明，
            // MyBatis-Flex 在更新时自动附加 version 条件并递增
            userMapper.update(entity, false);
        }
        return user;
    }

    @Override
    public Optional<User> findById(long tenantId, long userId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(USER_ENTITY.ID.eq(userId))
                .and(USER_ENTITY.TENANT_ID.eq(tenantId));
        return Optional.ofNullable(userMapper.selectOneByQuery(wrapper))
                .map(UserRepositoryImpl::toDomain);
    }

    @Override
    public Optional<User> findByUsername(long tenantId, Username username) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(USER_ENTITY.TENANT_ID.eq(tenantId))
                .and(USER_ENTITY.USERNAME.eq(username.value()));
        return Optional.ofNullable(userMapper.selectOneByQuery(wrapper))
                .map(UserRepositoryImpl::toDomain);
    }

    @Override
    public boolean existsByUsername(long tenantId, Username username) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(USER_ENTITY.TENANT_ID.eq(tenantId))
                .and(USER_ENTITY.USERNAME.eq(username.value()));
        return userMapper.selectCountByQuery(wrapper) > 0L;
    }

    @Override
    public long countAll() {
        // 空条件即「全部租户」：用于平台管理员引导判断系统是否一个用户都没有
        return userMapper.selectCountByQuery(QueryWrapper.create());
    }

    @Override
    public PageSlice<User> page(
            long tenantId, UserStatus status, String keyword, int pageNumber, int pageSize) {
        QueryWrapper wrapper = QueryWrapper.create().where(USER_ENTITY.TENANT_ID.eq(tenantId));
        if (status != null) {
            wrapper.and(USER_ENTITY.STATUS.eq(status.name()));
        }
        if (keyword != null && !keyword.isBlank()) {
            String pattern = "%" + keyword.trim() + "%";
            wrapper.and(USER_ENTITY.USERNAME.like(pattern)
                    .or(USER_ENTITY.DISPLAY_NAME.like(pattern)));
        }
        wrapper.orderBy(USER_ENTITY.CREATED_AT.desc());

        Page<UserEntity> page = userMapper.paginate(pageNumber, pageSize, wrapper);
        List<User> users = page.getRecords().stream().map(UserRepositoryImpl::toDomain).toList();
        return new PageSlice<>(users, page.getTotalRow(), pageNumber, pageSize);
    }

    private static UserEntity toEntity(User user) {
        UserEntity entity = new UserEntity();
        entity.setId(user.getId());
        entity.setTenantId(user.getTenantId());
        entity.setUsername(user.getUsername().value());
        entity.setDisplayName(user.getDisplayName().value());
        entity.setPasswordHash(user.getPasswordHash().value());
        entity.setEmail(user.getEmail() == null ? null : user.getEmail().value());
        entity.setPhone(user.getPhone() == null ? null : user.getPhone().value());
        entity.setStatus(user.getStatus().name());
        entity.setFailedAttempts(user.getFailedAttempts());
        entity.setLockedUntil(user.getLockedUntil());
        entity.setLastLoginAt(user.getLastLoginAt());
        entity.setVersion(user.getVersion());
        entity.setCreatedAt(user.getCreatedAt());
        entity.setCreatedBy(user.getCreatedBy());
        entity.setUpdatedAt(user.getUpdatedAt());
        entity.setUpdatedBy(user.getUpdatedBy());
        return entity;
    }

    private static User toDomain(UserEntity entity) {
        return User.rehydrate(
                entity.getId(),
                entity.getTenantId(),
                Username.of(entity.getUsername()),
                DisplayName.of(entity.getDisplayName()),
                PasswordHash.of(entity.getPasswordHash()),
                Email.ofNullable(entity.getEmail()),
                Phone.ofNullable(entity.getPhone()),
                UserStatus.valueOf(entity.getStatus()),
                entity.getFailedAttempts() == null ? 0 : entity.getFailedAttempts(),
                entity.getLockedUntil(),
                entity.getLastLoginAt(),
                entity.getVersion() == null ? 0L : entity.getVersion(),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy());
    }
}

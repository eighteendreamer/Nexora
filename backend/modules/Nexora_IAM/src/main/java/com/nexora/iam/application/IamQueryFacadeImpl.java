package com.nexora.iam.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.api.DataScopeSnapshot;
import com.nexora.iam.api.IamQueryFacade;
import com.nexora.iam.api.MenuSnapshot;
import com.nexora.iam.api.RoleSnapshot;
import com.nexora.iam.api.UserSnapshot;
import com.nexora.iam.application.query.MenuTreeNode;
import com.nexora.iam.domain.model.DataScope;
import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.User;
import com.nexora.iam.domain.model.Username;
import com.nexora.iam.domain.repository.UserRepository;
import com.nexora.iam.domain.service.DataScopeResolver;
import com.nexora.iam.domain.service.EffectivePermissionResolver;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 身份与访问管理查询门面实现。
 *
 * <p>刻意不复用 {@link AuthQueryService} / {@link UserQueryService}：
 * 门面的语义是「查不到就返回空」，而查询用例对「不存在」是当作错误抛出的。
 * 两者的失败语义不同，强行复用会让一方扭曲自己的语义——这与 M01/M02 在同名
 * 实现上的取舍一致。
 *
 * <p>实现放在 {@code application} 而非 {@code api}：api 包是对外契约，
 * 架构测试禁止它依赖领域模型，因此转换逻辑必须在包外。
 */
@Service
@Transactional(readOnly = true)
public class IamQueryFacadeImpl implements IamQueryFacade {

    private final UserRepository userRepository;
    private final AuthQueryService authQueryService;
    private final EffectivePermissionResolver effectivePermissionResolver;
    private final DataScopeResolver dataScopeResolver;

    public IamQueryFacadeImpl(
            UserRepository userRepository,
            AuthQueryService authQueryService,
            EffectivePermissionResolver effectivePermissionResolver,
            DataScopeResolver dataScopeResolver) {
        this.userRepository = userRepository;
        this.authQueryService = authQueryService;
        this.effectivePermissionResolver = effectivePermissionResolver;
        this.dataScopeResolver = dataScopeResolver;
    }

    @Override
    public Optional<UserSnapshot> findUser(long tenantId, long userId) {
        return userRepository.findById(tenantId, userId).map(IamQueryFacadeImpl::toUserSnapshot);
    }

    @Override
    public Optional<UserSnapshot> findUserByUsername(long tenantId, String username) {
        if (username == null || username.isBlank()) {
            return Optional.empty();
        }
        Username value;
        try {
            value = Username.of(username);
        } catch (NexoraException invalid) {
            // 格式非法的登录名不可能存在于库中，直接判定为「未找到」
            return Optional.empty();
        }
        return userRepository.findByUsername(tenantId, value).map(IamQueryFacadeImpl::toUserSnapshot);
    }

    @Override
    public List<RoleSnapshot> listRoles(long tenantId, long userId, long organizationId) {
        return effectivePermissionResolver.resolveEffectiveRoles(tenantId, userId, organizationId)
                .stream()
                .map(IamQueryFacadeImpl::toRoleSnapshot)
                .toList();
    }

    @Override
    public Set<String> effectivePermissions(long tenantId, long userId, long organizationId) {
        return effectivePermissionResolver.resolve(tenantId, userId, organizationId);
    }

    @Override
    public Optional<DataScopeSnapshot> resolveDataScope(
            long tenantId, long userId, long organizationId) {
        if (userRepository.findById(tenantId, userId).isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(toDataScopeSnapshot(
                dataScopeResolver.resolve(tenantId, userId, organizationId)));
    }

    @Override
    public List<MenuSnapshot> visibleMenus(long tenantId, long userId) {
        return authQueryService.visibleMenus(tenantId, userId).stream()
                .map(IamQueryFacadeImpl::toMenuSnapshot)
                .toList();
    }

    // ------------------------------------------------------------ 内部

    private static UserSnapshot toUserSnapshot(User user) {
        return new UserSnapshot(
                user.getId(),
                user.getTenantId(),
                user.getUsername().value(),
                user.getDisplayName().value(),
                user.getEmail() == null ? null : user.getEmail().value(),
                user.getPhone() == null ? null : user.getPhone().value(),
                user.getStatus().name(),
                user.canLogin(),
                user.getLastLoginAt());
    }

    private static RoleSnapshot toRoleSnapshot(Role role) {
        return new RoleSnapshot(
                role.getId(),
                role.getTenantId(),
                role.getCode().value(),
                role.getName().value(),
                role.getScope().name(),
                role.isBuiltIn());
    }

    private static DataScopeSnapshot toDataScopeSnapshot(DataScope scope) {
        return new DataScopeSnapshot(
                scope.type().name(),
                scope.organizationIds(),
                scope.departmentIds(),
                scope.selfUserId());
    }

    private static MenuSnapshot toMenuSnapshot(MenuTreeNode node) {
        return new MenuSnapshot(
                node.id(),
                node.parentId(),
                node.code(),
                node.name(),
                node.type(),
                node.path(),
                node.permissionCode(),
                node.sortOrder(),
                node.children().stream().map(IamQueryFacadeImpl::toMenuSnapshot).toList());
    }
}

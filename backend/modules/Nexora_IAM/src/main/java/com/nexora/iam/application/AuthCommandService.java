package com.nexora.iam.application;

import cn.dev33.satoken.stp.StpUtil;
import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantSession;
import com.nexora.iam.application.command.ChangeOwnPasswordCommand;
import com.nexora.iam.application.command.LoginCommand;
import com.nexora.iam.application.query.LoginResult;
import com.nexora.iam.domain.IamErrorCode;
import com.nexora.iam.domain.event.UserLoggedInEvent;
import com.nexora.iam.domain.event.UserLoggedOutEvent;
import com.nexora.iam.domain.event.UserLoginFailedEvent;
import com.nexora.iam.domain.model.PasswordHash;
import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.User;
import com.nexora.iam.domain.model.UserStatus;
import com.nexora.iam.domain.model.Username;
import com.nexora.iam.domain.repository.UserRepository;
import com.nexora.iam.domain.service.EffectivePermissionResolver;
import com.nexora.iam.domain.service.LoginAttemptPolicy;
import com.nexora.iam.domain.service.PasswordEncoder;
import com.nexora.iam.domain.service.PasswordPolicy;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 认证写用例：登录、登出、自助改密。
 *
 * <p>对应 {@code 04-api-contract.md} §2。认证是<strong>唯一</strong>允许在没有
 * 登录态时被调用的路径，因此本服务承担登录失败的计数与锁定，
 * 并把「谁在什么时候登录/登出」交给 M05 Audit。
 *
 * <p><strong>凭据纪律</strong>：明文密码只在本类方法栈内存在，用后即弃；
 * 事件、审计与响应里都不出现密码或其散列（实施文档 §57）。
 */
@Service
public class AuthCommandService {

    private final UserRepository userRepository;
    private final PasswordPolicy passwordPolicy;
    private final PasswordEncoder passwordEncoder;
    private final LoginAttemptPolicy loginAttemptPolicy;
    private final EffectivePermissionResolver effectivePermissionResolver;
    private final ApplicationEventPublisher eventPublisher;
    private final AuditEventPublisher auditPublisher;
    private final String tokenName;
    private final long tokenExpiresIn;

    @SuppressWarnings("checkstyle:ParameterNumber")
    public AuthCommandService(
            UserRepository userRepository,
            PasswordPolicy passwordPolicy,
            PasswordEncoder passwordEncoder,
            LoginAttemptPolicy loginAttemptPolicy,
            EffectivePermissionResolver effectivePermissionResolver,
            ApplicationEventPublisher eventPublisher,
            AuditEventPublisher auditPublisher,
            @Value("${sa-token.token-name:nexora-token}") String tokenName,
            @Value("${sa-token.timeout:2592000}") long tokenExpiresIn) {
        this.userRepository = userRepository;
        this.passwordPolicy = passwordPolicy;
        this.passwordEncoder = passwordEncoder;
        this.loginAttemptPolicy = loginAttemptPolicy;
        this.effectivePermissionResolver = effectivePermissionResolver;
        this.eventPublisher = eventPublisher;
        this.auditPublisher = auditPublisher;
        this.tokenName = tokenName;
        this.tokenExpiresIn = tokenExpiresIn;
    }

    /**
     * 登录。
     *
     * <p>失败语义刻意分三档：
     * <ul>
     *   <li>账号不存在 / 密码错误 → {@code IAM_INVALID_CREDENTIALS}，
     *       <strong>不区分原因</strong>，避免泄露账号是否存在（决策 D25）；</li>
     *   <li>账号已禁用 → {@code IAM_USER_DISABLED}；</li>
     *   <li>账号已锁定或本次失败触发锁定 → {@code IAM_USER_LOCKED}（423），含解锁时间。</li>
     * </ul>
     *
     * @param tenantId 租户标识，登录名在租户内唯一
     * @param command  登录命令
     * @return 令牌、用户、角色与有效权限
     * @throws NexoraException 登录失败
     */
    // 正常拒绝也必须提交失败次数；仅豁免本方法专用类型，其他异常仍默认回滚。
    @Transactional(noRollbackFor = LoginRejectedException.class)
    public LoginResult login(long tenantId, LoginCommand command) {
        String rawUsername = command.username() == null ? "" : command.username().trim();
        User user = findUserByUsername(tenantId, rawUsername);
        if (user == null) {
            recordLoginFailure(tenantId, rawUsername, "账号不存在");
            throw new NexoraException(IamErrorCode.IAM_INVALID_CREDENTIALS);
        }
        if (user.getStatus() == UserStatus.DISABLED) {
            recordLoginFailure(tenantId, rawUsername, "账号已禁用");
            throw new NexoraException(
                    IamErrorCode.IAM_USER_DISABLED, "账号 " + rawUsername + " 已禁用");
        }
        if (user.isLocked()) {
            recordLoginFailure(tenantId, rawUsername, "账号已锁定");
            throw lockedException(rawUsername, user.getLockedUntil());
        }
        if (!passwordEncoder.matches(command.password(), user.getPasswordHash())) {
            boolean locked = user.recordLoginFailure(
                    loginAttemptPolicy.maxAttempts(), loginAttemptPolicy.lockDuration());
            userRepository.save(user);
            recordLoginFailure(tenantId, rawUsername, locked ? "连续失败达阈值" : "密码错误");
            if (locked) {
                throw lockedException(rawUsername, user.getLockedUntil());
            }
            throw new LoginRejectedException(
                    IamErrorCode.IAM_INVALID_CREDENTIALS, IamErrorCode.IAM_INVALID_CREDENTIALS.message());
        }

        user.recordLoginSuccess(Instant.now());
        userRepository.save(user);
        StpUtil.login(user.getId());
        // O-1：把租户写进会话。此后各请求由租户拦截器从会话还原，前端不再需要维护租户头。
        // 必须在 StpUtil.login 之后——会话是随登录态一起建立的，之前写等于写进一个空壳。
        TenantSession.bind(user.getId(), String.valueOf(tenantId));
        String token = StpUtil.getTokenValue();
        eventPublisher.publishEvent(
                UserLoggedInEvent.of(tenantId, user.getId(), user.getUsername().value()));
        CommandSupport.audit(
                auditPublisher,
                "iam",
                "iam.auth.login",
                String.valueOf(user.getId()),
                false,
                "登录成功，登录名 " + user.getUsername().value());

        List<Role> roles = effectivePermissionResolver.resolveEffectiveRoles(
                tenantId, user.getId(), 0L);
        Set<String> permissions = effectivePermissionResolver.resolve(tenantId, user.getId(), 0L);
        return new LoginResult(
                token,
                tokenName,
                tokenExpiresIn,
                user,
                roles.stream().map(role -> role.getCode().value()).toList(),
                permissions);
    }

    /**
     * 登出。
     *
     * @param tenantId   租户标识
     * @param operatorId 当前操作人标识
     * @throws NexoraException 未登录
     */
    @Transactional
    public void logout(long tenantId, String operatorId) {
        Long userId = OperatorSupport.parseUserId(operatorId);
        if (userId == null) {
            throw new NexoraException(ErrorCode.UNAUTHORIZED, "未登录，无法登出");
        }
        // O-1：先清会话中的租户，再注销登录态。顺序不能反——注销后会话已不可寻址，
        // 留在里面的租户会变成「下次登录若未覆盖就沿用」的残留，而残留不报错、只串租户。
        TenantSession.clear(userId);
        StpUtil.logout();
        eventPublisher.publishEvent(UserLoggedOutEvent.of(tenantId, userId));
        CommandSupport.audit(
                auditPublisher, "iam", "iam.auth.logout", String.valueOf(userId), false, "登出成功");
    }

    /**
     * 自助改密。
     *
     * <p>必须校验原密码：否则拿到会话的人可以静默改掉密码把账号据为己有。
     * 改密后<strong>强制失效该用户的全部会话</strong>（决策 D29）——
     * 改密的常见动机正是「怀疑密码已泄露」，此时保留旧会话等于没有补救。
     *
     * @param tenantId 租户标识
     * @param userId   当前登录用户标识
     * @param command  改密命令
     * @throws NexoraException 原密码错误或新密码不满足强度
     */
    @Transactional
    public void changeOwnPassword(long tenantId, long userId, ChangeOwnPasswordCommand command) {
        User user = userRepository
                .findById(tenantId, userId)
                .orElseThrow(() -> new NexoraException(
                        IamErrorCode.IAM_USER_NOT_FOUND, "用户不存在，id=" + userId));
        passwordPolicy.assertMatches(command.oldPassword(), user.getPasswordHash(), passwordEncoder);
        PasswordHash newHash = passwordPolicy.encode(command.newPassword(), passwordEncoder);
        user.changePassword(newHash, String.valueOf(userId));
        userRepository.save(user);
        CommandSupport.publish(eventPublisher, user.pullDomainEvents());
        CommandSupport.audit(
                auditPublisher, "iam", "iam.auth.password.change", String.valueOf(userId), false, "自助改密");
        StpUtil.logout(userId);
    }

    // ------------------------------------------------------------ 内部

    private User findUserByUsername(long tenantId, String rawUsername) {
        Username username;
        try {
            username = Username.of(rawUsername);
        } catch (NexoraException invalid) {
            // 格式非法的登录名不可能存在于库中，与「账号不存在」同路处理，
            // 同样返回 IAM_INVALID_CREDENTIALS，不额外暴露格式规则
            return null;
        }
        return userRepository.findByUsername(tenantId, username).orElse(null);
    }

    private void recordLoginFailure(long tenantId, String rawUsername, String reason) {
        eventPublisher.publishEvent(UserLoginFailedEvent.of(tenantId, rawUsername, reason));
        CommandSupport.audit(
                auditPublisher,
                "iam",
                "iam.auth.login.failed",
                rawUsername,
                false,
                "登录失败：" + reason);
    }

    private NexoraException lockedException(String username, Instant lockedUntil) {
        return new LoginRejectedException(
                IamErrorCode.IAM_USER_LOCKED,
                "账号 " + username + " 已锁定，解锁时间：" + lockedUntil);
    }

    /** 仅表示已完成失败记录的正常登录拒绝，不用于包装存储或其他业务故障。 */
    private static final class LoginRejectedException extends NexoraException {

        private static final long serialVersionUID = 1L;

        private LoginRejectedException(IamErrorCode errorCode, String message) {
            super(errorCode, message);
        }
    }
}

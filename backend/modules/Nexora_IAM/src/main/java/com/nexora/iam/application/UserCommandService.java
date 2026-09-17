package com.nexora.iam.application;

import cn.dev33.satoken.stp.StpUtil;
import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.application.command.CreateUserCommand;
import com.nexora.iam.application.command.DisableUserCommand;
import com.nexora.iam.application.command.ResetPasswordCommand;
import com.nexora.iam.application.command.UpdateUserCommand;
import com.nexora.iam.domain.IamErrorCode;
import com.nexora.iam.domain.model.DisplayName;
import com.nexora.iam.domain.model.Email;
import com.nexora.iam.domain.model.PasswordHash;
import com.nexora.iam.domain.model.Phone;
import com.nexora.iam.domain.model.User;
import com.nexora.iam.domain.model.Username;
import com.nexora.iam.domain.repository.UserRepository;
import com.nexora.iam.domain.service.PasswordEncoder;
import com.nexora.iam.domain.service.PasswordPolicy;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用户账号写用例。
 *
 * <p>对应 {@code 04-api-contract.md} §3。三条纪律：
 * <ol>
 *   <li><strong>登录名不可修改</strong>：它是审计与排障的稳定标识；</li>
 *   <li><strong>密码只经 {@link PasswordPolicy} 校验后散列存储</strong>，
 *       明文不落库、不进日志、不进事件；</li>
 *   <li><strong>高危操作需二次确认</strong>：禁用、重置他人密码。</li>
 * </ol>
 */
@Service
public class UserCommandService {

    private final UserRepository userRepository;
    private final PasswordPolicy passwordPolicy;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher eventPublisher;
    private final AuditEventPublisher auditPublisher;

    @SuppressWarnings("checkstyle:ParameterNumber")
    public UserCommandService(
            UserRepository userRepository,
            PasswordPolicy passwordPolicy,
            PasswordEncoder passwordEncoder,
            ApplicationEventPublisher eventPublisher,
            AuditEventPublisher auditPublisher) {
        this.userRepository = userRepository;
        this.passwordPolicy = passwordPolicy;
        this.passwordEncoder = passwordEncoder;
        this.eventPublisher = eventPublisher;
        this.auditPublisher = auditPublisher;
    }

    /**
     * 创建账号。
     *
     * @param tenantId   租户标识
     * @param command    创建命令
     * @param operatorId 操作人
     * @return 新建的账号
     * @throws NexoraException 登录名已存在或密码不满足强度
     */
    @Transactional
    public User createUser(long tenantId, CreateUserCommand command, String operatorId) {
        Username username = Username.of(command.username());
        if (userRepository.existsByUsername(tenantId, username)) {
            throw new NexoraException(
                    IamErrorCode.IAM_USERNAME_DUPLICATED,
                    "登录名 " + username.value() + " 在该租户内已存在");
        }
        PasswordHash hash = passwordPolicy.encode(command.password(), passwordEncoder);
        User user = User.create(
                tenantId,
                username,
                DisplayName.of(command.displayName()),
                hash,
                Email.ofNullable(command.email()),
                Phone.ofNullable(command.phone()),
                operatorId);
        userRepository.save(user);
        CommandSupport.publish(eventPublisher, user.pullDomainEvents());
        CommandSupport.audit(
                auditPublisher,
                "iam",
                "iam.user.create",
                String.valueOf(user.getId()),
                false,
                "创建账号 " + username.value());
        return user;
    }

    /**
     * 修改账号资料。登录名与密码不在此路径。
     *
     * @param tenantId   租户标识
     * @param userId     用户标识
     * @param command    修改命令
     * @param operatorId 操作人
     * @return 修改后的账号
     * @throws NexoraException 账号不存在
     */
    @Transactional
    public User updateUser(
            long tenantId, long userId, UpdateUserCommand command, String operatorId) {
        User user = requireUser(tenantId, userId);
        if (command.displayName() != null && !command.displayName().isBlank()) {
            user.changeDisplayName(DisplayName.of(command.displayName()), operatorId);
        }
        if (command.email() != null || command.phone() != null) {
            user.updateContact(
                    Email.ofNullable(command.email()), Phone.ofNullable(command.phone()), operatorId);
        }
        userRepository.save(user);
        CommandSupport.publish(eventPublisher, user.pullDomainEvents());
        return user;
    }

    /**
     * 禁用账号（高危，需二次确认）。
     *
     * @param tenantId   租户标识
     * @param userId     用户标识
     * @param command    禁用命令
     * @param operatorId 操作人
     * @return 禁用后的账号
     * @throws NexoraException 账号不存在或未二次确认
     */
    @Transactional
    public User disableUser(
            long tenantId, long userId, DisableUserCommand command, String operatorId) {
        CommandSupport.requireConfirmed(command.confirmed(), "禁用用户");
        User user = requireUser(tenantId, userId);
        user.disable(command.reason(), operatorId);
        userRepository.save(user);
        CommandSupport.publish(eventPublisher, user.pullDomainEvents());
        CommandSupport.audit(
                auditPublisher, "iam", "iam.user.disable", String.valueOf(userId), true, command.reason());
        StpUtil.logout(userId);
        return user;
    }

    /**
     * 启用账号。
     *
     * @param tenantId   租户标识
     * @param userId     用户标识
     * @param operatorId 操作人
     * @return 启用后的账号
     * @throws NexoraException 账号不存在或状态不允许
     */
    @Transactional
    public User enableUser(long tenantId, long userId, String operatorId) {
        User user = requireUser(tenantId, userId);
        user.enable(operatorId);
        userRepository.save(user);
        CommandSupport.publish(eventPublisher, user.pullDomainEvents());
        CommandSupport.audit(
                auditPublisher, "iam", "iam.user.enable", String.valueOf(userId), false, "启用账号");
        return user;
    }

    /**
     * 解锁账号。
     *
     * <p>正常路径下锁定会到期自动解除，本方法用于管理员提前放行。
     *
     * @param tenantId   租户标识
     * @param userId     用户标识
     * @param operatorId 操作人
     * @return 解锁后的账号
     * @throws NexoraException 账号不存在或状态不允许
     */
    @Transactional
    public User unlockUser(long tenantId, long userId, String operatorId) {
        User user = requireUser(tenantId, userId);
        user.unlock(operatorId);
        userRepository.save(user);
        CommandSupport.publish(eventPublisher, user.pullDomainEvents());
        CommandSupport.audit(
                auditPublisher, "iam", "iam.user.unlock", String.valueOf(userId), false, "解锁账号");
        return user;
    }

    /**
     * 重置他人密码（高危，需二次确认）。
     *
     * <p>审计只记录<strong>操作人、目标用户、时间</strong>，绝不记录新密码
     * （{@code 05-permission-matrix.md} §6）。重置后强制失效目标用户的全部会话——
     * 否则「接管账号」的旧会话仍然有效，重置就失去意义。
     *
     * @param tenantId   租户标识
     * @param userId     目标用户标识
     * @param command    重置命令
     * @param operatorId 操作人
     * @return 重置后的账号
     * @throws NexoraException 账号不存在或未二次确认
     */
    @Transactional
    public User resetPassword(
            long tenantId, long userId, ResetPasswordCommand command, String operatorId) {
        CommandSupport.requireConfirmed(command.confirmed(), "重置他人密码");
        User user = requireUser(tenantId, userId);
        PasswordHash hash = passwordPolicy.encode(command.newPassword(), passwordEncoder);
        user.changePassword(hash, operatorId);
        userRepository.save(user);
        CommandSupport.publish(eventPublisher, user.pullDomainEvents());
        CommandSupport.audit(
                auditPublisher,
                "iam",
                "iam.user.reset-password",
                String.valueOf(userId),
                true,
                "由 " + operatorId + " 重置密码");
        StpUtil.logout(userId);
        return user;
    }

    // ------------------------------------------------------------ 内部

    private User requireUser(long tenantId, long userId) {
        return userRepository
                .findById(tenantId, userId)
                .orElseThrow(() -> new NexoraException(
                        IamErrorCode.IAM_USER_NOT_FOUND, "用户不存在，id=" + userId));
    }
}

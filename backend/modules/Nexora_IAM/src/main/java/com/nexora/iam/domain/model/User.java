package com.nexora.iam.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.domain.IamErrorCode;
import com.nexora.iam.domain.event.UserCreatedEvent;
import com.nexora.iam.domain.event.UserDisabledEvent;
import com.nexora.iam.domain.event.UserEnabledEvent;
import com.nexora.iam.domain.event.UserPasswordChangedEvent;
import com.nexora.iam.domain.event.UserUnlockedEvent;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 用户账号聚合根。
 *
 * <p>对应 {@code 02-domain-model.md} §2。充血模型：状态字段不对外暴露 setter，
 * 所有状态变更必须经过行为方法，由聚合自身校验流转合法性
 * （AGENTS.md：同一规则、状态机只能有一个可信实现）。
 *
 * <p>账号是<strong>租户级</strong>的，可跨企业（决策 D2）：一个集团 IT 管理员
 * 可同时管 A、B 两个企业，若把账号绑死在单个企业，这类人只能开两个账号。
 * 企业归属由 {@code iam_user_role.scope_id} 表达，账号本身不带企业列。
 *
 * <p><strong>凭据</strong>：只持有 {@link PasswordHash}，永不持有明文。
 * 本类不覆盖 {@code toString()}，避免散列随日志外泄。
 */
public class User {

    /** 已收集但尚未发布的领域事件。 */
    private final List<Object> domainEvents = new ArrayList<>();

    private Long id;
    private final Long tenantId;
    private final Username username;
    private DisplayName displayName;
    private PasswordHash passwordHash;
    private Email email;
    private Phone phone;
    private UserStatus status;
    private int failedAttempts;
    private Instant lockedUntil;
    private Instant lastLoginAt;
    private long version;
    private final Instant createdAt;
    private final String createdBy;
    private Instant updatedAt;
    private String updatedBy;

    @SuppressWarnings("checkstyle:ParameterNumber")
    private User(
            Long id,
            Long tenantId,
            Username username,
            DisplayName displayName,
            PasswordHash passwordHash,
            Email email,
            Phone phone,
            UserStatus status,
            int failedAttempts,
            Instant lockedUntil,
            Instant lastLoginAt,
            long version,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy) {
        this.id = id;
        this.tenantId = Objects.requireNonNull(tenantId, "租户标识不能为空");
        this.username = Objects.requireNonNull(username, "登录名不能为空");
        this.displayName = Objects.requireNonNull(displayName, "显示名不能为空");
        this.passwordHash = Objects.requireNonNull(passwordHash, "密码散列不能为空");
        this.email = email;
        this.phone = phone;
        this.status = Objects.requireNonNull(status, "用户状态不能为空");
        this.failedAttempts = failedAttempts;
        this.lockedUntil = lockedUntil;
        this.lastLoginAt = lastLoginAt;
        this.version = version;
        this.createdAt = createdAt;
        this.createdBy = createdBy;
        this.updatedAt = updatedAt;
        this.updatedBy = updatedBy;
    }

    /**
     * 创建账号。创建后初始状态为 {@link UserStatus#ACTIVE}。
     *
     * @param tenantId     所属租户标识
     * @param username     登录名，租户内唯一且创建后不可变
     * @param displayName  显示名
     * @param passwordHash 密码散列（调用方负责用 BCrypt 生成）
     * @param email        邮箱，可为 {@code null}
     * @param phone        手机号，可为 {@code null}
     * @param operatorId   操作人
     * @return 新建的账号聚合
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static User create(
            Long tenantId,
            Username username,
            DisplayName displayName,
            PasswordHash passwordHash,
            Email email,
            Phone phone,
            String operatorId) {
        Instant now = Instant.now();
        User user = new User(
                null,
                tenantId,
                username,
                displayName,
                passwordHash,
                email,
                phone,
                UserStatus.ACTIVE,
                0,
                null,
                null,
                0L,
                now,
                operatorId,
                now,
                operatorId);
        // 主键由数据库生成，此处先以 0 占位，持久化后由 assignId 补齐
        user.domainEvents.add(UserCreatedEvent.of(tenantId, 0L, username.value()));
        return user;
    }

    /**
     * 从持久化数据恢复聚合。恢复过程不产生领域事件。
     *
     * @param id             主键
     * @param tenantId       所属租户标识
     * @param username       登录名
     * @param displayName    显示名
     * @param passwordHash   密码散列
     * @param email          邮箱，可为 {@code null}
     * @param phone          手机号，可为 {@code null}
     * @param status         状态
     * @param failedAttempts 连续登录失败次数
     * @param lockedUntil    锁定到期时间，可为 {@code null}
     * @param lastLoginAt    最近登录时间，可为 {@code null}
     * @param version        乐观锁版本
     * @param createdAt      创建时间
     * @param createdBy      创建人
     * @param updatedAt      更新时间
     * @param updatedBy      更新人
     * @return 恢复后的账号聚合
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static User rehydrate(
            Long id,
            Long tenantId,
            Username username,
            DisplayName displayName,
            PasswordHash passwordHash,
            Email email,
            Phone phone,
            UserStatus status,
            int failedAttempts,
            Instant lockedUntil,
            Instant lastLoginAt,
            long version,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy) {
        return new User(
                id,
                tenantId,
                username,
                displayName,
                passwordHash,
                email,
                phone,
                status,
                failedAttempts,
                lockedUntil,
                lastLoginAt,
                version,
                createdAt,
                createdBy,
                updatedAt,
                updatedBy);
    }

    // ---------------------------------------------------------------- 行为

    /**
     * 修改显示名。
     *
     * @param newName    新显示名
     * @param operatorId 操作人
     */
    public void changeDisplayName(DisplayName newName, String operatorId) {
        Objects.requireNonNull(newName, "显示名不能为空");
        if (this.displayName.value().equals(newName.value())) {
            return;
        }
        this.displayName = newName;
        touch(operatorId);
    }

    /**
     * 修改联系方式。
     *
     * @param newEmail    新邮箱，可为 {@code null}
     * @param newPhone    新手机号，可为 {@code null}
     * @param operatorId  操作人
     */
    public void updateContact(Email newEmail, Phone newPhone, String operatorId) {
        if (Objects.equals(emailValue(), newEmail == null ? null : newEmail.value())
                && Objects.equals(phoneValue(), newPhone == null ? null : newPhone.value())) {
            return;
        }
        this.email = newEmail;
        this.phone = newPhone;
        touch(operatorId);
    }

    /**
     * 变更密码散列。自助改密与管理员重置共用此方法，差别只在操作人与前置校验。
     *
     * <p>改密<strong>不影响</strong> {@code lastLoginAt}：登录时间只由登录行为更新。
     *
     * @param newHash    新的密码散列
     * @param operatorId 操作人
     */
    public void changePassword(PasswordHash newHash, String operatorId) {
        Objects.requireNonNull(newHash, "密码散列不能为空");
        this.passwordHash = newHash;
        touch(operatorId);
        domainEvents.add(UserPasswordChangedEvent.of(tenantId, requireId(), operatorId));
    }

    /**
     * 禁用账号。仅允许非 {@code DISABLED} 状态转入。
     *
     * <p>{@link UserStatus#LOCKED} 也可以直接禁用：管理员决定停用某个被锁定的账号
     * 是合理诉求，禁用后锁定语义被禁用语义覆盖。
     *
     * @param reason     禁用原因
     * @param operatorId 操作人
     */
    public void disable(String reason, String operatorId) {
        if (status == UserStatus.DISABLED) {
            throw illegalTransition("禁用", "非 DISABLED");
        }
        this.status = UserStatus.DISABLED;
        this.lockedUntil = null;
        this.failedAttempts = 0;
        touch(operatorId);
        domainEvents.add(UserDisabledEvent.of(tenantId, requireId(), normalize(reason)));
    }

    /**
     * 启用账号。仅允许 {@code DISABLED -> ACTIVE}。
     *
     * @param operatorId 操作人
     */
    public void enable(String operatorId) {
        if (status != UserStatus.DISABLED) {
            throw illegalTransition("启用", "DISABLED");
        }
        this.status = UserStatus.ACTIVE;
        touch(operatorId);
        domainEvents.add(UserEnabledEvent.of(tenantId, requireId()));
    }

    /**
     * 记录一次登录成功。
     *
     * <p>同时清空失败计数与锁定状态：登录成功意味着凭证已被证明有效，
     * 继续保留锁定状态会让「锁定到期前成功登录」变成不可能。
     *
     * @param at 登录时间
     */
    public void recordLoginSuccess(Instant at) {
        this.lastLoginAt = at;
        this.failedAttempts = 0;
        this.lockedUntil = null;
        if (status == UserStatus.LOCKED) {
            this.status = UserStatus.ACTIVE;
        }
    }

    /**
     * 记录一次登录失败，并按策略判定是否锁定。
     *
     * <p>已禁用账号不参与失败计数：它本来就不允许登录，
     * 继续累加计数会让「禁用期间被暴力尝试」污染账号状态。
     *
     * @param maxAttempts  触发锁定的连续失败次数
     * @param lockDuration 锁定时长
     * @return 本次失败后是否进入锁定
     */
    public boolean recordLoginFailure(int maxAttempts, Duration lockDuration) {
        if (status == UserStatus.DISABLED) {
            return false;
        }
        this.failedAttempts = this.failedAttempts + 1;
        if (this.failedAttempts >= maxAttempts) {
            this.status = UserStatus.LOCKED;
            this.lockedUntil = Instant.now().plus(lockDuration);
            return true;
        }
        return false;
    }

    /**
     * 手动解锁。仅允许 {@code LOCKED -> ACTIVE}。
     *
     * @param operatorId 操作人
     */
    public void unlock(String operatorId) {
        if (status != UserStatus.LOCKED) {
            throw illegalTransition("解锁", "LOCKED");
        }
        this.status = UserStatus.ACTIVE;
        this.failedAttempts = 0;
        this.lockedUntil = null;
        touch(operatorId);
        domainEvents.add(UserUnlockedEvent.of(tenantId, requireId()));
    }

    // ---------------------------------------------------------------- 查询

    /**
     * 判断账号当前是否允许登录。
     *
     * <p>锁定到期后<strong>自动解除</strong>：不在数据库里跑定时任务，
     * 而是判定时比较时间（{@code 02-domain-model.md} §2.4）。
     * 这样避免「锁定到期了但没人解锁」的僵死状态。
     *
     * @return 允许登录返回 {@code true}
     */
    public boolean canLogin() {
        if (status == UserStatus.DISABLED) {
            return false;
        }
        return !isLocked();
    }

    /**
     * 判断账号当前是否处于<strong>有效锁定</strong>中。
     *
     * @return 状态为 LOCKED 且锁定时间未到返回 {@code true}
     */
    public boolean isLocked() {
        return status == UserStatus.LOCKED
                && lockedUntil != null
                && lockedUntil.isAfter(Instant.now());
    }

    /**
     * 断言账号允许登录，否则抛出带语义的错误码。
     *
     * @throws NexoraException 账号已禁用或已锁定
     */
    public void assertCanLogin() {
        if (status == UserStatus.DISABLED) {
            throw new NexoraException(
                    IamErrorCode.IAM_USER_DISABLED, "账号 " + username.value() + " 已禁用");
        }
        if (isLocked()) {
            throw new NexoraException(
                    IamErrorCode.IAM_USER_LOCKED,
                    "账号 " + username.value() + " 已锁定，解锁时间：" + lockedUntil);
        }
    }

    /**
     * 取出并清空已收集的领域事件。
     *
     * @return 不可变的领域事件列表
     */
    public List<Object> pullDomainEvents() {
        List<Object> events = List.copyOf(domainEvents);
        domainEvents.clear();
        return events;
    }

    /**
     * 回填主键。持久化后由仓储调用，使已收集的事件能带上真实用户标识。
     *
     * @param id 主键
     */
    public void assignId(Long id) {
        this.id = id;
        for (int i = 0; i < domainEvents.size(); i++) {
            Object event = domainEvents.get(i);
            if (event instanceof UserCreatedEvent created && created.userId() == 0L) {
                domainEvents.set(
                        i,
                        UserCreatedEvent.of(
                                created.tenantId(), id, created.username()));
            }
        }
    }

    // ---------------------------------------------------------------- 内部

    private NexoraException illegalTransition(String action, String expected) {
        return new NexoraException(
                IamErrorCode.IAM_ILLEGAL_STATUS_TRANSITION,
                "账号 " + username.value() + " 当前状态为 " + status
                        + "，执行「" + action + "」要求状态为 " + expected);
    }

    private long requireId() {
        if (id == null) {
            throw new IllegalStateException("账号尚未持久化，无法产生带标识的领域事件");
        }
        return id;
    }

    private static String normalize(String reason) {
        return reason == null ? "" : reason.trim();
    }

    private void touch(String operatorId) {
        this.updatedAt = Instant.now();
        this.updatedBy = operatorId;
    }

    private String emailValue() {
        return email == null ? null : email.value();
    }

    private String phoneValue() {
        return phone == null ? null : phone.value();
    }

    // ---------------------------------------------------------------- 访问器

    public Long getId() {
        return id;
    }

    public Long getTenantId() {
        return tenantId;
    }

    public Username getUsername() {
        return username;
    }

    public DisplayName getDisplayName() {
        return displayName;
    }

    /**
     * 取得密码散列。
     *
     * <p>只在内核认证路径（登录校验、改密校验）中使用，
     * <strong>禁止</strong>把返回值写入日志、审计、事件或任何响应 DTO。
     *
     * @return 密码散列
     */
    public PasswordHash getPasswordHash() {
        return passwordHash;
    }

    public Email getEmail() {
        return email;
    }

    public Phone getPhone() {
        return phone;
    }

    public UserStatus getStatus() {
        return status;
    }

    public int getFailedAttempts() {
        return failedAttempts;
    }

    public Instant getLockedUntil() {
        return lockedUntil;
    }

    public Instant getLastLoginAt() {
        return lastLoginAt;
    }

    public long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public String getUpdatedBy() {
        return updatedBy;
    }

    /** @return 已收集但未发布的领域事件（只读视图，测试用）。 */
    public List<Object> peekDomainEvents() {
        return Collections.unmodifiableList(domainEvents);
    }
}

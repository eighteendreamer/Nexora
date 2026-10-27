package com.nexora.iam.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 用户账号聚合单元测试。
 *
 * <p>对应 {@code 09-test-plan.md} §2.1。重点覆盖三态机、锁定与到期自动解除、
 * 以及「任何 getter 都不返回明文密码」这条安全断言。
 */
class UserTest {

    private static final String OPERATOR = "tester";

    /** 合法的 BCrypt 散列：{@code $2a$10$} + 53 个 base64 字符（PasswordHash 严格校验该格式）。 */
    private static final String BCRYPT_HASH = "$2a$10$" + "a".repeat(53);

    private static User newUser() {
        User user =
                User.create(
                        1L,
                        Username.of("zhangsan"),
                        // 全限定名：JUnit 的 @DisplayName 注解遮蔽了同包的 DisplayName 值对象
                        com.nexora.iam.domain.model.DisplayName.of("张三"),
                        PasswordHash.of(BCRYPT_HASH),
                        null,
                        null,
                        OPERATOR);
        // 模拟已持久化：部分行为会产生带标识的领域事件，无主键时会拒绝
        user.assignId(1L);
        return user;
    }

    @Test
    @DisplayName("创建后状态为 ACTIVE 且无失败次数")
    void 创建后状态为ACTIVE() {
        User user = newUser();

        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(user.getFailedAttempts()).isZero();
        assertThat(user.canLogin()).isTrue();
        assertThat(user.isLocked()).isFalse();
    }

    @Test
    @DisplayName("禁用后可启用")
    void 禁用后可启用() {
        User user = newUser();

        user.disable("离职", OPERATOR);
        assertThat(user.getStatus()).isEqualTo(UserStatus.DISABLED);
        assertThat(user.canLogin()).isFalse();
        assertThatThrownBy(user::assertCanLogin).isInstanceOf(NexoraException.class);

        user.enable(OPERATOR);
        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(user.canLogin()).isTrue();
    }

    @Test
    @DisplayName("连续失败达阈值应锁定")
    void 连续失败达阈值应锁定() {
        User user = newUser();

        for (int attempt = 1; attempt < 5; attempt++) {
            assertThat(user.recordLoginFailure(5, Duration.ofMinutes(15))).isFalse();
            assertThat(user.getFailedAttempts()).isEqualTo(attempt);
            assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
            assertThat(user.getLockedUntil()).isNull();
            assertThat(user.canLogin()).isTrue();
        }
        Instant beforeLock = Instant.now();
        assertThat(user.recordLoginFailure(5, Duration.ofMinutes(15))).isTrue();
        Instant afterLock = Instant.now();

        assertThat(user.getFailedAttempts()).isEqualTo(5);
        assertThat(user.getLockedUntil())
                .isBetween(beforeLock.plus(Duration.ofMinutes(15)), afterLock.plus(Duration.ofMinutes(15)));
        assertThat(user.getStatus()).isEqualTo(UserStatus.LOCKED);
        assertThat(user.isLocked()).isTrue();
        assertThat(user.canLogin()).isFalse();
        assertThat(user.getLockedUntil()).isNotNull();
    }

    @Test
    @DisplayName("锁定到期允许登录，但查询不修改聚合状态")
    void 锁定到期允许登录但不修改聚合状态() {
        Instant past = Instant.parse("2000-01-01T00:00:00Z");
        User user = restoredLockedUser(past);

        assertThat(user.isLocked()).isFalse();
        assertThat(user.canLogin()).isTrue();
        // 查询只按到期时间放行，不负责改写持久化状态或计数。
        assertThat(user.getStatus()).isEqualTo(UserStatus.LOCKED);
        assertThat(user.getFailedAttempts()).isEqualTo(5);
        assertThat(user.getLockedUntil()).isEqualTo(past);
    }

    @Test
    void 未到期锁定仍禁止登录() {
        User user = restoredLockedUser(Instant.MAX);

        assertThat(user.isLocked()).isTrue();
        assertThat(user.canLogin()).isFalse();
        assertThatThrownBy(user::assertCanLogin)
                .isInstanceOfSatisfying(NexoraException.class, error ->
                        assertThat(error.getErrorCode())
                                .isEqualTo(com.nexora.iam.domain.IamErrorCode.IAM_USER_LOCKED));
    }

    private static User restoredLockedUser(Instant lockedUntil) {
        User source = newUser();
        return User.rehydrate(
                source.getId(), source.getTenantId(), source.getUsername(), source.getDisplayName(),
                source.getPasswordHash(), null, null, UserStatus.LOCKED, 5, lockedUntil, null,
                0L, Instant.EPOCH, OPERATOR, Instant.EPOCH, OPERATOR);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("ACTIVE和锁定到期后的登录成功均清零失败次数并记录时间")
    void 登录成功清零失败次数(boolean expiredLock) {
        User user;
        if (expiredLock) {
            user = restoredLockedUser(Instant.parse("2000-01-01T00:00:00Z"));
        } else {
            user = newUser();
            user.recordLoginFailure(5, Duration.ofMinutes(15));
            assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
            assertThat(user.getFailedAttempts()).isEqualTo(1);
        }
        Instant loggedInAt = Instant.parse("2026-10-27T12:00:00Z");

        user.recordLoginSuccess(loggedInAt);

        assertThat(user.getFailedAttempts()).isZero();
        assertThat(user.getLastLoginAt()).isEqualTo(loggedInAt);
        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(user.getLockedUntil()).isNull();
    }

    @Test
    @DisplayName("锁定后可解锁")
    void 锁定后可解锁() {
        User user = newUser();
        user.recordLoginFailure(1, Duration.ofMinutes(15));

        user.unlock(OPERATOR);

        assertThat(user.getFailedAttempts()).isZero();
        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(user.getLockedUntil()).isNull();
        assertThat(user.canLogin()).isTrue();
    }

    @Test
    @DisplayName("已禁用账号不参与失败计数，状态不被锁定掩盖")
    void 已禁用状态下不锁定() {
        User user = newUser();
        user.disable("离职", OPERATOR);

        boolean locked = user.recordLoginFailure(1, Duration.ofMinutes(15));

        // 关键：不能因为「禁用期间被暴力尝试」把状态改成 LOCKED——
        // 否则解锁会把 DISABLED 变成 ACTIVE，等于绕过禁用
        assertThat(locked).isFalse();
        assertThat(user.getStatus()).isEqualTo(UserStatus.DISABLED);
        assertThat(user.getFailedAttempts()).isZero();
    }

    @Test
    @DisplayName("安全断言：聚合不暴露任何返回明文密码的方法")
    void 不暴露明文密码() {
        boolean hasPlainPasswordAccessor =
                Arrays.stream(User.class.getMethods())
                        .anyMatch(
                                method ->
                                        method.getName().equals("getPassword")
                                                || method.getName().equals("password"));

        assertThat(hasPlainPasswordAccessor).isFalse();
        assertThat(newUser().getPasswordHash().value()).startsWith("$2a$");
    }
}

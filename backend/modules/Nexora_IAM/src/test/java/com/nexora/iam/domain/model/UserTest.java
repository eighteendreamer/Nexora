package com.nexora.iam.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import java.time.Duration;
import java.util.Arrays;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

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

        boolean locked = false;
        for (int i = 0; i < 5; i++) {
            locked = user.recordLoginFailure(5, Duration.ofMinutes(15));
        }

        assertThat(locked).isTrue();
        assertThat(user.getStatus()).isEqualTo(UserStatus.LOCKED);
        assertThat(user.isLocked()).isTrue();
        assertThat(user.canLogin()).isFalse();
        assertThat(user.getLockedUntil()).isNotNull();
    }

    @Test
    @DisplayName("锁定到期后 canLogin 为 true（判定时自动解除，不依赖定时任务）")
    void 锁定到期后自动解除() throws InterruptedException {
        User user = newUser();
        user.recordLoginFailure(1, Duration.ofMillis(20));
        assertThat(user.canLogin()).isFalse();

        Thread.sleep(40);

        assertThat(user.canLogin()).isTrue();
    }

    @Test
    @DisplayName("登录成功应清零失败次数并记录时间")
    void 登录成功清零失败次数() {
        User user = newUser();
        user.recordLoginFailure(5, Duration.ofMinutes(15));

        user.recordLoginSuccess(java.time.Instant.now());

        assertThat(user.getFailedAttempts()).isZero();
        assertThat(user.getLastLoginAt()).isNotNull();
    }

    @Test
    @DisplayName("锁定后可解锁")
    void 锁定后可解锁() {
        User user = newUser();
        user.recordLoginFailure(1, Duration.ofMinutes(15));

        user.unlock(OPERATOR);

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

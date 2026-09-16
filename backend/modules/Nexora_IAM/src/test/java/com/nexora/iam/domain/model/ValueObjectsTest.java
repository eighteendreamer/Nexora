package com.nexora.iam.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * 值对象校验测试。
 *
 * <p>对应 {@code 09-test-plan.md} §2.6。「构造即校验」是本模块的基本约定：
 * 非法值必须无法被构造出来，因此每个值对象都要有「非法输入被拒绝」的用例。
 */
class ValueObjectsTest {

    @Nested
    @DisplayName("Username")
    class UsernameTest {

        @Test
        @DisplayName("合法登录名可构造")
        void 合法登录名() {
            assertThat(Username.of("zhangsan").value()).isEqualTo("zhangsan");
            assertThat(Username.of("a.b_c-1").value()).isEqualTo("a.b_c-1");
        }

        @Test
        @DisplayName("非法登录名应拒绝：数字开头 / 过短 / 含空格")
        void 非法登录名应拒绝() {
            assertThatThrownBy(() -> Username.of("1abc")).isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> Username.of("ab")).isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> Username.of("zhang san")).isInstanceOf(NexoraException.class);
        }
    }

    @Nested
    @DisplayName("RoleCode")
    class RoleCodeTest {

        @Test
        @DisplayName("大写编码可构造")
        void 大写编码可构造() {
            assertThat(RoleCode.of("PLATFORM_ADMIN").value()).isEqualTo("PLATFORM_ADMIN");
        }

        @Test
        @DisplayName("小写编码应拒绝")
        void 小写编码应拒绝() {
            assertThatThrownBy(() -> RoleCode.of("platform_admin"))
                    .isInstanceOf(NexoraException.class);
        }
    }

    @Nested
    @DisplayName("PermissionCode")
    class PermissionCodeTest {

        @Test
        @DisplayName("两段与三段编码可构造")
        void 合法编码() {
            assertThat(PermissionCode.of("project:create").value()).isEqualTo("project:create");
            assertThat(PermissionCode.of("organization:department:manage").value())
                    .isEqualTo("organization:department:manage");
        }

        @Test
        @DisplayName("缺少动作段应拒绝")
        void 缺少动作段应拒绝() {
            assertThatThrownBy(() -> PermissionCode.of("project"))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("超过三段应拒绝")
        void 超过三段应拒绝() {
            assertThatThrownBy(() -> PermissionCode.of("a:b:c:d"))
                    .isInstanceOf(NexoraException.class);
        }
    }

    @Nested
    @DisplayName("PasswordHash")
    class PasswordHashTest {

        @Test
        @DisplayName("合法 BCrypt 散列可构造")
        void 合法散列可构造() {
            String hash = "$2a$10$" + "a".repeat(53);
            assertThat(PasswordHash.of(hash).value()).isEqualTo(hash);
        }

        @Test
        @DisplayName("非 BCrypt 格式应拒绝（防止明文被当成散列存进去）")
        void 非BCrypt格式应拒绝() {
            assertThatThrownBy(() -> PasswordHash.of("plain-text-password"))
                    .isInstanceOf(NexoraException.class);
            // 位数不足的散列同样要拒绝
            assertThatThrownBy(() -> PasswordHash.of("$2a$10$" + "a".repeat(10)))
                    .isInstanceOf(NexoraException.class);
        }
    }

    @Nested
    @DisplayName("DisplayName")
    class DisplayNameTest {

        @Test
        @DisplayName("去空白后非空即可")
        void 去空白后非空() {
            // 全限定名：JUnit 的 @DisplayName 注解遮蔽了同包的 DisplayName 值对象
            assertThat(com.nexora.iam.domain.model.DisplayName.of("  张三  ").value())
                    .isEqualTo("张三");
        }

        @Test
        @DisplayName("全空白应拒绝")
        void 全空白应拒绝() {
            assertThatThrownBy(() -> com.nexora.iam.domain.model.DisplayName.of("   "))
                    .isInstanceOf(NexoraException.class);
        }
    }
}

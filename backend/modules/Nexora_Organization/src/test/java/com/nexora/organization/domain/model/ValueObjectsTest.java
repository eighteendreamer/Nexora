package com.nexora.organization.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.domain.OrganizationErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * 值对象测试。
 *
 * <p>对应设计文档 {@code 09-test-plan.md} §2.4「值对象构造校验」。
 * 值对象的契约是「非法值无法被构造出来」，因此这里既测拒绝路径，
 * 也测<strong>边界值恰好合法</strong>——只测拒绝会漏掉「正则过严」这类缺陷。
 */
class ValueObjectsTest {

    private static void 断言非法(Runnable 动作, OrganizationErrorCode 期望错误码) {
        assertThatThrownBy(动作::run)
                .isInstanceOf(NexoraException.class)
                .extracting(ex -> ((NexoraException) ex).getErrorCode())
                .isEqualTo(期望错误码);
    }

    @Nested
    @DisplayName("企业编码")
    class 企业编码 {

        @Test
        void 合法编码应被接受() {
            assertThat(OrganizationCode.of("acme").value()).isEqualTo("acme");
            assertThat(OrganizationCode.of("acme-hq-01").value()).isEqualTo("acme-hq-01");
            assertThat(OrganizationCode.of("a1").value()).isEqualTo("a1");
            // 边界：2 字符（最短）与 32 字符（最长）
            assertThat(OrganizationCode.of("ab").value()).isEqualTo("ab");
            assertThat(OrganizationCode.of("a" + "b".repeat(31)).value()).hasSize(32);
        }

        @Test
        void 首字符为大写或数字应被拒绝() {
            断言非法(() -> OrganizationCode.of("Acme"), OrganizationErrorCode.ORGANIZATION_CODE_INVALID);
            断言非法(() -> OrganizationCode.of("1acme"), OrganizationErrorCode.ORGANIZATION_CODE_INVALID);
        }

        @Test
        void 超长或含非法字符应被拒绝() {
            断言非法(
                    () -> OrganizationCode.of("a" + "b".repeat(32)),
                    OrganizationErrorCode.ORGANIZATION_CODE_INVALID);
            断言非法(
                    () -> OrganizationCode.of("acme_hq"),
                    OrganizationErrorCode.ORGANIZATION_CODE_INVALID);
            断言非法(
                    () -> OrganizationCode.of("acme hq"),
                    OrganizationErrorCode.ORGANIZATION_CODE_INVALID);
        }

        @Test
        void 空值应被拒绝() {
            断言非法(() -> OrganizationCode.of(null), OrganizationErrorCode.ORGANIZATION_CODE_INVALID);
            断言非法(() -> OrganizationCode.of("  "), OrganizationErrorCode.ORGANIZATION_CODE_INVALID);
        }

        @Test
        void 首尾空白应被裁剪() {
            assertThat(OrganizationCode.of("  acme  ").value()).isEqualTo("acme");
        }
    }

    @Nested
    @DisplayName("企业名称")
    class 企业名称 {

        @Test
        void 合法名称应被接受且首尾空白被裁剪() {
            assertThat(OrganizationName.of(" ACME 集团 ").value()).isEqualTo("ACME 集团");
        }

        @Test
        void 超过64字符应被拒绝() {
            断言非法(
                    () -> OrganizationName.of("x".repeat(65)),
                    OrganizationErrorCode.ORGANIZATION_NAME_INVALID);
        }

        @Test
        void 空值应被拒绝但ofNullable允许空() {
            断言非法(() -> OrganizationName.of(null), OrganizationErrorCode.ORGANIZATION_NAME_INVALID);
            assertThat(OrganizationName.ofNullable(null)).isNull();
            assertThat(OrganizationName.ofNullable("  ")).isNull();
        }
    }

    @Nested
    @DisplayName("部门编码与名称")
    class 部门 {

        @Test
        void 编码允许大小写数字下划线与连字符() {
            assertThat(DepartmentCode.of("tech_01").value()).isEqualTo("tech_01");
            assertThat(DepartmentCode.of("Back-End").value()).isEqualTo("Back-End");
        }

        @Test
        void 编码超过32字符或含非法字符应被拒绝() {
            断言非法(
                    () -> DepartmentCode.of("a".repeat(33)),
                    OrganizationErrorCode.DEPARTMENT_CODE_INVALID);
            断言非法(() -> DepartmentCode.of("tech.01"), OrganizationErrorCode.DEPARTMENT_CODE_INVALID);
        }

        @Test
        void 名称超过64字符应被拒绝() {
            断言非法(
                    () -> DepartmentName.of("部".repeat(65)),
                    OrganizationErrorCode.DEPARTMENT_NAME_INVALID);
        }
    }

    @Nested
    @DisplayName("团队与岗位")
    class 团队与岗位 {

        @Test
        void 团队编码名称校验() {
            assertThat(TeamCode.of("infra").value()).isEqualTo("infra");
            assertThat(TeamName.of("基础设施组").value()).isEqualTo("基础设施组");
            断言非法(() -> TeamCode.of("in fra"), OrganizationErrorCode.TEAM_CODE_INVALID);
            断言非法(() -> TeamName.of(null), OrganizationErrorCode.TEAM_NAME_INVALID);
        }

        @Test
        void 岗位编码名称校验() {
            assertThat(PositionCode.of("p-backend-senior").value()).isEqualTo("p-backend-senior");
            assertThat(PositionName.of("高级后端工程师").value()).isEqualTo("高级后端工程师");
            断言非法(() -> PositionCode.of(""), OrganizationErrorCode.POSITION_CODE_INVALID);
            断言非法(
                    () -> PositionName.of("x".repeat(65)),
                    OrganizationErrorCode.POSITION_NAME_INVALID);
        }
    }

    @Nested
    @DisplayName("员工工号与姓名")
    class 员工 {

        @Test
        void 工号合法边界() {
            assertThat(EmployeeNo.of("E1001").value()).isEqualTo("E1001");
            assertThat(EmployeeNo.of("a").value()).isEqualTo("a");
            assertThat(EmployeeNo.of("a".repeat(32)).value()).hasSize(32);
        }

        @Test
        void 工号非法应被拒绝() {
            断言非法(
                    () -> EmployeeNo.of("a".repeat(33)),
                    OrganizationErrorCode.EMPLOYEE_NO_INVALID);
            断言非法(() -> EmployeeNo.of("E 1001"), OrganizationErrorCode.EMPLOYEE_NO_INVALID);
        }

        @Test
        void 姓名超过32字符应被拒绝() {
            断言非法(
                    () -> EmployeeName.of("名".repeat(33)),
                    OrganizationErrorCode.EMPLOYEE_NAME_INVALID);
        }
    }

    @Nested
    @DisplayName("邮箱")
    class 邮箱 {

        @Test
        void 合法邮箱应被接受() {
            assertThat(Email.of("zhangsan@acme.com").value()).isEqualTo("zhangsan@acme.com");
            assertThat(Email.of("a.b+c@sub.acme.co").value()).isEqualTo("a.b+c@sub.acme.co");
        }

        @Test
        void 非法邮箱应被拒绝() {
            断言非法(() -> Email.of("zhangsan"), OrganizationErrorCode.EMAIL_INVALID);
            断言非法(() -> Email.of("zhangsan@acme"), OrganizationErrorCode.EMAIL_INVALID);
            断言非法(() -> Email.of("zhangsan@acme.c"), OrganizationErrorCode.EMAIL_INVALID);
        }

        @Test
        void ofNullable对空返回null() {
            assertThat(Email.ofNullable(null)).isNull();
            assertThat(Email.ofNullable("")).isNull();
        }
    }

    @Nested
    @DisplayName("手机号")
    class 手机号 {

        @Test
        void 大陆手机号与国际格式应被接受() {
            assertThat(Phone.of("13800000000").value()).isEqualTo("13800000000");
            assertThat(Phone.of("+8613800000000").value()).isEqualTo("+8613800000000");
            assertThat(Phone.of("+12025550123").value()).isEqualTo("+12025550123");
        }

        @Test
        void 非法手机号应被拒绝() {
            断言非法(() -> Phone.of("12345"), OrganizationErrorCode.PHONE_INVALID);
            断言非法(() -> Phone.of("23800000000"), OrganizationErrorCode.PHONE_INVALID);
            断言非法(() -> Phone.of("1380000000a"), OrganizationErrorCode.PHONE_INVALID);
        }

        @Test
        void ofNullable对空返回null() {
            assertThat(Phone.ofNullable("  ")).isNull();
        }
    }

    @Nested
    @DisplayName("部门物化路径")
    class 部门路径 {

        @Test
        void 根路径与子路径构造() {
            DepartmentPath root = DepartmentPath.root(1L);
            assertThat(root.value()).isEqualTo("/1/");
            assertThat(DepartmentPath.childOf(root, 5L).value()).isEqualTo("/1/5/");
            assertThat(DepartmentPath.childOf(DepartmentPath.childOf(root, 5L), 12L).value())
                    .isEqualTo("/1/5/12/");
        }

        @Test
        void 非法路径应被拒绝() {
            断言非法(() -> DepartmentPath.of("1/"), OrganizationErrorCode.DEPARTMENT_PATH_INVALID);
            断言非法(() -> DepartmentPath.of("/1"), OrganizationErrorCode.DEPARTMENT_PATH_INVALID);
            断言非法(() -> DepartmentPath.of("/a/"), OrganizationErrorCode.DEPARTMENT_PATH_INVALID);
            断言非法(() -> DepartmentPath.of(""), OrganizationErrorCode.DEPARTMENT_PATH_INVALID);
        }

        @Test
        void 前缀替换应重建子树路径() {
            DepartmentPath oldPrefix = DepartmentPath.of("/1/");
            DepartmentPath newPrefix = DepartmentPath.of("/9/8/");

            assertThat(DepartmentPath.of("/1/5/12/").replacePrefix(oldPrefix, newPrefix).value())
                    .isEqualTo("/9/8/5/12/");
            // 被移动部门自身
            assertThat(DepartmentPath.of("/1/").replacePrefix(oldPrefix, newPrefix).value())
                    .isEqualTo("/9/8/");
        }

        @Test
        void 路径不以旧前缀开头时替换应被拒绝() {
            断言非法(
                    () -> DepartmentPath.of("/2/5/")
                            .replacePrefix(DepartmentPath.of("/1/"), DepartmentPath.of("/9/")),
                    OrganizationErrorCode.DEPARTMENT_PATH_INVALID);
        }
    }
}

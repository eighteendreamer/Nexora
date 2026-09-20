package com.nexora.project.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.project.domain.ProjectErrorCode;
import com.nexora.project.domain.model.MemberLeftReason;
import com.nexora.project.domain.model.MemberStatus;
import com.nexora.project.domain.model.Project;
import com.nexora.project.domain.model.ProjectAccessContext;
import com.nexora.project.domain.model.ProjectCode;
import com.nexora.project.domain.model.ProjectMember;
import com.nexora.project.domain.model.ProjectName;
import com.nexora.project.domain.model.ProjectRole;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * 项目成员策略与访问上下文单元测试。
 *
 * <p><strong>治理者规则（决策 D78）是本用例集的中心</strong>：它必须在，
 * 否则会有两处死锁（租户管理员改不了非成员项目；唯一负责人离职后项目永久冻结）。
 * 但它又必须是<strong>收窄</strong>的——只有 {@code ALL} 数据范围享受，
 * {@code ORGANIZATION} 不享受，否则「企业项目管理员」会变成「企业项目所有者」。
 * 因此每条规则都要有正反两个方向。
 */
class ProjectMembershipPolicyTest {

    private static final long TENANT_ID = 1L;
    private static final long PROJECT_ID = 100L;

    private final ProjectMembershipPolicy policy = new ProjectMembershipPolicy();

    private static Project project() {
        return Project.create(
                TENANT_ID, 7L, new ProjectCode("NEX"), new ProjectName("Nexora 平台"),
                null, null, null, null, "1");
    }

    private static ProjectMember member(long employeeId, ProjectRole role) {
        return ProjectMember.join(
                TENANT_ID, PROJECT_ID, employeeId, String.valueOf(employeeId), role, null, "1");
    }

    private static ProjectMember inactiveOwner(long employeeId) {
        return ProjectMember.join(
                        TENANT_ID, PROJECT_ID, employeeId, String.valueOf(employeeId),
                        ProjectRole.OWNER, null, "1")
                .remove(MemberLeftReason.RESIGNED, Instant.now(), "system");
    }

    @Nested
    @DisplayName("由成员关系构造上下文")
    class 由成员关系构造上下文 {

        @Test
        void 非成员视为匿名() {
            ProjectAccessContext context = ProjectAccessContext.of((ProjectMember) null);

            assertThat(context.governor()).isFalse();
            assertThat(context.actualRole()).isNull();
            assertThat(context.auditRoleName()).isEqualTo("NONE");
        }

        @Test
        void INACTIVE成员视为非成员() {
            // 领域不变式 4：离职 / 被移除的人不应再有任何项目内身份
            ProjectAccessContext context = ProjectAccessContext.of(inactiveOwner(9L));

            assertThat(context.actualRole()).isNull();
            assertThat(context.canActAs(ProjectRole.VIEWER)).isFalse();
        }

        @Test
        void ACTIVE成员按其角色判定() {
            ProjectAccessContext context = ProjectAccessContext.of(member(9L, ProjectRole.MEMBER));

            assertThat(context.governor()).isFalse();
            assertThat(context.canActAs(ProjectRole.VIEWER)).isTrue();
            assertThat(context.canActAs(ProjectRole.MEMBER)).isTrue();
            assertThat(context.canActAs(ProjectRole.OWNER)).isFalse();
        }
    }

    @Nested
    @DisplayName("治理者规则")
    class 治理者规则 {

        @Test
        void 治理者即使不是成员也拥有OWNER() {
            ProjectAccessContext context = ProjectAccessContext.asGovernor();

            assertThat(context.canActAs(ProjectRole.OWNER)).isTrue();
            assertThat(context.auditRoleName()).isEqualTo("GOVERNOR");
        }

        @Test
        void 治理者的审计身份与项目负责人可区分() {
            // 审计里只有「谁做了什么」看不出「他凭什么能做」，排查时无法区分
            // 「他是项目 OWNER」与「他是租户管理员」
            assertThat(ProjectAccessContext.asGovernor().auditRoleName())
                    .isNotEqualTo(ProjectAccessContext.of(member(9L, ProjectRole.OWNER)).auditRoleName());
        }

        @Test
        void 非治理者的审计身份为实际角色名() {
            assertThat(ProjectAccessContext.of(member(9L, ProjectRole.VIEWER)).auditRoleName())
                    .isEqualTo("VIEWER");
        }
    }

    @Nested
    @DisplayName("角色阈值判定")
    class 角色阈值判定 {

        @Test
        void 负责人可归档() {
            assertThatCode(() -> policy.requireAtLeast(
                    ProjectAccessContext.of(member(9L, ProjectRole.OWNER)), ProjectRole.OWNER))
                    .doesNotThrowAnyException();
        }

        @Test
        void 成员不能归档() {
            assertThatThrownBy(() -> policy.requireAtLeast(
                    ProjectAccessContext.of(member(9L, ProjectRole.MEMBER)), ProjectRole.OWNER))
                    .isInstanceOf(NexoraException.class)
                    .satisfies(ex -> assertThat(((NexoraException) ex).getErrorCode())
                            .isEqualTo(ProjectErrorCode.PROJECT_ROLE_INSUFFICIENT));
        }

        @Test
        void 成员可以更新自定义字段() {
            assertThatCode(() -> policy.requireAtLeast(
                    ProjectAccessContext.of(member(9L, ProjectRole.MEMBER)), ProjectRole.MEMBER))
                    .doesNotThrowAnyException();
        }

        @Test
        void 观察者可以读但不能写() {
            ProjectAccessContext viewer = ProjectAccessContext.of(member(9L, ProjectRole.VIEWER));

            assertThatCode(() -> policy.requireAtLeast(viewer, ProjectRole.VIEWER))
                    .doesNotThrowAnyException();
            assertThatThrownBy(() -> policy.requireAtLeast(viewer, ProjectRole.MEMBER))
                    .isInstanceOf(NexoraException.class);
        }
    }

    @Nested
    @DisplayName("最后一个负责人")
    class 最后一个负责人 {

        @Test
        void 只剩一个负责人时不能移除() {
            assertThatThrownBy(() -> policy.requireNotLastOwner(
                    project(), member(9L, ProjectRole.OWNER), 1L))
                    .isInstanceOf(NexoraException.class)
                    .satisfies(ex -> assertThat(((NexoraException) ex).getErrorCode())
                            .isEqualTo(ProjectErrorCode.PROJECT_LAST_OWNER_REMOVAL));
        }

        @Test
        void 有两个负责人时可以移除其中一个() {
            assertThatCode(() -> policy.requireNotLastOwner(
                    project(), member(9L, ProjectRole.OWNER), 2L))
                    .doesNotThrowAnyException();
        }

        @Test
        void 目标不是负责人时无需判定() {
            assertThatCode(() -> policy.requireNotLastOwner(
                    project(), member(9L, ProjectRole.MEMBER), 1L))
                    .doesNotThrowAnyException();
        }

        @Test
        void 目标已是INACTIVE时无需判定() {
            assertThatCode(() -> policy.requireNotLastOwner(project(), inactiveOwner(9L), 1L))
                    .doesNotThrowAnyException();
        }

        @Test
        void 目标不存在时无需判定() {
            assertThatCode(() -> policy.requireNotLastOwner(project(), null, 0L))
                    .doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("角色变更的结构合法性")
    class 角色变更的结构合法性 {

        @Test
        void 变更成不同角色合法() {
            assertThat(policy.canChangeRole(ProjectRole.MEMBER, ProjectRole.OWNER)).isTrue();
        }

        @Test
        void 变更成相同角色不合法() {
            // 会让审计里出现一条「角色从 MEMBER 变为 MEMBER」的无意义记录
            assertThat(policy.canChangeRole(ProjectRole.MEMBER, ProjectRole.MEMBER)).isFalse();
        }

        @Test
        void 目标角色为空不合法() {
            assertThat(policy.canChangeRole(ProjectRole.MEMBER, null)).isFalse();
        }
    }

    @Nested
    @DisplayName("成员状态与离开字段的一致性")
    class 成员状态与离开字段的一致性 {

        @Test
        void INACTIVE成员必须带离开时间与原因() {
            assertThatThrownBy(() -> new ProjectMember(
                    null, TENANT_ID, PROJECT_ID, 9L, "9", ProjectRole.MEMBER,
                    MemberStatus.INACTIVE, null, Instant.now(), null, null,
                    Instant.now(), "1", Instant.now(), "1"))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        void 移除后不可重复移除() {
            ProjectMember removed = inactiveOwner(9L);

            assertThatThrownBy(() -> removed.remove(
                    MemberLeftReason.RESIGNED, Instant.now(), "1"))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        void INACTIVE成员不可变更角色() {
            assertThatThrownBy(() -> inactiveOwner(9L).changeRole(ProjectRole.MEMBER, "1"))
                    .isInstanceOf(NexoraException.class);
        }
    }
}

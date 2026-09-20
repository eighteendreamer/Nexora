package com.nexora.project.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.api.DataScopeSnapshot;
import com.nexora.project.domain.ProjectErrorCode;
import com.nexora.project.domain.model.ProjectVisibility;
import com.nexora.project.domain.model.VisibilityMode;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * 项目可见性解析器单元测试。
 *
 * <p><strong>本用例集的核心是「空集合往哪边倒」</strong>：同一份快照里，
 * {@code organizationIds} 为空要解释成「不过滤企业」，
 * 而 {@code departmentIds} 为空要解释成「看不见任何项目」。
 * 两个方向相反，且<strong>两个方向都不会报错</strong>——
 * 弄反了只会表现为「某个管理员看到空列表」或「某个用户看到了别人的项目」。
 * 因此每一条都必须有显式断言。
 */
class ProjectVisibilityResolverTest {

    private static final long TENANT_ID = 1L;
    private static final long USER_ID = 42L;

    private final ProjectVisibilityResolver resolver = new ProjectVisibilityResolver();

    private static DataScopeSnapshot scope(String type, List<Long> orgIds, List<Long> deptIds,
            Long selfUserId) {
        return new DataScopeSnapshot(type, orgIds, deptIds, selfUserId);
    }

    @Nested
    @DisplayName("全租户与企业范围")
    class 全租户与企业范围 {

        @Test
        void ALL翻译为不受限() {
            ProjectVisibility visibility = resolver.resolve(
                    TENANT_ID, USER_ID, scope("ALL", List.of(), List.of(), null));

            assertThat(visibility.unrestricted()).isTrue();
        }

        @Test
        void ORGANIZATION带企业列表时按企业过滤() {
            ProjectVisibility visibility = resolver.resolve(
                    TENANT_ID, USER_ID, scope("ORGANIZATION", List.of(7L, 8L), List.of(), null));

            assertThat(visibility.mode()).isEqualTo(VisibilityMode.ORGANIZATION);
            assertThat(visibility.organizationIds()).containsExactly(7L, 8L);
        }

        @Test
        void ORGANIZATION空企业列表翻译为不受限() {
            // 决策 D8：企业上下文本身即是范围，而项目接口上企业上下文恒为 0。
            // 若这里翻成 NONE，租户管理员会看到「空列表且没有任何提示」——比越权更难排查
            ProjectVisibility visibility = resolver.resolve(
                    TENANT_ID, USER_ID, scope("ORGANIZATION", List.of(), List.of(), null));

            assertThat(visibility.unrestricted()).isTrue();
        }
    }

    @Nested
    @DisplayName("部门范围")
    class 部门范围 {

        @Test
        void DEPARTMENT带部门列表时按部门过滤() {
            ProjectVisibility visibility = resolver.resolve(
                    TENANT_ID, USER_ID, scope("DEPARTMENT", List.of(), List.of(5L), null));

            assertThat(visibility.mode()).isEqualTo(VisibilityMode.DEPARTMENT);
            assertThat(visibility.departmentIds()).containsExactly(5L);
        }

        @Test
        void DEPARTMENT空部门列表翻译为看不见任何项目() {
            // 与企业范围方向相反：部门范围是收窄语义，收窄时遇到空值必须指向更严
            ProjectVisibility visibility = resolver.resolve(
                    TENANT_ID, USER_ID, scope("DEPARTMENT", List.of(), List.of(), null));

            assertThat(visibility.allowsNothing()).isTrue();
        }

        @Test
        void DEPARTMENT_AND_SUB当前退化为只按直接部门过滤() {
            // 已知阻塞（Q4 / E4）：M02 的 EmployeeSnapshot 不含 department.path，
            // project_member.department_path 无法填充，子树前缀匹配无从做起。
            // 退化后的方向是「可见性收窄」——看得少，但不会越权。
            ProjectVisibility visibility = resolver.resolve(
                    TENANT_ID, USER_ID, scope("DEPARTMENT_AND_SUB", List.of(), List.of(5L), null));

            assertThat(visibility.mode()).isEqualTo(VisibilityMode.DEPARTMENT);
            assertThat(visibility.departmentIds()).containsExactly(5L);
            // 断言「不是 DEPARTMENT_PATH」：一旦 M02 补上 path，这条会失败，
            // 从而强制维护者来更新这里的预期，而不是悄悄改变行为
            assertThat(visibility.mode()).isNotEqualTo(VisibilityMode.DEPARTMENT_PATH);
        }

        @Test
        void DEPARTMENT_AND_SUB空部门列表同样翻译为看不见() {
            ProjectVisibility visibility = resolver.resolve(
                    TENANT_ID, USER_ID, scope("DEPARTMENT_AND_SUB", List.of(), List.of(), null));

            assertThat(visibility.allowsNothing()).isTrue();
        }
    }

    @Nested
    @DisplayName("本人范围")
    class 本人范围 {

        @Test
        void SELF优先取快照里的本人标识() {
            ProjectVisibility visibility = resolver.resolve(
                    TENANT_ID, USER_ID, scope("SELF", List.of(), List.of(), 99L));

            assertThat(visibility.mode()).isEqualTo(VisibilityMode.SELF);
            assertThat(visibility.selfUserId()).isEqualTo("99");
        }

        @Test
        void SELF快照未给本人标识时回退到调用方标识() {
            ProjectVisibility visibility = resolver.resolve(
                    TENANT_ID, USER_ID, scope("SELF", List.of(), List.of(), null));

            assertThat(visibility.selfUserId()).isEqualTo("42");
        }

        @Test
        void SELF两个标识都拿不到时看不见任何项目() {
            // 不能让 "anonymous" 参与 created_by 比较：它代表「未登录」，
            // 放过去会匹配到所有未登录创建的记录
            ProjectVisibility visibility = resolver.resolve(
                    TENANT_ID, 0L, scope("SELF", List.of(), List.of(), null));

            assertThat(visibility.allowsNothing()).isTrue();
        }
    }

    @Nested
    @DisplayName("拿不到范围与未知类型")
    class 拿不到范围与未知类型 {

        @Test
        void 快照为空时看不见任何项目() {
            assertThat(resolver.resolve(TENANT_ID, USER_ID, null).allowsNothing()).isTrue();
        }

        @Test
        void 范围类型为空时看不见任何项目() {
            assertThat(resolver.resolve(TENANT_ID, USER_ID, scope("  ", List.of(), List.of(), null))
                    .allowsNothing()).isTrue();
        }

        @Test
        void 未知范围类型抛出而不是当作全租户可见() {
            // 「当作 ALL」会变成静默的全租户可见；抛出会立刻被发现。失败方向必须指向更严
            assertThatThrownBy(() -> resolver.resolve(
                    TENANT_ID, USER_ID, scope("CUSTOM", List.of(), List.of(), null)))
                    .isInstanceOf(NexoraException.class)
                    .satisfies(ex -> assertThat(((NexoraException) ex).getErrorCode())
                            .isEqualTo(ProjectErrorCode.PROJECT_DATA_SCOPE_UNSUPPORTED));
        }
    }
}

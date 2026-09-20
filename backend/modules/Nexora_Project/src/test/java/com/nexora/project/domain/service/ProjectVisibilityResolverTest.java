package com.nexora.project.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.api.DataScopeSnapshot;
import com.nexora.project.domain.ProjectErrorCode;
import com.nexora.project.domain.model.ProjectVisibility;
import com.nexora.project.domain.model.VisibilityMode;
import java.util.List;
import java.util.Map;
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
 *
 * <p><strong>{@code DEPARTMENT_AND_SUB} 多了一层「路径拿不拿得到」</strong>：
 * 部门标识推不出物化路径（父链只能向 M02 查），因此调用方把
 * {@code 部门标识 → 路径} 传进来。本类对三种输入分别断言：
 * 路径齐全 → 按前缀；路径全缺 → 退化为按直接部门（可见性收窄）；空部门集合 → 看不见任何项目。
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
                    TENANT_ID, USER_ID, scope("ALL", List.of(), List.of(), null), Map.of());

            assertThat(visibility.unrestricted()).isTrue();
        }

        @Test
        void ORGANIZATION带企业列表时按企业过滤() {
            ProjectVisibility visibility = resolver.resolve(
                    TENANT_ID, USER_ID, scope("ORGANIZATION", List.of(7L, 8L), List.of(), null),
                    Map.of());

            assertThat(visibility.mode()).isEqualTo(VisibilityMode.ORGANIZATION);
            assertThat(visibility.organizationIds()).containsExactly(7L, 8L);
        }

        @Test
        void ORGANIZATION空企业列表翻译为不受限() {
            // 决策 D8：企业上下文本身即是范围，而项目接口上企业上下文恒为 0。
            // 若这里翻成 NONE，租户管理员会看到「空列表且没有任何提示」——比越权更难排查
            ProjectVisibility visibility = resolver.resolve(
                    TENANT_ID, USER_ID, scope("ORGANIZATION", List.of(), List.of(), null), Map.of());

            assertThat(visibility.unrestricted()).isTrue();
        }
    }

    @Nested
    @DisplayName("部门范围")
    class 部门范围 {

        @Test
        void DEPARTMENT带部门列表时按部门过滤() {
            ProjectVisibility visibility = resolver.resolve(
                    TENANT_ID, USER_ID, scope("DEPARTMENT", List.of(), List.of(5L), null), Map.of());

            assertThat(visibility.mode()).isEqualTo(VisibilityMode.DEPARTMENT);
            assertThat(visibility.departmentIds()).containsExactly(5L);
        }

        @Test
        void DEPARTMENT空部门列表翻译为看不见任何项目() {
            // 与企业范围方向相反：部门范围是收窄语义，收窄时遇到空值必须指向更严
            ProjectVisibility visibility = resolver.resolve(
                    TENANT_ID, USER_ID, scope("DEPARTMENT", List.of(), List.of(), null), Map.of());

            assertThat(visibility.allowsNothing()).isTrue();
        }

        @Test
        void DEPARTMENT_AND_SUB空部门列表同样翻译为看不见() {
            // 「声明了范围但没配值」是配置错误，与「路径拿不到」是两回事：
            // 前者应当什么都不看见，后者才退化为按直接部门
            ProjectVisibility visibility = resolver.resolve(
                    TENANT_ID, USER_ID, scope("DEPARTMENT_AND_SUB", List.of(), List.of(), null),
                    Map.of());

            assertThat(visibility.allowsNothing()).isTrue();
        }
    }

    @Nested
    @DisplayName("部门子树：路径前缀匹配")
    class 部门子树 {

        @Test
        void 拿到路径时按物化路径前缀过滤() {
            // 部门 5 的路径 /1/5/ 由其父链决定，只能向 M02 查；解析器只负责用它构造前缀
            ProjectVisibility visibility = resolver.resolve(
                    TENANT_ID, USER_ID, scope("DEPARTMENT_AND_SUB", List.of(), List.of(5L), null),
                    Map.of(5L, "/1/5/"));

            assertThat(visibility.mode()).isEqualTo(VisibilityMode.DEPARTMENT_PATH);
            assertThat(visibility.departmentPaths()).containsExactly("/1/5/");
        }

        @Test
        void 路径前缀能命中下级部门且不误命中相邻编号() {
            // 这是本模式存在的全部理由：部门 5 的用户应当看见「下级部门 9 参与的项目」，
            // 但不该看见「编号相邻的部门 50 参与的项目」。
            // 前缀匹配本身在 SQL 里，这里断言前缀的形状——它决定了 SQL 匹配的对错
            ProjectVisibility visibility = resolver.resolve(
                    TENANT_ID, USER_ID, scope("DEPARTMENT_AND_SUB", List.of(), List.of(5L), null),
                    Map.of(5L, "/1/5/"));

            String prefix = visibility.departmentPaths().get(0);
            assertThat("/1/5/9/").startsWith(prefix);   // 下级部门 9 命中
            assertThat("/1/5/").startsWith(prefix);     // 部门自身命中
            assertThat("/1/50/").doesNotStartWith(prefix); // 相邻编号的部门 50 不命中
        }

        @Test
        void 路径缺少尾斜杠时补上以免跨部门越权() {
            // M02 的路径本身以 / 结尾，这里兜一次是因为「少一个斜杠」的后果是越权，
            // 而这类错误在测试里几乎看不出来
            ProjectVisibility visibility = resolver.resolve(
                    TENANT_ID, USER_ID, scope("DEPARTMENT_AND_SUB", List.of(), List.of(5L), null),
                    Map.of(5L, "/1/5"));

            assertThat(visibility.departmentPaths()).containsExactly("/1/5/");
        }

        @Test
        void 多个根部门各自构造前缀() {
            ProjectVisibility visibility = resolver.resolve(
                    TENANT_ID, USER_ID, scope("DEPARTMENT_AND_SUB", List.of(), List.of(5L, 9L), null),
                    Map.of(5L, "/1/5/", 9L, "/1/2/9/"));

            assertThat(visibility.departmentPaths()).containsExactly("/1/5/", "/1/2/9/");
        }

        @Test
        void 部分根部门路径缺失时只保留可得的() {
            // 拿不到路径的根部门不参与前缀列表：放一个假前缀会越权，返回 NONE 会让
            // 「本可看见的项目」也消失。只保留可得的，方向是可见性收窄
            ProjectVisibility visibility = resolver.resolve(
                    TENANT_ID, USER_ID, scope("DEPARTMENT_AND_SUB", List.of(), List.of(5L, 6L), null),
                    Map.of(5L, "/1/5/"));

            assertThat(visibility.mode()).isEqualTo(VisibilityMode.DEPARTMENT_PATH);
            assertThat(visibility.departmentPaths()).containsExactly("/1/5/");
        }

        @Test
        void 路径全部缺失时退化为按直接部门() {
            // 不是返回 NONE：后者会让所有部门级用户看到一个没有任何提示的空列表，
            // 比「少看见下级部门的项目」更难排查。退化后的方向仍是可见性收窄
            ProjectVisibility visibility = resolver.resolve(
                    TENANT_ID, USER_ID, scope("DEPARTMENT_AND_SUB", List.of(), List.of(5L), null),
                    Map.of());

            assertThat(visibility.mode()).isEqualTo(VisibilityMode.DEPARTMENT);
            assertThat(visibility.departmentIds()).containsExactly(5L);
        }

        @Test
        void 路径映射为null时同样退化为按直接部门() {
            ProjectVisibility visibility = resolver.resolve(
                    TENANT_ID, USER_ID, scope("DEPARTMENT_AND_SUB", List.of(), List.of(5L), null),
                    null);

            assertThat(visibility.mode()).isEqualTo(VisibilityMode.DEPARTMENT);
            assertThat(visibility.departmentIds()).containsExactly(5L);
        }

        @Test
        void 路径映射里范围外的部门不泄漏进结果() {
            // 「不串」：调用方给的映射里可能包含别处查到的部门（例如另一个租户的部门）。
            // 解析器只按快照声明的 departmentIds 取值，范围外的项一律不进结果——
            // 否则一个多余的映射项就会放大可见范围
            ProjectVisibility visibility = resolver.resolve(
                    TENANT_ID, USER_ID, scope("DEPARTMENT_AND_SUB", List.of(), List.of(5L), null),
                    Map.of(5L, "/1/5/", 777L, "/9/777/"));

            assertThat(visibility.departmentPaths()).containsExactly("/1/5/");
            assertThat(visibility.departmentPaths()).doesNotContain("/9/777/");
        }

        @Test
        void 路径为空白时视为缺失并退化() {
            ProjectVisibility visibility = resolver.resolve(
                    TENANT_ID, USER_ID, scope("DEPARTMENT_AND_SUB", List.of(), List.of(5L), null),
                    Map.of(5L, "   "));

            assertThat(visibility.mode()).isEqualTo(VisibilityMode.DEPARTMENT);
            assertThat(visibility.departmentIds()).containsExactly(5L);
        }
    }

    @Nested
    @DisplayName("本人范围")
    class 本人范围 {

        @Test
        void SELF优先取快照里的本人标识() {
            ProjectVisibility visibility = resolver.resolve(
                    TENANT_ID, USER_ID, scope("SELF", List.of(), List.of(), 99L), Map.of());

            assertThat(visibility.mode()).isEqualTo(VisibilityMode.SELF);
            assertThat(visibility.selfUserId()).isEqualTo("99");
        }

        @Test
        void SELF快照未给本人标识时回退到调用方标识() {
            ProjectVisibility visibility = resolver.resolve(
                    TENANT_ID, USER_ID, scope("SELF", List.of(), List.of(), null), Map.of());

            assertThat(visibility.selfUserId()).isEqualTo("42");
        }

        @Test
        void SELF两个标识都拿不到时看不见任何项目() {
            // 不能让 "anonymous" 参与 created_by 比较：它代表「未登录」，
            // 放过去会匹配到所有未登录创建的记录
            ProjectVisibility visibility = resolver.resolve(
                    TENANT_ID, 0L, scope("SELF", List.of(), List.of(), null), Map.of());

            assertThat(visibility.allowsNothing()).isTrue();
        }
    }

    @Nested
    @DisplayName("拿不到范围与未知类型")
    class 拿不到范围与未知类型 {

        @Test
        void 快照为空时看不见任何项目() {
            assertThat(resolver.resolve(TENANT_ID, USER_ID, null, Map.of()).allowsNothing()).isTrue();
        }

        @Test
        void 范围类型为空时看不见任何项目() {
            assertThat(resolver.resolve(
                            TENANT_ID, USER_ID, scope("  ", List.of(), List.of(), null), Map.of())
                    .allowsNothing()).isTrue();
        }

        @Test
        void 未知范围类型抛出而不是当作全租户可见() {
            // 「当作 ALL」会变成静默的全租户可见；抛出会立刻被发现。失败方向必须指向更严
            assertThatThrownBy(() -> resolver.resolve(
                    TENANT_ID, USER_ID, scope("CUSTOM", List.of(), List.of(), null), Map.of()))
                    .isInstanceOf(NexoraException.class)
                    .satisfies(ex -> assertThat(((NexoraException) ex).getErrorCode())
                            .isEqualTo(ProjectErrorCode.PROJECT_DATA_SCOPE_UNSUPPORTED));
        }
    }
}

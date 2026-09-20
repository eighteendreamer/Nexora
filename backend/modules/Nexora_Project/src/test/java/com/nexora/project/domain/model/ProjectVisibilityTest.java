package com.nexora.project.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * 项目可见性值对象单元测试。
 *
 * <p>断言分两类，两类都不能少：
 * <ul>
 *   <li><strong>模式与列表必须匹配</strong>——{@code ORGANIZATION} 不带企业列表这类
 *       自相矛盾的组合如果被构造出来，仓储只能猜「是不过滤还是过滤空集」，
 *       猜错的两种结果分别是<strong>越权</strong>与<strong>什么都看不见</strong>；</li>
 *   <li><strong>路径前缀必须带尾斜杠</strong>——不带的话 {@code /1/5} 会命中
 *       {@code /1/50/}，这是跨部门越权，而它在测试里几乎看不出来
 *       （只有租户恰好有编号相邻的部门时才暴露）。</li>
 * </ul>
 */
class ProjectVisibilityTest {

    @Nested
    @DisplayName("模式与列表的对应关系")
    class 模式与列表的对应关系 {

        @Test
        void ALL不携带任何列表() {
            ProjectVisibility visibility = ProjectVisibility.all();

            assertThat(visibility.mode()).isEqualTo(VisibilityMode.ALL);
            assertThat(visibility.unrestricted()).isTrue();
            assertThat(visibility.allowsNothing()).isFalse();
        }

        @Test
        void NONE不携带任何列表() {
            ProjectVisibility visibility = ProjectVisibility.none();

            assertThat(visibility.allowsNothing()).isTrue();
            assertThat(visibility.unrestricted()).isFalse();
        }

        @Test
        void ORGANIZATION必须携带企业列表() {
            // 空集合应在上游被翻译为 ALL（决策 D8），不该走到这里
            assertThatThrownBy(() -> ProjectVisibility.organization(List.of()))
                    .isInstanceOf(NexoraException.class)
                    .satisfies(ex -> assertThat(((NexoraException) ex).getErrorCode())
                            .isEqualTo(ErrorCode.BAD_REQUEST));
        }

        @Test
        void DEPARTMENT必须携带部门列表() {
            // 空集合应在上游被翻译为 NONE
            assertThatThrownBy(() -> ProjectVisibility.departments(List.of()))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        void SELF必须携带账号标识() {
            assertThatThrownBy(() -> ProjectVisibility.self("  "))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        void 模式为空时拒绝构造() {
            assertThatThrownBy(() -> new ProjectVisibility(null, null, null, null, null))
                    .isInstanceOf(NexoraException.class);
        }
    }

    @Nested
    @DisplayName("部门路径前缀")
    class 部门路径前缀 {

        @Test
        void 带尾斜杠的前缀可以构造() {
            ProjectVisibility visibility =
                    ProjectVisibility.departmentPaths(List.of("/1/5/", "/1/7/"));

            assertThat(visibility.mode()).isEqualTo(VisibilityMode.DEPARTMENT_PATH);
            assertThat(visibility.departmentPaths()).containsExactly("/1/5/", "/1/7/");
        }

        @Test
        void 不带尾斜杠的前缀被拒绝() {
            // '/1/5' 会同时命中 '/1/5/' 与 '/1/50/'，后者是另一个部门的人
            assertThatThrownBy(() -> ProjectVisibility.departmentPaths(List.of("/1/5")))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("必须以 '/' 结尾");
        }

        @Test
        void 空路径列表被拒绝() {
            assertThatThrownBy(() -> ProjectVisibility.departmentPaths(List.of()))
                    .isInstanceOf(NexoraException.class);
        }
    }

    @Nested
    @DisplayName("列表不可变")
    class 列表不可变 {

        @Test
        void 传入的列表被复制() {
            List<Long> source = new ArrayList<>(List.of(1L, 2L));
            ProjectVisibility visibility = ProjectVisibility.organization(source);

            source.add(3L);

            // 若直接持有入参引用，调用方后续改动会静默改变已经构造好的可见性条件
            assertThat(visibility.organizationIds()).containsExactly(1L, 2L);
            assertThatThrownBy(() -> visibility.organizationIds().add(9L))
                    .isInstanceOf(UnsupportedOperationException.class);
        }
    }
}

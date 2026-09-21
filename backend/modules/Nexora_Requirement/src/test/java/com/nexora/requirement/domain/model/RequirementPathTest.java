package com.nexora.requirement.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link RequirementPath} 的单元测试。
 *
 * <p>覆盖 {@code 09-test-plan.md} §52–§56 的用例。
 *
 * <p><strong>为什么这个类值得单独测</strong>：{@code depth()} 曾有一个差 1 的错误
 * （把「段数」当成「段数 − 1」），而路径格式强制首尾斜杠使得斜杠数 = 段数 + 1，
 * 于是根需求的 {@code depth()} 返回 1。后果不是某个方法出错，而是
 * <strong>整个聚合无法从数据库重建</strong>——聚合构造器要求
 * 「{@code parentId == null} ⟺ {@code depth == 0}」，
 * 而库层 {@code ck_requirement_depth_parent} 是同一条规则。
 * 表现为「需求保存成功但查询报 {@code REQUIREMENT_PATH_INVALID}」。
 *
 * <p>这个错误在构建、启动、代码审查里都看不出来——**只有断言具体数值才能发现**。
 */
class RequirementPathTest {

    @Test
    @DisplayName("格式校验：合法路径构造成功")
    void 合法路径构造成功() {
        assertThat(new RequirementPath("/1/").value()).isEqualTo("/1/");
        assertThat(new RequirementPath("/1/2/").value()).isEqualTo("/1/2/");
        assertThat(new RequirementPath("/1/2/3/").value()).isEqualTo("/1/2/3/");
    }

    @Test
    @DisplayName("格式校验：非法路径被拒")
    void 非法路径被拒() {
        for (String invalid : new String[] {"1/2/", "/1/2", "//1/", "/a/1/", "/1//", ""}) {
            assertThatThrownBy(() -> new RequirementPath(invalid))
                    .as("非法路径应被拒：%s", invalid)
                    .isInstanceOf(NexoraException.class);
        }
        assertThatThrownBy(() -> new RequirementPath(null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("depth()：根为 0，每下一层加 1（0-based）")
    void 深度为0基() {
        // 这是曾经出错的地方：斜杠数 = 段数 + 1，所以「段数 − 1」= 斜杠数 − 2。
        // 三份文档一致规定 0-based：09-test-plan.md:203、
        // 02-domain-model.md「depth = 0 ⟺ parent_id IS NULL」、V700 的 CHECK。
        assertThat(new RequirementPath("/1/").depth()).as("/1/ 是根，深度应为 0").isZero();
        assertThat(new RequirementPath("/1/2/").depth()).isEqualTo(1);
        assertThat(new RequirementPath("/1/2/3/").depth()).isEqualTo(2);
    }

    @Test
    @DisplayName("parentPath()：去掉最后一段，根返回 null")
    void 父路径() {
        assertThat(new RequirementPath("/1/2/3/").parentPath().value()).isEqualTo("/1/2/");
        assertThat(new RequirementPath("/1/").parentPath()).isNull();
    }

    @Test
    @DisplayName("root() 与 childOf() 的拼接")
    void 路径拼接() {
        assertThat(RequirementPath.root(45L).value()).isEqualTo("/45/");
        assertThat(RequirementPath.childOf(new RequirementPath("/12/"), 45L).value())
                .isEqualTo("/12/45/");
    }

    @Test
    @DisplayName("depth() 与 parentPath() 自洽：子路径深度 = 父路径深度 + 1")
    void 深度与父路径自洽() {
        RequirementPath child = RequirementPath.childOf(new RequirementPath("/1/2/"), 3L);
        assertThat(child.depth())
                .as("子路径的深度必须比父路径大 1")
                .isEqualTo(new RequirementPath("/1/2/").depth() + 1);
    }
}

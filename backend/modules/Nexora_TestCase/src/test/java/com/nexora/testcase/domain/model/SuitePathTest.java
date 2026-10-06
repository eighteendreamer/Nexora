package com.nexora.testcase.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link SuitePath} 的单元测试（物化路径的两个经典坑都在这）。
 *
 * <p><strong>坑 #2「差 1」</strong>（{@code 00-scope.md} §5）：
 * M07 曾把深度算成「斜杠数 − 1」（得 1 而不是 0）。
 * 这个错误<strong>不会报错</strong>，只会让树的缩进与库层
 * {@code ck_test_suite_depth_range} 的判定错位。
 *
 * <p><strong>坑 #4「尾斜杠」</strong>：若路径写成 {@code /12/45}（无尾斜杠），
 * {@code contains} 会把 {@code /12/450/} 判成 {@code /12/45} 的子树——
 * <strong>这个错误是静默的</strong>（多查到东西而不是报错），
 * 且<strong>链式测试测不出来</strong>（只有兄弟节点才暴露它）。
 */
class SuitePathTest {

    @Test
    @DisplayName("深度 = 斜杠数 − 2（坑 #2「差 1」的守门用例）")
    void 深度计算() {
        // ⚠️ 这三条断言是 00-scope.md §5 坑 #2 的直接防线：
        //    M07 曾算成「斜杠数 − 1」，根节点会得 1 而不是 0
        assertThat(new SuitePath("/12/").depth())
                .as("根节点：1 个段、2 个斜杠 → depth = 2 - 2 = 0")
                .isZero();
        assertThat(new SuitePath("/12/45/").depth())
                .as("二级：2 个段、3 个斜杠 → depth = 3 - 2 = 1")
                .isEqualTo(1);
        assertThat(new SuitePath("/12/45/78/").depth())
                .as("三级：3 个段、4 个斜杠 → depth = 4 - 2 = 2")
                .isEqualTo(2);
    }

    @Test
    @DisplayName("contains 依赖尾斜杠：/12/45/ 不是 /12/450/ 的祖先（坑 #4）")
    void 尾斜杠防相邻编号误判() {
        SuitePath parent = new SuitePath("/12/45/");
        SuitePath sibling = new SuitePath("/12/450/");
        assertThat(parent.contains(sibling))
                .as("'/12/450/'.startsWith('/12/45/') 为 false —— 这正是尾斜杠的价值。"
                        + "若路径写成 '/12/45'（无尾斜杠），这里会返回 true，"
                        + "而错误是**静默的**（多查到东西而不是报错）")
                .isFalse();
        assertThat(parent.contains(new SuitePath("/12/45/78/")))
                .as("真正的后代应被包含")
                .isTrue();
        assertThat(parent.contains(parent)).as("自己包含自己").isTrue();
    }

    @Test
    @DisplayName("descendantPrefix 保留尾斜杠（子树查询的关键）")
    void 子树前缀保留尾斜杠() {
        assertThat(new SuitePath("/12/45/").descendantPrefix())
                .as("末尾必须保留 '/'——去掉它会让 LIKE '前缀%' 误命中相邻编号")
                .isEqualTo("/12/45/");
    }

    @Test
    @DisplayName("parent 去掉末段；根节点返回 null")
    void 父路径() {
        assertThat(new SuitePath("/12/45/78/").parent().value()).isEqualTo("/12/45/");
        assertThat(new SuitePath("/12/45/").parent().value()).isEqualTo("/12/");
        assertThat(new SuitePath("/12/").parent())
                .as("根节点没有父路径")
                .isNull();
    }

    @Test
    @DisplayName("tailId 解析末段")
    void 末段标识() {
        assertThat(new SuitePath("/12/45/78/").tailId()).isEqualTo(78L);
        assertThat(new SuitePath("/12/").tailId()).isEqualTo(12L);
    }

    @Test
    @DisplayName("rootOf / childOf 是路径推导的唯一入口")
    void 路径推导() {
        assertThat(SuitePath.rootOf(12L).value()).isEqualTo("/12/");
        assertThat(SuitePath.childOf(new SuitePath("/12/"), 45L).value()).isEqualTo("/12/45/");
        assertThat(SuitePath.childOf(null, 12L).value())
                .as("父路径为 null 时按根层级处理")
                .isEqualTo("/12/");
    }

    @Test
    @DisplayName("placeholder 是 /0/（两步插入的合法中间态）")
    void 占位路径() {
        assertThat(SuitePath.placeholder().value())
                .as("'/0/' 满足格式正则——若在这里拒绝它，两步插入的第一步就会失败")
                .isEqualTo("/0/");
    }

    @Test
    @DisplayName("格式非法被拒（与 ck_test_suite_path_format 逐字一致）")
    void 格式校验() {
        // 与 V900 的 ck_test_suite_path_format：^/(\d+/)+$
        assertThatThrownBy(() -> new SuitePath("/12/45"))
                .as("缺尾斜杠")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new SuitePath("12/45/"))
                .as("缺首斜杠")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new SuitePath("/12/abc/"))
                .as("段不是数字")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new SuitePath(""))
                .as("空串")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new SuitePath(null))
                .as("null")
                .isInstanceOf(NexoraException.class);
    }
}

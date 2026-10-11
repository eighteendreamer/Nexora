package com.nexora.core.common.tree;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * {@link MaterializedPaths} 的边界用例。
 *
 * <p>⚠️ <strong>本类的用例是「形状的家」的用例</strong> ——
 * 四个模块（M02/M07/M08/M09）的值对象都委托到这里，
 * 因此<strong>这里红了就是四处都红</strong>；反之，这里若漏了边界，
 * 四个模块的测试也未必各自覆盖到（M08/M09 的类注释写着「照抄 M07」，
 * 于是连注释里的边界表也被抄了三遍，而不是各自验证一遍）。
 *
 * <p>对应 {@code ROADMAP.md} §5.5 的 <strong>TD-1</strong>。
 */
class MaterializedPathsTest {

    @Nested
    @DisplayName("isValid：格式与长度")
    class 校验 {

        @Test
        @DisplayName("⚠️ 合法：/{id}/ 与 /{id}/{id}/…/")
        void 合法路径() {
            assertThat(MaterializedPaths.isValid("/1/")).isTrue();
            assertThat(MaterializedPaths.isValid("/12/45/")).isTrue();
            assertThat(MaterializedPaths.isValid(MaterializedPaths.PLACEHOLDER)).isTrue();
        }

        @Test
        @DisplayName("⚠️⚠️ 非法：null / 空白 / 缺尾斜杠 / 缺首斜杠 / 非数字段")
        void 非法路径() {
            assertThat(MaterializedPaths.isValid(null)).isFalse();
            assertThat(MaterializedPaths.isValid("")).isFalse();
            assertThat(MaterializedPaths.isValid("   ")).isFalse();
            // ⚠️ 缺尾斜杠是**最危险**的一种：它会让祖先判定把 /12/450/ 当成 /12/45 的子树
            assertThat(MaterializedPaths.isValid("/12/45")).isFalse();
            assertThat(MaterializedPaths.isValid("12/45/")).isFalse();
            assertThat(MaterializedPaths.isValid("/12/a/")).isFalse();
            // ⚠️ 反过来：{@code /0/} 与 {@code /0/0/} 是**格式合法**的（中间态，见类注释）
            assertThat(MaterializedPaths.isValid("/0/0/")).isTrue();
        }

        @Test
        @DisplayName("⚠️ 长度上限 512 与库层 varchar(512) 是同一条规则")
        void 超长被拒() {
            // 构造一个 513 字符的合法形状：每段 "/1" 两个字符 + 尾斜杠
            StringBuilder sb = new StringBuilder();
            while (sb.length() < MaterializedPaths.MAX_LENGTH) {
                sb.append("/1");
            }
            sb.append('/');
            assertThat(sb.length()).isGreaterThan(MaterializedPaths.MAX_LENGTH);
            assertThat(MaterializedPaths.isValid(sb.toString())).isFalse();
        }
    }

    @Nested
    @DisplayName("构造与拆解")
    class 构造与拆解 {

        @Test
        @DisplayName("root / childOf")
        void 构造() {
            assertThat(MaterializedPaths.root(45)).isEqualTo("/45/");
            assertThat(MaterializedPaths.childOf("/12/", 45)).isEqualTo("/12/45/");
        }

        @Test
        @DisplayName("⚠️⚠️ depth：根 = 0（曾写成「斜杠数 − 1」而差 1）")
        void 深度() {
            assertThat(MaterializedPaths.depth("/12/")).isZero();
            assertThat(MaterializedPaths.depth("/12/45/")).isEqualTo(1);
            assertThat(MaterializedPaths.depth("/12/45/78/")).isEqualTo(2);
            assertThat(MaterializedPaths.depth(MaterializedPaths.PLACEHOLDER)).isZero();
        }

        @Test
        @DisplayName("⚠️ parentOf：根返回 null（不是空串、不是自身）")
        void 父路径() {
            assertThat(MaterializedPaths.parentOf("/12/45/78/")).isEqualTo("/12/45/");
            assertThat(MaterializedPaths.parentOf("/12/45/")).isEqualTo("/12/");
            assertThat(MaterializedPaths.parentOf("/12/")).isNull();
            assertThat(MaterializedPaths.parentOf(MaterializedPaths.PLACEHOLDER)).isNull();
        }

        @Test
        @DisplayName("lastSegment / tailId（占位路径给 \"0\"）")
        void 末段() {
            assertThat(MaterializedPaths.lastSegment("/12/45/")).isEqualTo("45");
            assertThat(MaterializedPaths.lastSegment("/0/")).isEqualTo("0");
            assertThat(MaterializedPaths.tailId("/12/45/")).isEqualTo(45L);
            assertThat(MaterializedPaths.tailId("/0/")).isZero();
        }
    }

    @Nested
    @DisplayName("⚠️⚠️ 祖先判定：尾斜杠是正确性的一部分，且两种语义必须都锁住")
    class 祖先判定 {

        @Test
        @DisplayName("严格祖先：不含自身")
        void 严格祖先() {
            assertThat(MaterializedPaths.isStrictAncestorOf("/12/45/", "/12/45/78/")).isTrue();
            assertThat(MaterializedPaths.isStrictAncestorOf("/12/45/", "/12/45/")).isFalse();
            // ⚠️ 编号相邻不是祖先 —— 没有尾斜杠时会被误判为 true，
            //    从而把一个**合法**的移动拒绝掉（静默）
            assertThat(MaterializedPaths.isStrictAncestorOf("/12/45/", "/12/450/")).isFalse();
            assertThat(MaterializedPaths.isStrictAncestorOf("/12/45/", "/12/45/78/9/")).isTrue();
        }

        @Test
        @DisplayName("祖先或自身：含自身（M08/M09 的环检测用）")
        void 祖先或自身() {
            assertThat(MaterializedPaths.isAncestorOrSelf("/12/45/", "/12/45/")).isTrue();
            assertThat(MaterializedPaths.isAncestorOrSelf("/12/45/", "/12/45/78/")).isTrue();
            assertThat(MaterializedPaths.isAncestorOrSelf("/12/45/", "/12/450/")).isFalse();
        }

        @Test
        @DisplayName("⚠️⚠️ 两种语义的差异**只有**「含不含自身」—— 其余必须逐条一致")
        void 两种语义只在自身这一点上不同() {
            String[][] cases = {
                {"/12/45/", "/12/45/"},
                {"/12/45/", "/12/45/78/"},
                {"/12/45/", "/12/450/"},
                {"/12/", "/12/45/"},
                {"/12/45/", "/12/"},
            };
            for (String[] c : cases) {
                boolean strict = MaterializedPaths.isStrictAncestorOf(c[0], c[1]);
                boolean selfOr = MaterializedPaths.isAncestorOrSelf(c[0], c[1]);
                boolean sameValue = c[0].equals(c[1]);
                assertThat(selfOr)
                        .as("%s vs %s：含自身语义 = 严格语义 或 两者相等", c[0], c[1])
                        .isEqualTo(strict || sameValue);
            }
        }

        @Test
        @DisplayName("null 被拒（不是静默 false）")
        void null被拒() {
            assertThatThrownBy(() -> MaterializedPaths.isStrictAncestorOf(null, "/12/"))
                    .isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> MaterializedPaths.isAncestorOrSelf(null, "/12/"))
                    .isInstanceOf(NullPointerException.class);
        }
    }

    @Nested
    @DisplayName("前缀与替换")
    class 前缀 {

        @Test
        @DisplayName("isPrefixOf")
        void 前缀判定() {
            assertThat(MaterializedPaths.isPrefixOf("/12/", "/12/45/")).isTrue();
            assertThat(MaterializedPaths.isPrefixOf("/12/45/", "/12/450/")).isFalse();
            assertThat(MaterializedPaths.isPrefixOf("/12/", null)).isFalse();
        }

        @Test
        @DisplayName("relativeTo：不在其下则抛 IllegalArgumentException")
        void 相对路径() {
            assertThat(MaterializedPaths.relativeTo("/12/", "/12/45/78/")).isEqualTo("45/78/");
            assertThatThrownBy(() -> MaterializedPaths.relativeTo("/99/", "/12/45/"))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("⚠️ replacePrefix 只做形状运算 —— 「是否以旧前缀开头」由领域层守")
        void 前缀替换() {
            assertThat(MaterializedPaths.replacePrefix("/12/45/78/", "/12/45/", "/12/99/"))
                    .isEqualTo("/12/99/78/");
            // ⚠️ 本方法**不**校验前缀 —— 传错前缀会得到一条形状上仍合法、语义上错误的路径
            //    （"/12/45/" 去掉前 4 个字符 → "45/"），
            //    因此领域层（M02 的 DepartmentPath.replacePrefix）必须先自己判并抛自己的错误码
            assertThat(MaterializedPaths.replacePrefix("/12/45/", "/99/", "/1/")).isEqualTo("/1/45/");
        }
    }
}

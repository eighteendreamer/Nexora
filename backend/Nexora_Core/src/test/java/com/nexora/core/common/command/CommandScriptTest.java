package com.nexora.core.common.command;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link CommandScript} 的单元测试（{@code ROADMAP} TD-16 上提后的「新家」测试）。
 *
 * <p>⚠️ 这些用例与 M14 的 {@code CommandAssemblerTest}（7 例）<strong>不是重复</strong>：
 * <ul>
 *   <li>M14 的测试测「<strong>本模块的语义</strong>」—— 两个前缀、先变量后秘密、末尾接脚本；</li>
 *   <li>本测试测「<strong>共享的形状</strong>」—— 转义矩阵、排序确定性、空组、前缀拼接。</li>
 * </ul>
 * 前者即使本类被换掉也该保持绿；后者是「第二份实现」出现时会红的那一层。
 */
class CommandScriptTest {

    private static Map<String, String> ordered(String... keyValues) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            map.put(keyValues[i], keyValues[i + 1]);
        }
        return map;
    }

    private static String exportsOf(String prefix, Map<String, String> values) {
        StringBuilder out = new StringBuilder();
        CommandScript.appendExports(out, prefix, values);
        return out.toString();
    }

    @Test
    @DisplayName("形状：export <前缀><键>='<值>';（分号后一个空格）")
    void 形状() {
        assertThat(exportsOf("NX_TEST_", ordered("A", "1"))).isEqualTo("export NX_TEST_A='1'; ");
    }

    @Test
    @DisplayName("空组 → 空串（调用方自己拼脚本原文）")
    void 空组() {
        assertThat(exportsOf("NX_TEST_", Map.of())).isEmpty();
    }

    @Test
    @DisplayName("⚠️ 转义矩阵：分号 / 单引号 / $ / 反引号 / 双引号 / 空格 全变字面量")
    void 转义矩阵() {
        String value = "v; echo INJECTED it's $HOME `id` \"q\" end";

        assertThat(exportsOf("NX_TEST_", ordered("S", value)))
                .isEqualTo("export NX_TEST_S='v; echo INJECTED it'\\''s $HOME `id` \"q\" end'; ");
    }

    @Test
    @DisplayName("⚠️ 注入对照：未转义会真的执行，转义后不会")
    void 注入对照() {
        String value = "v; echo INJECTED";

        // ① 对照（本测试内手写的「未转义」）：拼出来就是一条会被 shell 执行两条命令的串
        String naive = "export NX_TEST_S=" + value + "; run";
        assertThat(naive).isEqualTo("export NX_TEST_S=v; echo INJECTED; run");

        // ② 生产路径：同一个值进单引号 → 分号不再是命令分隔符
        String quoted = CommandScript.quote(value);
        assertThat(quoted).isEqualTo("'v; echo INJECTED'");
        assertThat("export NX_TEST_S=" + quoted + "; run").isNotEqualTo(naive);
    }

    @Test
    @DisplayName("排序确定性：乱序插入 → 同一文本")
    void 排序确定性() {
        String one = exportsOf("NX_TEST_", ordered("Z", "1", "A", "2", "M", "3"));
        String two = exportsOf("NX_TEST_", ordered("M", "3", "Z", "1", "A", "2"));

        assertThat(one).isEqualTo(two);
        assertThat(one)
                .isEqualTo(
                        "export NX_TEST_A='2'; export NX_TEST_M='3'; export NX_TEST_Z='1'; ");
    }

    @Test
    @DisplayName("⚠️ 两次调用各自排序 —— 不合并（M14 依赖「先变量组、后秘密组」）")
    void 分组调用不合并() {
        StringBuilder out = new StringBuilder();
        CommandScript.appendExports(out, "NX_VAR_", ordered("Z", "1"));
        CommandScript.appendExports(out, "NX_SECRET_", ordered("A", "2"));

        // 若合并成一个 Map 排序，输出会是 NX_SECRET_A 在前 —— 那就改变了 M14 的命令文本
        assertThat(out.toString()).isEqualTo("export NX_VAR_Z='1'; export NX_SECRET_A='2'; ");
    }

    @Test
    @DisplayName("值里的换行被转义后仍是字面量（本类不拒换行 —— 那是值对象的事）")
    void 换行不在这里拦() {
        assertThat(CommandScript.quote("a\nb")).isEqualTo("'a\nb'");
    }
}

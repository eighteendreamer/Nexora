package com.nexora.cicd.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link CommandAssembler} 的单元测试（{@code 09-test-plan.md} §3.2 的落点，用例 1076–1090）。
 *
 * <p>期望值来自 <strong>E1a 的实测矩阵</strong>：POSIX 单引号转义对 {@code ;} / 单引号 /
 * {@code $} / 反引号 / 双引号全形态正确；<strong>未转义 = 注入真的会执行</strong>（对照见本类）。
 */
class CommandAssemblerTest {

    private final CommandAssembler assembler = new CommandAssembler();

    private static Map<String, String> ordered(String... keyValues) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            map.put(keyValues[i], keyValues[i + 1]);
        }
        return map;
    }

    @Test
    void 前缀形状_变量在前秘密在后_末尾接脚本原文() {
        String command =
                assembler.assemble(
                        "echo hi", ordered("BRANCH", "main"), ordered("TOKEN", "t0ken"));

        assertThat(command)
                .isEqualTo(
                        "export NX_VAR_BRANCH='main'; export NX_SECRET_TOKEN='t0ken'; echo hi");
    }

    @Test
    void 两侧都为空时_命令等于脚本原文() {
        assertThat(assembler.assemble("echo hi", Map.of(), Map.of())).isEqualTo("echo hi");
    }

    @Test
    void 同名键排序_产出确定_乱序插入同结果() {
        String one =
                assembler.assemble(
                        "run",
                        ordered("Z", "1", "A", "2", "M", "3"),
                        Map.of());
        String two =
                assembler.assemble(
                        "run",
                        ordered("M", "3", "Z", "1", "A", "2"),
                        Map.of());

        assertThat(one).isEqualTo(two).contains("export NX_VAR_A='2'; export NX_VAR_M='3'; export NX_VAR_Z='1';");
    }

    @Test
    void 转义矩阵_分号_单引号_美元_反引号_双引号_空格() {
        String value = "v; echo INJECTED it's $HOME `id` \"q\" end";

        String command = assembler.assemble("run", Map.of(), ordered("S", value));

        // 单引号转义：' → '\''；整体包在单引号里——分号/反引号/$ 全部成为字面量。
        assertThat(command)
                .isEqualTo("export NX_SECRET_S='" + "v; echo INJECTED it'\\''s $HOME `id` \"q\" end" + "'; run");
    }

    @Test
    void 注入对照_未转义会真的执行_转义后不会() {
        String value = "v; echo INJECTED";

        // ① 对照（本测试内的“未转义”写法）：拼出来的就是一条**会被 shell 执行**的命令——
        //    这正是 E1a 实测的反例（转义不是可选）。
        String naive = "export NX_SECRET_S=" + value + "; run";
        assertThat(naive).isEqualTo("export NX_SECRET_S=v; echo INJECTED; run");

        // ② 生产路径（组装器）：同一个值进单引号 → 分号不再是命令分隔符。
        String assembled = assembler.assemble("run", Map.of(), ordered("S", value));
        assertThat(assembled).isEqualTo("export NX_SECRET_S='v; echo INJECTED'; run");
        assertThat(assembled).isNotEqualTo(naive);
    }

    @Test
    void 多行脚本原文_逐字保留在前缀之后() {
        String script = "set -e\necho one\necho two";

        String command = assembler.assemble(script, ordered("A", "1"), Map.of());

        assertThat(command).isEqualTo("export NX_VAR_A='1'; " + script);
    }

    @Test
    void 秘密与变量可同键_前缀不同_互不覆盖() {
        String command =
                assembler.assemble("run", ordered("K", "plain"), ordered("K", "secret"));

        assertThat(command)
                .contains("export NX_VAR_K='plain';")
                .contains("export NX_SECRET_K='secret';");
    }
}

package com.nexora.cicd.domain.service;

import java.util.Map;

/**
 * 命令组装器（纯函数 —— 无 Spring 依赖，可直测）。
 *
 * <p>{@code 01-module-design.md} D104 的落点：每步命令 =
 * {@code export NX_VAR_<KEY>=<值>; export NX_SECRET_<KEY>=<值>; <脚本原文>}。
 *
 * <h2>⚠️⚠️ 为什么转义不是「可选」—— E1a 的实测反例</h2>
 * <p>E1a（本地 bash / sh 复刻 SSH exec 的远端语义）实测：<strong>未转义的值会真的被当作命令执行</strong>
 * （{@code export SEC=v; echo INJECTED} 里的 {@code INJECTED} 真的跑了）。因此本类对每个值都做
 * <strong>POSIX 单引号转义</strong>（{@code ' → '\''}），且 E1a 实测它扛得住 {@code ;} / 单引号 /
 * 反引号 / {@code $} 全部形态。
 *
 * <h2>⚠️ 值里的换行与 NUL 不在这里拦</h2>
 * <p>形状约束的<strong>唯一实现</strong>在值对象层（{@code VariableValue} / {@code SecretValue}
 * 拒 {@code \n} 与 {@code \0}——E1a 的定型）——本类<strong>不重复校</strong>
 * （「同一规则只能有一个可信实现」；就算漏进来，单引号转义也能扛住换行，只是下游引用会分裂）。
 *
 * <h2>⚠️ 键排序 = 确定性</h2>
 * <p>两组 export 各自<strong>按键名自然序</strong>排序后拼接——同一份输入永远产出同一条命令文本
 * （测试可精确断言；日志与重试对比可逐字 diff）。环境变量的<strong>语义</strong>与顺序无关，
 * 排序只消除不确定性。
 *
 * <h2>⚠️ rc = 末条命令（E1a 实测——平台不代改写脚本）</h2>
 * <p>{@code false; echo after} 的 rc = 0（中间失败被吞）——多命令脚本请用 {@code set -e} 或
 * {@code &&}（示例与文档提示；<strong>平台不改写用户脚本</strong>——「执行的就是校验的」）。
 */
public final class CommandAssembler {

    /** 变量注入前缀（脚本侧可判别——{@code 01} D104）。 */
    public static final String VAR_PREFIX = "NX_VAR_";

    /** 秘密注入前缀（与变量分开命名空间——「谁是秘密」在脚本里也可见）。 */
    public static final String SECRET_PREFIX = "NX_SECRET_";

    /**
     * 组装一步的命令。
     *
     * @param script    脚本原文（step 的 run）
     * @param variables 变量（明文；可为空 Map）
     * @param secrets   秘密原值（**只在本方法的生命周期内存在**——调用方负责不落库、不写日志）
     * @return 前缀 + 脚本原文（**一条复合命令**——经 M10 的既有通道执行）
     */
    public String assemble(String script, Map<String, String> variables, Map<String, String> secrets) {
        StringBuilder command = new StringBuilder();
        appendExports(command, VAR_PREFIX, variables);
        appendExports(command, SECRET_PREFIX, secrets);
        command.append(script);
        return command.toString();
    }

    private static void appendExports(
            StringBuilder out, String prefix, Map<String, String> values) {
        values.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(
                        entry ->
                                out.append("export ")
                                        .append(prefix)
                                        .append(entry.getKey())
                                        .append('=')
                                        .append(quote(entry.getValue()))
                                        .append("; "));
    }

    /**
     * POSIX 单引号转义（{@code '} → {@code '\''} 后整体包单引号）。
     *
     * @param value 原始值
     * @return 可安全嵌入 sh 命令的形态
     */
    static String quote(String value) {
        return "'" + value.replace("'", "'\\''") + "'";
    }
}

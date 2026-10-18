package com.nexora.cicd.domain.service;

import com.nexora.core.common.command.CommandScript;
import java.util.Map;

/**
 * 命令组装器（纯函数 —— 无 Spring 依赖，可直测）。
 *
 * <p>{@code 01-module-design.md} D104 的落点：每步命令 =
 * {@code export NX_VAR_<KEY>=<值>; export NX_SECRET_<KEY>=<值>; <脚本原文>}。
 *
 * <h2>⚠️⚠️ 实现已上提到 Core（{@code ROADMAP} TD-16，2026-10-17）</h2>
 * <p>「export 前缀 + POSIX 单引号转义 + 键排序」是<strong>跨模块的同一形状</strong>
 * （M15 的部署命令要注入 {@code NX_RELEASE_*}）→ 实现搬到
 * {@link CommandScript}，本类只保留<strong>本模块的语义</strong>：
 * 两个前缀（{@code NX_VAR_} / {@code NX_SECRET_}）与「先变量、后秘密」的分组顺序。
 *
 * <p>⚠️ <strong>行为一字不变</strong>（M14 的 7 例精确断言全绿是验收条件）：
 * 两组各自<strong>组内</strong>按键排序，<strong>不合并成一个排序</strong> ——
 * 合并会改变命令文本，而且「谁是秘密」在脚本里也就不可见了。
 *
 * <h2>⚠️ 转义的安全依据（E1a 实测）</h2>
 * <p>未转义的值会<strong>真的被当作命令执行</strong>。完整说明见
 * {@link CommandScript#quote(String)} 的 javadoc（安全要求跟着代码一起搬过去了）。
 *
 * <h2>⚠️ 值里的换行与 NUL 不在这里拦</h2>
 * <p>形状约束的<strong>唯一实现</strong>在值对象层（{@code VariableValue} / {@code SecretValue}
 * 拒 {@code \n} 与 {@code \0}——E1a 的定型）——本类<strong>不重复校</strong>。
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
        // ⚠️ 顺序是语义的一部分：先变量组（组内排序），再秘密组（组内排序）—— 不要合并
        CommandScript.appendExports(command, VAR_PREFIX, variables);
        CommandScript.appendExports(command, SECRET_PREFIX, secrets);
        command.append(script);
        return command.toString();
    }
}

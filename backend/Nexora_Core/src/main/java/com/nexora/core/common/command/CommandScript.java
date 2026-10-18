package com.nexora.core.common.command;

import java.util.Map;

/**
 * 命令脚本组装（<strong>纯静态函数</strong> —— 无 Spring 依赖，可直测）。
 *
 * <h2>⚠️⚠️ 为什么它在 Core（而不是某个模块里）</h2>
 * <p>「把一组 <code>键 → 值</code> 转成 <code>export &lt;前缀&gt;&lt;键&gt;='值';</code>
 * 再拼上脚本原文」这一形状，M14（CI 的 <code>NX_VAR_*</code> / <code>NX_SECRET_*</code>）与
 * M15（部署的 <code>NX_RELEASE_*</code>）<strong>完全同形</strong>。
 * 按 {@code AGENTS.md}「同一规则只能有一个可信实现」，第二份出现之前就上提
 * （{@code ROADMAP} <strong>TD-16</strong>；与 TD-12 SSRF 策略 / TD-13 数组类型处理器 /
 * TD-15 代码编辑器同一手法）。
 *
 * <h2>⚠️⚠️ 为什么转义不是「可选」—— E1a 的实测反例（随代码一起搬过来）</h2>
 * <p>E1a（本地 bash / sh 复刻 SSH exec 的远端语义）实测：<strong>未转义的值会真的被当作命令执行</strong>
 * （{@code export SEC=v; echo INJECTED} 里的 {@code INJECTED} 真的跑了）。因此本类对每个值都做
 * <strong>POSIX 单引号转义</strong>（{@code ' → '\''}），且 E1a 实测它扛得住 {@code ;} / 单引号 /
 * 反引号 / {@code $} 全部形态。
 *
 * <p>⚠️ <strong>这条安全要求必须跟着代码走</strong>：上提时若只搬实现、不搬这段注释，
 * 第二份的读者就不知道「为什么不能省掉转义」（{@code MEMORY.md} 1.8 的同一条纪律）。
 *
 * <h2>⚠️ 值里的换行与 NUL 不在这里拦</h2>
 * <p>形状约束的<strong>唯一实现</strong>在调用方的值对象层（M14 的 {@code VariableValue} /
 * {@code SecretValue} 拒 {@code \n} 与 {@code \0}）—— 本类<strong>不重复校</strong>
 * （「同一规则只能有一个可信实现」；就算漏进来，单引号转义也能扛住换行，只是下游引用会分裂）。
 *
 * <h2>⚠️ 键排序 = 确定性</h2>
 * <p>每次 {@link #appendExports} 内部<strong>按键名自然序</strong>排序 ——
 * 同一份输入永远产出同一条命令文本（测试可精确断言；日志与重试对比可逐字 diff）。
 * 环境变量的<strong>语义</strong>与顺序无关，排序只消除不确定性。
 *
 * <p>⚠️ <strong>调用方分组调用，不要合并成一个 Map</strong>：
 * M14 必须保持「先 VAR 组（组内排序）再 SECRET 组（组内排序）」的既有顺序 ——
 * 合并成一次调用会改变命令文本（它的精确断言会红），而且「谁是秘密」在脚本里也就不可见了。
 *
 * <h2>⚠️ rc = 末条命令（E1a 实测 —— 平台不代改写脚本）</h2>
 * <p>{@code false; echo after} 的 rc = 0（中间失败被吞）——多命令脚本请用 {@code set -e} 或
 * {@code &&}（示例与文档提示；<strong>平台不改写用户脚本</strong>——「执行的就是校验的」）。
 */
public final class CommandScript {

    private CommandScript() {
    }

    /**
     * 追加一组 {@code export <前缀><键>='值';}（<strong>按键名自然序</strong>）。
     *
     * @param out    目标缓冲（调用方负责在最后追加脚本原文）
     * @param prefix 环境变量前缀（如 {@code NX_VAR_} / {@code NX_SECRET_} / {@code NX_RELEASE_}）
     * @param values 键 → 值（<strong>值会被单引号转义</strong>；可为空 Map）
     */
    public static void appendExports(StringBuilder out, String prefix, Map<String, String> values) {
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
     * <p>⚠️ <strong>它不是「美化」</strong>：E1a 实测，未转义的值里的 {@code ;} 会变成
     * 命令分隔符 —— 也就是**注入真的会执行**。
     *
     * @param value 原始值
     * @return 可安全嵌入 sh 命令的形态
     */
    public static String quote(String value) {
        return "'" + value.replace("'", "'\\''") + "'";
    }
}

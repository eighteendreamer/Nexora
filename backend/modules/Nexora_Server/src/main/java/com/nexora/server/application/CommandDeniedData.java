package com.nexora.server.application;

/**
 * 危险命令判定结果的<strong>响应载荷</strong>（{@code 04-api-contract.md} §2.6）。
 *
 * <h2>⚠️ 它<u>不</u>是 {@code CommandDecision}</h2>
 * <p>两者字段相近但<strong>用途不同</strong>：
 * <table border="1">
 *   <caption>两个记录的差别</caption>
 *   <tr><th>类型</th><th>字段</th><th>给谁看</th></tr>
 *   <tr><td>{@code CommandDecision}（领域层）</td><td>ruleId / mode / <strong>reason</strong></td><td>服务端自己（拼 message）</td></tr>
 *   <tr><td>本记录（应用层）</td><td>ruleId / mode / <strong>digest</strong></td><td><strong>客户端</strong>（展示命中原因）</td></tr>
 * </table>
 *
 * <p>领域层<strong>不能</strong>持有 {@code digest} —— 那是「命令文本」的属性，
 * 而 {@code decide} 只接收一个字符串（{@code 01-module-design.md} D4：
 * 判定是纯函数，不依赖命令的其它表示）。
 * 把两者合并会迫使领域层多接一个参数，而它并不需要它。
 *
 * @param ruleId 命中的规则标识
 * @param mode   处置模式（{@code DENY} / {@code CONFIRM}）
 * @param digest 命令的脱敏摘要（**可读**，用于让用户知道命中的是哪条命令）
 */
public record CommandDeniedData(String ruleId, String mode, String digest) {
}

package com.nexora.deployment.application.command;

/**
 * 拒绝发布的命令（{@code 04} §2.3 端点 14）。
 *
 * <p>⚠️ <strong>不要 428</strong>：「不做」是安全方向（{@code 04} 端点 14 的注）。
 * 二次确认的意义是「防止误触发危险动作」—— 拒绝不是危险动作。
 *
 * @param reason 理由（**必填** —— 它是审计的关键）
 */
public record RejectReleaseCommand(String reason) {
}

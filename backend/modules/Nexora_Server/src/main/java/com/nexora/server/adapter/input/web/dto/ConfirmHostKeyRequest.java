package com.nexora.server.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 确认主机密钥变更的请求体（{@code POST /api/v1/servers/{serverId}/host-key/confirm}）。
 *
 * <h2>⚠️⚠️ {@code fingerprint} 不是「多此一举的重复输入」</h2>
 * <p>它是<strong>唯一能防住「无脑点确认」</strong>的机制
 * （{@code 04-api-contract.md} §五）：
 * 用户必须<strong>从别处（{@code ssh-keyscan}）核对到那个指纹</strong>，
 * 再粘贴进来；服务端校验它与<strong>当前看到的</strong>指纹一致。
 *
 * <p>若去掉它，确认就退化成「点一下按钮」——
 * 而那时<strong>攻击者只要让按钮出现</strong>就能完成中间人攻击，
 * 用户不会察觉自己「确认」了什么。
 *
 * <p>⚠️ 允许带 {@code SHA256:} 前缀（用户会从 {@code ssh-keyscan} 输出里复制），
 * 归一化在 {@code HostKeyFingerprint} 里做。
 *
 * @param fingerprint 用户核对过的指纹
 * @param reason      变更原因（进审计与事件，**必填**）
 * @param confirmed   必须为 {@code true}
 */
public record ConfirmHostKeyRequest(
        @NotBlank(message = "必须提供指纹（防止无脑确认）")
        @Size(max = 128, message = "指纹长度不合法")
        String fingerprint,

        @NotBlank(message = "必须说明主机密钥变更的原因")
        @Size(max = 500, message = "原因不能超过 500 个字符")
        String reason,

        Boolean confirmed) {
}

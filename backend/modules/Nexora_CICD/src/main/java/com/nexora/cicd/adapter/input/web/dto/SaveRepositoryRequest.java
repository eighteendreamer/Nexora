package com.nexora.cicd.adapter.input.web.dto;

import com.nexora.cicd.application.command.CreateRepositoryCommand;
import com.nexora.cicd.domain.model.GitProviderKind;
import java.util.Locale;

/**
 * 新建仓库的请求体（{@code 04} §2.1 端点 2）。
 *
 * <p>⚠️ 两处刻意的形状（照 M17 的教训）：{@code providerKind} 是**字符串**
 * （手工解析 → 可读的 400，而不是框架的枚举绑定报错）；{@code confirmed}
 * **不加** {@code @NotNull}（缺省应得 428 而不是 400——判定归服务层）。
 *
 * @param name             仓库名
 * @param providerKind     提供商原文（{@code GITEA} / {@code GITLAB} / {@code GITHUB}）
 * @param repoUrl          地址（只接受 https://）
 * @param defaultBranch    默认分支（可空 = main）
 * @param checkoutSecretKey checkout 密钥键名（可空）
 * @param confirmed        二次确认
 */
public record SaveRepositoryRequest(
        String name,
        String providerKind,
        String repoUrl,
        String defaultBranch,
        String checkoutSecretKey,
        Boolean confirmed) {

    /**
     * 转命令。
     *
     * @return 命令
     */
    public CreateRepositoryCommand toCommand() {
        return new CreateRepositoryCommand(
                name, parseProvider(providerKind), repoUrl, defaultBranch, checkoutSecretKey, confirmed);
    }

    private static GitProviderKind parseProvider(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return GitProviderKind.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException bad) {
            throw new com.nexora.core.common.exception.NexoraException(
                    com.nexora.core.common.exception.ErrorCode.BAD_REQUEST,
                    "Git 提供商只能是 GITEA / GITLAB / GITHUB：" + raw);
        }
    }
}
